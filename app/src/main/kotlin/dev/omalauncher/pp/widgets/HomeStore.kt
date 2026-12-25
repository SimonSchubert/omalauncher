package dev.omalauncher.pp.widgets

import android.content.Context
import androidx.annotation.MainThread
import androidx.core.content.edit
import dev.omalauncher.pp.storage.LauncherData
import androidx.compose.runtime.mutableStateMapOf
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.widgets.lang.STORE_APP
import dev.omalauncher.pp.widgets.lang.sha256Hex
import dev.omalauncher.pp.theme.Toml
import dev.omalauncher.pp.upgrade.SyncedFile
import java.io.File

/** [WidgetLayout] and [Shortcuts] keep their own saved copies for a launcher before layout.toml; the file wins when they differ. */
@MainThread
class HomeStore(
    context: Context,
    private val engine: WidgetEngine,
    private val runtime: Runtime,
) {
    private val dir = LauncherData.homeDir(context)
    private val layout get() = engine.layout
    private val shortcuts get() = engine.shortcuts
    private val androidWidgets get() = engine.androidWidgets

    /** Keys this launcher doesn't know are written back as they were. */
    private var table: Map<String, Any> = emptyMap()

    private val synced =
        SyncedFile(File(dir, FILE), File(dir, ERRORS), "home's layout") {
            table = HomeFile.encode(table, snapshot(Screen.MAIN), Screen.entries.filter { it != Screen.MAIN && layout.has(it) }.associateWith(::snapshot))
            Toml.write(table, HomeFile.HEADER)
        }

    /** Widgets' own looks, by file name, as the file gives them; one not in here is drawn as the style says. */
    private val looks = mutableStateMapOf<String, TileLook>()

    /** How [file]'s tile is drawn. */
    fun look(file: String): TileLook = looks[file] ?: TileLook.DEFAULT

    /** Draws [file]'s tile with [look] from now on, and writes it to the file. */
    fun setLook(
        file: String,
        look: TileLook,
    ) {
        if (look.isDefault) looks.remove(file) else looks[file] = look
        changed()
    }

    private val backgrounds = mutableStateMapOf<Screen, Map<Int, String>>()

    private fun keeperOf(screen: Screen) = if (screen != Screen.MAIN && layout.has(screen)) screen else Screen.MAIN

    private fun backgroundsOf(screen: Screen): Map<Int, String> {
        val keeper = keeperOf(screen)
        return backgrounds[keeper] ?: if (keeper == Screen.MAIN) emptyMap() else seededFor(keeper, backgrounds[Screen.MAIN].orEmpty())
    }

    fun background(
        screen: Screen,
        page: Int,
    ): String? = backgroundsOf(screen)[page]?.takeUnless { engine.itemsByPageOn(screen)[page].isNullOrEmpty() }

    fun setBackground(
        screen: Screen,
        page: Int,
        name: String?,
    ) {
        val now = backgroundsOf(screen)
        backgrounds[keeperOf(screen)] = if (name == null) now - page else now + (page to name)
        changed()
    }

    fun renumberBackgrounds(
        screen: Screen,
        oldToNew: Map<Int, Int>,
    ) {
        if (oldToNew.all { (old, new) -> old == new }) return
        backgrounds[screen] = renumbered(backgroundsOf(screen), oldToNew)
        changed()
    }

    fun forgetImage(name: String) {
        val now = backgrounds.toMap()
        val after = now.mapValues { (_, map) -> withoutImage(map, name) }
        if (after == now) return
        backgrounds.putAll(after)
        changed()
    }

    private fun takeBackgrounds(
        decoded: HomeFile.Decoded,
        of: (Screen, HomeLayout) -> Map<Int, String>?,
    ) {
        backgrounds.clear()
        for ((screen, section) in decoded.screens) of(screen, section)?.let { backgrounds[screen] = it }
    }

    private fun entryPages(screen: Screen): List<Int> =
        engine.itemsByPageOn(screen).toSortedMap().flatMap { (page, items) ->
            List(items.count { it is WidgetItem && it.isFace } + if (items.any { !it.isFace }) 1 else 0) { page }
        }
    val errors get() = synced.errors

    private val prefs = LauncherData.prefs(context)

    init {
        synced.onWritten = { text -> prefs.edit { putString(WRITTEN, hash(text)) } }
    }

    private var ready = false

    private var applying = false

    fun changed() {
        if (ready && !applying) synced.save()
    }

    suspend fun settle() = synced.settle()

    fun loaded() {
        if (ready) return
        val text = synced.open()
        ready = true
        when {
            text == null -> synced.create()
            // Unedited since the launcher wrote it: the saved layout may be newer (a launcher before this file ran in between).
            hash(text) == prefs.getString(WRITTEN, null) -> {
                table = runCatching { Toml.parse(text) }.getOrDefault(emptyMap())
                // Looks are only in the file: they come from it either way.
                if ("page" in table) {
                    val decoded = HomeFile.decode(table, layout.columns)
                    takeLooks(decoded.layout, replace = true)
                    takeBackgrounds(decoded) { screen, section ->
                        if (screen == Screen.MAIN || layout.has(screen)) writtenBackgrounds(section.pages, entryPages(screen)) else null
                    }
                }
                synced.setProblems(emptyList())
                synced.save()
            }
            else -> read(text, atStart = true)
        }
        synced.start { read(it, atStart = false) }
    }

    private fun read(
        text: String,
        atStart: Boolean,
    ) {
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
        for (screen in Screen.entries) {
            if (screen == Screen.MAIN) continue
            val section = decoded.screens[screen]
            if (section != null) applyOn(screen, section, problems) else if (layout.has(screen)) layout.reset(screen)
        }
        takeBackgrounds(decoded) { _, section -> HomeFile.backgrounds(section.pages) }
        if (atStart && gone) problems.removeAll { it.endsWith(MISSING) }
        synced.setProblems(problems)
        if ((atStart && gone) || decoded.screens.any { (screen, l) -> l.columns != layout.columnsOf(screen) }) synced.save()
    }

    private fun snapshot(screen: Screen): HomeLayout {
        val pages = ArrayList<PageEntry>()
        val byPage = engine.itemsByPageOn(screen)
        val kept = pruned(backgroundsOf(screen), byPage.keys)
        if (backgrounds[keeperOf(screen)] != kept) backgrounds[keeperOf(screen)] = kept
        for (page in byPage.keys.sorted()) {
            val items = byPage.getValue(page)
            var background = kept[page]
            for (item in items) {
                if (item is WidgetItem && item.isFace) {
                    pages += FacePage(item.key, background)
                    background = null
                }
            }
            val tiles =
                items
                    .filterNot { it.isFace }
                    .sortedWith(compareBy({ layout.cell(it.key, screen)?.y ?: Int.MAX_VALUE }, { layout.cell(it.key, screen)?.x ?: Int.MAX_VALUE }))
                    .map { item ->
                        val cell = layout.cell(item.key, screen)
                        when (item) {
                            is WidgetItem -> WidgetTile(item.key, cell, look(item.key))
                            is Shortcut -> AppTile(fileKey(item.key), cell)
                            is Folder -> FolderTile(item.name, item.apps.map { fileKey(it.key) }, cell)
                            is AndroidWidget -> AndroidTile(item.provider.flattenToShortString(), item.id, cell)
                        }
                    }
            if (tiles.isNotEmpty()) pages += TilePage(tiles, background)
        }
        return HomeLayout(layout.columnsOf(screen), pages)
    }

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

        fun item(
            tile: Tile,
            where: String,
        ): HomeItem? {
            val key =
                when (tile) {
                    is WidgetTile -> tile.file
                    is AppTile -> shortcutKey(tile.app)
                    is FolderTile -> tile.apps.firstNotNullOfOrNull(::shortcutKey)?.let { first -> shortcuts.items.firstOrNull { it.key == first }?.folder }
                    is AndroidTile -> AndroidWidget.keyOf(tile.id)
                }
            val item = key?.let(onHome::get)
            return when {
                item == null -> null.also { problems += "$where: ${(tile as? WidgetTile)?.file ?: (tile as? AppTile)?.app ?: (tile as? AndroidTile)?.let { "Android widget ${it.id}" } ?: "the folder"} isn't on home; the pages at the top put things on home" }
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
        val androids = ArrayList<Pair<AndroidWidget, Int>>()
        val bound = androidWidgets.items.associateBy { it.id }
        val apps = ArrayList<Shortcut>()
        val folders = ArrayList<FolderEntry>()
        val cells = HashMap<String, Cell?>()
        val known = shortcuts.items.associateBy { it.key }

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
                            is AndroidTile -> {
                                val widget = bound[tile.id]
                                if (widget == null) {
                                    problems += "$at: no Android widget ${tile.id} on home; add one from home's menu on the phone"
                                    return@forEachIndexed
                                }
                                if (!placed.add(widget.key)) {
                                    problems += "$at: Android widget ${tile.id} is on home already; left out here"
                                    return@forEachIndexed
                                }
                                androids += widget to page
                                key = widget.key
                                size = layout.cell(key)?.let { it.w to it.h } ?: widget.size
                            }
                            is FolderTile -> {
                                val first = tile.apps.firstNotNullOfOrNull(::shortcutKey)
                                val folder = first?.let { known[it] }?.folder ?: ("folder:" + System.currentTimeMillis().toString(36) + "-$i-$j")
                                val members = tile.apps.mapNotNull { app(it, page, folder, at) }
                                if (members.isEmpty()) return@forEachIndexed
                                folders += FolderEntry(folder, page, tile.name)
                                key = folder
                                size = 1 to 1
                            }
                        }
                        if (key in cells) return@forEachIndexed
                        cells[key] = cell(tile.cell, size, file.columns, cols, tile is WidgetTile || tile is AndroidTile, taken, at, problems)
                    }
                }
            }
        }

        applying = true
        try {
            for ((spec, page) in widgets) if (layout.page(spec.file.name, Screen.MAIN) != page) engine.moveToPage(WidgetItem(spec), page, Screen.MAIN)
            for ((widget, page) in androids) if (widget.page != page) androidWidgets.move(widget.key, page)
            shortcuts.replace(apps, folders)
            for ((key, cell) in cells) if (cell == null) layout.clearCell(key, Screen.MAIN) else layout.set(key, cell, Screen.MAIN)
            layout.save()
            // Widgets named get the look the file gives (none: the style's); those left out keep theirs, as their place.
            takeLooks(file, replace = false, only = widgets.map { it.first.file.name }.toSet())
        } finally {
            applying = false
        }
        return gone
    }

    /** The looks of [file]'s widget tiles (of those in [only], if given); [replace] forgets the others' first. */
    private fun takeLooks(
        file: HomeLayout,
        replace: Boolean,
        only: Set<String>? = null,
    ) {
        if (replace) looks.clear()
        for (page in file.pages) {
            if (page !is TilePage) continue
            for (tile in page.tiles) {
                if (tile !is WidgetTile || (only != null && tile.file !in only)) continue
                if (tile.look.isDefault) looks.remove(tile.file) else looks[tile.file] = tile.look
            }
        }
    }
    private fun sizeOf(
        key: String,
        screen: Screen,
        specs: Map<String, WidgetSpec>,
        cols: Int,
    ): Pair<Int, Int> = layout.cell(key, screen)?.let { it.w to it.h } ?: specs[key]?.size ?: (cols / 2 to 3)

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

    private fun fileKey(key: String): String {
        if (!key.startsWith(APP)) return key
        val app = key.removePrefix(APP)
        if ('@' in app) return app
        val pkg = app.substringBefore('/')
        val drawer = runtime.androidApps.apps.filter { it.profile == null && it.component.packageName == pkg }
        return if (drawer.size == 1 && drawer[0].key == app) pkg else app
    }

    private fun shortcutKey(name: String): String? {
        val n = name.trim()
        if (PREFIXES.any { n.startsWith(it) }) return n
        if ('/' in n) return APP + n
        runtime.androidApps.apps.firstOrNull { it.profile == null && it.component.packageName == n }?.let { return APP + it.key }
        return shortcuts.items.firstOrNull { it.key.startsWith(APP) && it.profile == null && it.component?.packageName == n }?.key
    }

    private fun newShortcut(key: String): Shortcut? =
        when {
            key.startsWith(APP) -> runtime.androidApps.apps.firstOrNull { APP + it.key == key && !it.privateSpace }?.let { Shortcut(key, 1, it.label, component = it.component, profile = it.profile) }
            key.startsWith(LINUX) -> runtime.linuxApps.apps.firstOrNull { LINUX + it.id == key }?.let { Shortcut(key, 1, it.name, linux = it) }
            key.startsWith(OWL) -> engine.specs.app(key.removePrefix(OWL))?.let { Shortcut(key, 1, it.name, owl = it.file.name) }
            key.startsWith(SHORTCUT) ->
                runtime.androidApps.shortcuts.firstOrNull { SHORTCUT + it.key == key && !it.privateSpace }?.let {
                    Shortcut(key, 1, it.label, profile = it.profile, androidShortcut = it.ref)
                }
            key == STORE_APP -> Shortcut(key, 1, runtime.looks.storeLabel)
            else -> null
        }

    companion object {
        const val FILE = "layout.toml"
        const val ERRORS = "errors.txt"

        const val GUEST_DIR = ".config/omalauncher/home"

        private const val WRITTEN = "home_layout_written"
        private const val MISSING = " isn't in widgets/; left out"
        private const val APP = "app:"
        private const val LINUX = "linux:"
        private const val OWL = "owl:"
        private const val SHORTCUT = "shortcut:"
        private val PREFIXES = listOf(APP, LINUX, OWL, SHORTCUT, STORE_APP)
    }

    private fun hash(text: String) = sha256Hex(text.toByteArray())
}
