package dev.omalauncher.widgets

import android.content.Context
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.Runtime
import dev.omalauncher.widgets.lang.sha256Hex
import dev.omalauncher.theme.Toml
import dev.omalauncher.upgrade.SyncedFile
import java.io.File

/**
 * Home's layout as layout.toml ([HomeFile]), which Linux sees as ~/.config/omalauncher/home/layout.toml: every
 * change on the phone writes it, and an agent or the user editing it moves home. [WidgetLayout] and [Shortcuts] stay
 * what home draws from, and keep their own saved copies for a launcher before this file; the file wins when they
 * differ. Nothing is written or read before the widgets first load, as until then widget pages aren't known. Main thread.
 */
class HomeStore(
    context: Context,
    private val engine: WidgetEngine,
    private val runtime: Runtime,
) {
    private val dir = LauncherData.homeDir(context)
    private val layout get() = engine.layout
    private val shortcuts get() = engine.shortcuts

    /** The file's keys; the ones this launcher doesn't know are written back as they were. */
    private var table: Map<String, Any> = emptyMap()

    private val synced =
        SyncedFile(File(dir, FILE), File(dir, ERRORS), "home's layout") {
            table = HomeFile.encode(table, snapshot(Screen.MAIN), Screen.entries.filter { it != Screen.MAIN && layout.has(it) }.associateWith(::snapshot))
            Toml.write(table, HomeFile.HEADER)
        }

    /** What errors.txt says, for home to show. */
    val errors get() = synced.errors

    /** Holds the hash of the text last written, to tell at the start whether anyone edited the file since; see [loaded]. */
    private val prefs = LauncherData.prefs(context)

    init {
        synced.onWritten = { text -> prefs.edit().putString(WRITTEN, hash(text)).apply() }
    }

    private var ready = false

    /** Taking in the file: the moves it makes are the file's, not changes to write back. */
    private var applying = false

    /** Home changed on the phone; the file follows a moment later. */
    fun changed() {
        if (ready && !applying) synced.save()
    }

    /** Called once the widgets have loaded: takes in the file, or writes it from what the launcher had saved before it. */
    fun loaded() {
        if (ready) return
        val text = synced.open()
        ready = true
        when {
            text == null -> synced.create()
            // Just as the launcher last wrote it: no one edited it, so it says nothing the saved layout doesn't, which
            // may be newer (the app stopped before a save went out, or a launcher before this file ran in between).
            // The saved layout stays, and the file follows it.
            hash(text) == prefs.getString(WRITTEN, null) -> {
                table = runCatching { Toml.parse(text) }.getOrDefault(emptyMap())
                synced.setProblems(emptyList())
                synced.save()
            }
            else -> read(text, atStart = true)
        }
        synced.start { read(it, atStart = false) }
    }

    /** Takes in the file's [text]; a file that doesn't parse moves nothing and isn't saved over. */
    private fun read(
        text: String,
        atStart: Boolean,
    ) {
        // Deleted, or emptied: written again from home as it is.
        if (text.isBlank()) {
            synced.readable = true
            synced.setProblems(emptyList())
            table = emptyMap()
            synced.save()
            return
        }
        val parsed =
            try {
                Toml.parse(text)
            } catch (e: Toml.Error) {
                synced.readable = false
                synced.setProblems(listOf("$FILE ${e.message}; nothing in it was applied, and moving things on home won't save it until it's fixed"))
                return
            }
        synced.readable = true
        table = parsed
        // Says nothing about pages, as a file of only `version`: nothing to move, and apps left out mustn't all come off.
        if ("page" !in parsed) {
            synced.setProblems(listOf("$FILE: no [[page]]; home stays as it is"))
            return
        }
        val decoded = HomeFile.decode(parsed, layout.columnsOf(Screen.MAIN), layout::columnsOf)
        val problems = ArrayList(decoded.problems)
        val gone = apply(decoded.layout, problems)
        // A screen's own section places its tiles there; which apps are on home is the main pages' say. A section taken
        // out of the file forgets that screen's layout, so it starts from the main pages again.
        for (screen in Screen.entries) {
            if (screen == Screen.MAIN) continue
            val section = decoded.screens[screen]
            if (section != null) applyOn(screen, section, problems) else if (layout.has(screen)) layout.reset(screen)
        }
        // At the start, a widget deleted while the launcher was off isn't a mistake in the file: it's left out, quietly.
        if (atStart && gone) problems.removeAll { it.endsWith(MISSING) }
        synced.setProblems(problems)
        // Cells on another grid than home's were moved onto it: the file says so, rather than which grid it was.
        if ((atStart && gone) || decoded.screens.any { (screen, l) -> l.columns != layout.columnsOf(screen) }) synced.save()
    }

    /** Home on [screen] as the file has it now, from what home draws there. */
    private fun snapshot(screen: Screen): HomeLayout {
        val pages = ArrayList<PageEntry>()
        val byPage = engine.itemsByPageOn(screen)
        for (page in byPage.keys.sorted()) {
            val items = byPage.getValue(page)
            // A face sharing its page with tiles is on its way to a page of its own; it goes before them.
            for (item in items) if (item is WidgetItem && item.isFace) pages += FacePage(item.key)
            val tiles =
                items
                    .filterNot { it.isFace }
                    .sortedWith(compareBy({ layout.cell(it.key, screen)?.y ?: Int.MAX_VALUE }, { layout.cell(it.key, screen)?.x ?: Int.MAX_VALUE }))
                    .map { item ->
                        val cell = layout.cell(item.key, screen)
                        when (item) {
                            is WidgetItem -> WidgetTile(item.key, cell)
                            is Shortcut -> AppTile(fileKey(item.key), cell)
                            is Folder -> FolderTile(item.name, item.apps.map { fileKey(it.key) }, cell)
                            is AndroidWidgetItem -> AndroidWidgetTile(item.appWidgetId, item.provider.flattenToShortString(), cell)
                        }
                    }
            if (tiles.isNotEmpty()) pages += TilePage(tiles)
        }
        return HomeLayout(layout.columnsOf(screen), pages)
    }

    /**
     * Puts home on [screen], another than the main one, as its [section] says: each tile the main pages pinned on the page
     * and in the cell the section gives it there. A tile the section leaves out keeps its place there; one it names that
     * isn't on home at all is noted in [problems], not pinned (the main pages decide what's on home).
     */
    private fun applyOn(
        screen: Screen,
        section: HomeLayout,
        problems: MutableList<String>,
    ) {
        val numbers = HomeFile.numbers(section.pages)
        val cols = layout.columnsOf(screen)
        val onHome = engine.itemsByPageOn(Screen.MAIN).values.flatten().associateBy { it.key }
        val specs = engine.specs.filter(engine::onHome).associateBy { it.file.name }
        val placed = HashSet<String>()
        val moves = ArrayList<Pair<HomeItem, Int>>()
        val cells = HashMap<String, Cell?>()
        val prefix = "${screen.key}."

        /** The item the file's [tile] names, on home already; null, noted, when it isn't. */
        fun item(
            tile: Tile,
            where: String,
        ): HomeItem? {
            val key =
                when (tile) {
                    is WidgetTile -> tile.file
                    is AppTile -> shortcutKey(tile.app)
                    is FolderTile -> tile.apps.firstNotNullOfOrNull(::shortcutKey)?.let { first -> shortcuts.items.firstOrNull { it.key == first }?.folder }
                    is AndroidWidgetTile -> AndroidWidgetItem.keyOf(tile.id)
                }
            val item = key?.let(onHome::get)
            return when {
                item == null -> {
                    val label =
                        (tile as? WidgetTile)?.file
                            ?: (tile as? AppTile)?.app
                            ?: (tile as? AndroidWidgetTile)?.let { "android_widget ${it.id}" }
                            ?: "the folder"
                    null.also { problems += "$where: $label isn't on home; the pages at the top put things on home" }
                }
                !placed.add(item.key) -> null.also { problems += "$where: ${item.key} is on this screen already; left out here" }
                else -> item
            }
        }

        section.pages.forEachIndexed { i, entry ->
            val page = numbers[i]
            val where = "${prefix}page ${i + 1}"
            when (entry) {
                is FacePage -> {
                    val item = item(WidgetTile(entry.file), where) ?: return@forEachIndexed
                    if (!item.isFace) problems += "$where: ${entry.file} isn't a face; write it as a tile" else moves += item to page
                }
                is TilePage -> {
                    val taken = ArrayList<Cell>()
                    entry.tiles.forEachIndexed { j, tile ->
                        val at = "$where, tile ${j + 1}"
                        val item = item(tile, at) ?: return@forEachIndexed
                        if (item.isFace) {
                            problems += "$at: ${item.key} is a face; write it as a page, face = \"${item.key}\""
                            return@forEachIndexed
                        }
                        moves += item to page
                        cells[item.key] = cell(tile.cell, sizeOf(item.key, screen, specs, cols), section.columns, cols, item.resizable, taken, at, problems)
                    }
                }
            }
        }

        applying = true
        try {
            for ((item, page) in moves) if (layout.page(item.key, screen) != page) engine.moveToPage(item, page, screen)
            for ((key, cell) in cells) if (cell == null) layout.clearCell(key, screen) else layout.set(key, cell, screen)
            layout.save()
        } finally {
            applying = false
        }
    }

    /**
     * Puts home as [file] says, noting what it couldn't in [problems]. Widgets the file leaves out stay where they are;
     * apps it leaves out come off home. Returns whether it named widgets that aren't there.
     */
    private fun apply(
        file: HomeLayout,
        problems: MutableList<String>,
    ): Boolean {
        val numbers = HomeFile.numbers(file.pages)
        val specs = engine.specs.filter(engine::onHome).associateBy { it.file.name }
        val cols = layout.columnsOf(Screen.MAIN)
        var gone = false
        val placed = HashSet<String>()
        val widgets = ArrayList<Pair<WidgetSpec, Int>>()
        val androidMoves = ArrayList<Pair<String, Int>>()
        val apps = ArrayList<Shortcut>()
        val folders = ArrayList<FolderEntry>()
        val cells = HashMap<String, Cell?>()
        val known = shortcuts.items.associateBy { it.key }
        val knownAndroid = engine.androidWidgets.items.associateBy { it.appWidgetId }

        /** Whether [name] goes on [page]. */
        fun widget(
            name: String,
            page: Int,
            face: Boolean,
            where: String,
        ): Boolean {
            val spec = specs[name]
            when {
                spec == null -> {
                    gone = true
                    problems += "$where: $name$MISSING"
                }
                spec.isFace != face -> problems += if (face) "$where: $name isn't a face; write it as a tile" else "$where: $name is a face; write it as a page, face = \"$name\""
                !placed.add(name) -> problems += "$where: $name is on home already; left out here"
                else -> {
                    widgets += spec to page
                    return true
                }
            }
            return false
        }

        fun app(
            name: String,
            page: Int,
            folder: String?,
            where: String,
        ): Shortcut? {
            val key = shortcutKey(name)
            val app = key?.let { known[it] ?: newShortcut(it) }
            return when {
                app == null -> null.also { problems += "$where: $name isn't an app on this phone; see the drawer" }
                !placed.add(app.key) -> null.also { problems += "$where: $name is on home already; left out here" }
                else -> app.copy(page = page, folder = folder).also { apps += it }
            }
        }

        file.pages.forEachIndexed { i, entry ->
            val page = numbers[i]
            val where = "page ${i + 1}"
            when (entry) {
                is FacePage -> widget(entry.file, page, face = true, where)
                is TilePage -> {
                    val taken = ArrayList<Cell>()
                    entry.tiles.forEachIndexed { j, tile ->
                        val at = "$where, tile ${j + 1}"
                        val key: String
                        val size: Pair<Int, Int>
                        when (tile) {
                            is WidgetTile -> {
                                if (!widget(tile.file, page, face = false, at)) return@forEachIndexed
                                key = tile.file
                                size = sizeOf(key, Screen.MAIN, specs, cols)
                            }
                            is AppTile -> {
                                key = app(tile.app, page, null, at)?.key ?: return@forEachIndexed
                                size = 1 to 1
                            }
                            is FolderTile -> {
                                // Same folder as before when it holds the same first app, so it keeps its key.
                                val first = tile.apps.firstNotNullOfOrNull(::shortcutKey)
                                val folder = first?.let { known[it] }?.folder ?: ("folder:" + System.currentTimeMillis().toString(36) + "-$i-$j")
                                val members = tile.apps.mapNotNull { app(it, page, folder, at) }
                                if (members.isEmpty()) return@forEachIndexed
                                folders += FolderEntry(folder, page, tile.name)
                                key = folder
                                size = 1 to 1
                            }
                            is AndroidWidgetTile -> {
                                val item = knownAndroid[tile.id]
                                if (item == null) {
                                    problems += "$at: android_widget ${tile.id} isn't bound on this phone; left out"
                                    return@forEachIndexed
                                }
                                if (!placed.add(item.key)) {
                                    problems += "$at: android_widget ${tile.id} is on home already; left out here"
                                    return@forEachIndexed
                                }
                                androidMoves += item.key to page
                                key = item.key
                                size = layout.cell(key, Screen.MAIN)?.let { it.w to it.h } ?: item.size
                            }
                        }
                        if (key in cells) return@forEachIndexed
                        cells[key] = cell(tile.cell, size, file.columns, cols, tile is WidgetTile || tile is AndroidWidgetTile, taken, at, problems)
                    }
                }
            }
        }

        applying = true
        try {
            // The main screen's, said so: the file may come in while home is on the cover screen.
            for ((spec, page) in widgets) if (layout.page(spec.file.name, Screen.MAIN) != page) engine.moveToPage(WidgetItem(spec), page, Screen.MAIN)
            for ((key, page) in androidMoves) engine.androidWidgets.move(key, page, Screen.MAIN)
            shortcuts.replace(apps, folders)
            for ((key, cell) in cells) if (cell == null) layout.clearCell(key, Screen.MAIN) else layout.set(key, cell, Screen.MAIN)
            layout.save()
        } finally {
            applying = false
        }
        return gone
    }

    /** [c] from the file's grid of [from] columns on this one's [to]; a tile without a size in the file keeps [size]. */
    /** A widget's size on [screen]: its cell's there, else the size it asks for, else half the [cols] by 3. */
    private fun sizeOf(
        key: String,
        screen: Screen,
        specs: Map<String, WidgetSpec>,
        cols: Int,
    ): Pair<Int, Int> =
        layout.cell(key, screen)?.let { it.w to it.h }
            ?: specs[key]?.size
            ?: engine.androidWidgets.items.firstOrNull { it.key == key }?.size
            ?: (cols / 2 to 3)

    /**
     * The cell the file gives a tile of [size] ([cell], written for [from] columns) on the [to]-column grid, added to
     * [taken]; null, for the first free spot, when it gives none or it doesn't fit, which is noted in [problems] at [at].
     */
    private fun cell(
        cell: Cell?,
        size: Pair<Int, Int>,
        from: Int,
        to: Int,
        resizable: Boolean,
        taken: MutableList<Cell>,
        at: String,
        problems: MutableList<String>,
    ): Cell? {
        val c = cell?.let { rescaled(it, size, from, to, resizable) }
        return when {
            c == null -> null
            c.x + c.w > to -> null.also { problems += "$at: off the grid's $to columns; it took the first free spot" }
            taken.any { it.overlaps(c) } -> null.also { problems += "$at: overlaps a tile before it; it took the first free spot" }
            else -> c.also { taken += it }
        }
    }

    private fun rescaled(
        c: Cell,
        size: Pair<Int, Int>,
        from: Int,
        to: Int,
        resizable: Boolean,
    ): Cell {
        val sized = if (!resizable) c.copy(w = 1, h = 1) else if (c.w <= 0 || c.h <= 0) c.copy(w = size.first, h = size.second) else c
        return sized.rescaled(from, to)
    }

    /**
     * A shortcut's key as the file writes it: an Android app in the launcher's own profile by its package alone when
     * that's its only one in the drawer, otherwise by its activity (and `@profile`); the others with their prefix.
     */
    private fun fileKey(key: String): String {
        if (!key.startsWith(APP)) return key
        val app = key.removePrefix(APP)
        if ('@' in app) return app
        val pkg = app.substringBefore('/')
        val drawer = runtime.androidApps.apps.filter { it.profile == null && it.component.packageName == pkg }
        return if (drawer.size == 1 && drawer[0].key == app) pkg else app
    }

    /** The shortcut key the file's [name] stands for, or null when there's no such app. */
    private fun shortcutKey(name: String): String? {
        val n = name.trim()
        if (PREFIXES.any { n.startsWith(it) }) return n
        if ('/' in n) return APP + n
        runtime.androidApps.apps.firstOrNull { it.profile == null && it.component.packageName == n }?.let { return APP + it.key }
        return shortcuts.items.firstOrNull { it.key.startsWith(APP) && it.profile == null && it.component?.packageName == n }?.key
    }

    /** A shortcut for an app the file pins that home didn't have yet; null when it isn't on the phone. */
    private fun newShortcut(key: String): Shortcut? =
        when {
            key.startsWith(APP) -> runtime.androidApps.apps.firstOrNull { APP + it.key == key }?.let { Shortcut(key, 1, it.label, component = it.component, profile = it.profile) }
            key.startsWith(LINUX) -> runtime.linuxApps.apps.firstOrNull { LINUX + it.id == key }?.let { Shortcut(key, 1, it.name, linux = it) }
            key.startsWith(OWL) -> engine.specs.app(key.removePrefix(OWL))?.let { Shortcut(key, 1, it.name, owl = it.file.name) }
            key.startsWith(SHORTCUT) ->
                runtime.androidApps.shortcuts.firstOrNull { SHORTCUT + it.key == key }?.let {
                    Shortcut(key, 1, it.label, profile = it.profile, androidShortcut = it.ref)
                }
            else -> null
        }

    companion object {
        const val FILE = "layout.toml"
        const val ERRORS = "errors.txt"

        /** Where Linux sees [FILE], relative to the guest home. */
        const val GUEST_DIR = ".config/omalauncher/home"

        private const val WRITTEN = "home_layout_written"
        private const val MISSING = " isn't in widgets/; left out"
        private const val APP = "app:"
        private const val LINUX = "linux:"
        private const val OWL = "owl:"
        private const val SHORTCUT = "shortcut:"
        private val PREFIXES = listOf(APP, LINUX, OWL, SHORTCUT)
    }

    private fun hash(text: String) = sha256Hex(text.toByteArray())
}
