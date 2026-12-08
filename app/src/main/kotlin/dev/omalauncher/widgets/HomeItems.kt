package dev.omalauncher.widgets

import android.content.ComponentName
import android.content.Context
import androidx.core.content.edit
import dev.omalauncher.apps.AndroidApp
import dev.omalauncher.apps.AndroidShortcut
import dev.omalauncher.apps.ShortcutRef
import androidx.compose.runtime.mutableStateListOf
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapObjects
import org.json.JSONArray
import org.json.JSONObject

sealed interface HomeItem {
    val key: String
    val page: Int
    val size: Pair<Int, Int>?
    val minSize: Pair<Int, Int>

    val resizable: Boolean get() = true

    val isFace: Boolean get() = false
}

data class WidgetItem(
    val spec: WidgetSpec,
) : HomeItem {
    override val key get() = spec.file.name
    override val page get() = spec.page
    override val size get() = spec.size
    override val minSize get() = spec.minSize
    override val resizable get() = !spec.isFace
    override val isFace get() = spec.isFace
}

data class Shortcut(
    override val key: String,
    override val page: Int,
    val label: String,
    val component: ComponentName? = null,
    val profile: Long? = null,
    val linux: LinuxApp? = null,
    val androidShortcut: ShortcutRef? = null,
    val owl: String? = null,
    val folder: String? = null,
) : HomeItem {
    override val size get() = 1 to 1
    override val minSize get() = 1 to 1
    override val resizable get() = false
}

data class Folder(
    override val key: String,
    override val page: Int,
    val apps: List<Shortcut>,
    val name: String? = null,
    val cover: Boolean = false,
) : HomeItem {
    override val size get() = 1 to 1
    override val minSize get() = 1 to 1
    override val resizable get() = false
}

data class AndroidWidget(
    val id: Int,
    override val page: Int,
    val provider: ComponentName,
    val label: String,
    override val size: Pair<Int, Int>,
    override val minSize: Pair<Int, Int>,
) : HomeItem {
    override val key get() = keyOf(id)

    companion object {
        const val PREFIX = "appwidget:"

        fun keyOf(id: Int) = PREFIX + id
    }
}

sealed interface StackEntry {
    data class Android(
        val id: Int,
        val provider: ComponentName,
        val label: String,
    ) : StackEntry

    data class Owl(
        val file: String,
    ) : StackEntry
}

data class WidgetStack(
    val id: String,
    override val page: Int,
    val items: List<StackEntry>,
    val active: Int = 0,
    override val size: Pair<Int, Int> = 4 to 2,
    override val minSize: Pair<Int, Int> = 2 to 2,
) : HomeItem {
    override val key get() = keyOf(id)

    companion object {
        const val PREFIX = "stack:"

        fun keyOf(id: String) = PREFIX + id
    }
}

data class FolderEntry(
    val key: String,
    val page: Int,
    val name: String? = null,
    val cover: Boolean = false,
)

/** Folders are saved apart from the apps, so a launcher that predates them still reads its apps (each back on the grid on its own). */
class Shortcuts(
    context: Context,
    private val layout: WidgetLayout,
) {
    private val prefs = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)
    val items = mutableStateListOf<Shortcut>()
    private val folderEntries = mutableStateListOf<FolderEntry>()

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items += array.mapObjects(::parse)
        }
        (Versioned.read(prefs.getString(FOLDERS, null), VERSION) as? JSONArray)?.let { array ->
            folderEntries += array.mapObjects { FolderEntry(it.getString("key"), it.optInt("page", 1), it.optString("name").ifEmpty { null }, it.optBoolean("cover", false)) }
        }
        val known = folderEntries.map { it.key }.toSet()
        for (i in items.indices) if (items[i].folder?.let { it !in known } == true) items[i] = items[i].copy(folder = null)
    }

    fun onGrid(screen: Screen = layout.screen): List<HomeItem> {
        if (screen == Screen.MAIN) return items.filter { it.folder == null } + folderEntries.map { f -> Folder(f.key, f.page, items.filter { it.folder == f.key }, f.name, f.cover) }
        // Compose: reading it makes a page chosen on this screen recompute home's items.
        layout.pageStamp
        return items.filter { it.folder == null }.map { it.copy(page = layout.page(it.key, screen) ?: screen.fromMain(it.page)) } +
            folderEntries.map { f -> Folder(f.key, layout.page(f.key, screen) ?: screen.fromMain(f.page), items.filter { it.folder == f.key }, f.name, f.cover) }
    }

    fun group(
        app: Shortcut,
        target: HomeItem,
    ): String? {
        if (app.key == target.key) return null
        val folder =
            when (target) {
                is Folder -> target.key
                is Shortcut -> {
                    val key = "folder:" + System.currentTimeMillis().toString(36)
                    val saved = items.first { it.key == target.key }
                    folderEntries += FolderEntry(key, saved.page)
                    if (layout.screen != Screen.MAIN) layout.setPage(key, target.page)
                    for (screen in Screen.entries) layout.cell(target.key, screen)?.let { layout.set(key, it, screen) }
                    layout.remove(target.key)
                    setFolder(target.key, key, saved.page)
                    key
                }
                else -> return null
            }
        if (folder == app.folder) return folder
        val page = folderEntries.first { it.key == folder }.page
        layout.remove(app.key)
        setFolder(app.key, folder, page)
        tidy()
        save()
        return folder
    }

    fun rename(
        key: String,
        name: String,
    ) {
        val i = folderEntries.indexOfFirst { it.key == key }
        if (i < 0) return
        folderEntries[i] = folderEntries[i].copy(name = name.trim().ifEmpty { null })
        save()
    }

    fun setCover(
        key: String,
        cover: Boolean,
    ) {
        val i = folderEntries.indexOfFirst { it.key == key }
        if (i < 0 || folderEntries[i].cover == cover) return
        folderEntries[i] = folderEntries[i].copy(cover = cover)
        save()
    }

    fun moveBefore(
        key: String,
        before: String?,
    ) {
        val i = items.indexOfFirst { it.key == key }
        val folder = items.getOrNull(i)?.folder ?: return
        if (key == before) return
        val app = items.removeAt(i)
        val at = before?.let { b -> items.indexOfFirst { it.key == b && it.folder == folder } }?.takeIf { it >= 0 } ?: (items.indexOfLast { it.folder == folder } + 1)
        items.add(at, app)
        if (at != i) save()
    }

    private fun setFolder(
        key: String,
        folder: String?,
        page: Int,
    ) {
        val i = items.indexOfFirst { it.key == key }
        if (i < 0) return
        val app = items.removeAt(i).copy(folder = folder, page = page)
        items += app
    }

    private fun tidy() {
        for (f in folderEntries.toList()) {
            val apps = items.filter { it.folder == f.key }
            if (apps.size >= 2) continue
            layout.save()
            apps.firstOrNull()?.let { app ->
                for (screen in Screen.entries) {
                    if (layout.cell(app.key, screen) == null) layout.cell(f.key, screen)?.let { layout.set(app.key, it, screen) }
                    if (screen != Screen.MAIN) layout.page(f.key, screen)?.let { layout.setPage(app.key, it, screen) }
                }
                setFolder(app.key, null, f.page)
            }
            folderEntries.remove(f)
            layout.remove(f.key)
        }
    }

    private fun parse(o: JSONObject): Shortcut {
        val linux =
            o.optJSONObject("linux")?.let {
                LinuxApp(
                    name = it.getString("name"),
                    exec = it.getString("exec"),
                    terminal = it.optBoolean("terminal"),
                    id = it.getString("id"),
                    wmClass = it.optString("wmClass").ifEmpty { null },
                    icon = it.optString("icon").ifEmpty { null },
                )
            }
        return Shortcut(
            key = o.getString("key"),
            page = o.optInt("page", 1),
            label = o.getString("label"),
            component = o.optString("component").ifEmpty { null }?.let(ComponentName::unflattenFromString),
            profile = if (o.has("profile")) o.getLong("profile") else null,
            linux = linux,
            androidShortcut = o.optJSONObject("shortcut")?.let { ShortcutRef(it.getString("package"), it.getString("id")) },
            owl = o.optString("owl").ifEmpty { null },
            folder = o.optString("folder").ifEmpty { null },
        )
    }

    fun addAndroid(
        app: AndroidApp,
        page: Int,
    ) = add(Shortcut("app:" + app.key, page, app.label, component = app.component, profile = app.profile))

    fun addLinux(
        app: LinuxApp,
        page: Int,
    ) = add(Shortcut("linux:" + app.id, page, app.name, linux = app))

    fun addAndroidShortcut(
        shortcut: AndroidShortcut,
        page: Int,
    ) = add(Shortcut(keyOf(shortcut), page, shortcut.label, profile = shortcut.profile, androidShortcut = shortcut.ref))

    fun addOwl(
        spec: WidgetSpec,
        page: Int,
    ) = add(Shortcut(keyOf(spec), page, spec.name, owl = spec.file.name))

    fun removeOwl(spec: WidgetSpec) {
        val key = keyOf(spec)
        if (items.none { it.key == key }) return
        layout.remove(key)
        remove(key)
    }

    private fun keyOf(spec: WidgetSpec) = "owl:" + spec.file.name

    fun removeAndroidShortcut(shortcut: AndroidShortcut) {
        val key = keyOf(shortcut)
        if (items.none { it.key == key }) return
        layout.remove(key)
        remove(key)
    }

    private fun keyOf(shortcut: AndroidShortcut) = "shortcut:" + shortcut.key

    private fun add(shortcut: Shortcut) {
        items.removeAll { it.key == shortcut.key }
        if (layout.screen == Screen.MAIN) {
            items += shortcut
        } else {
            items += shortcut.copy(page = 1)
            layout.setPage(shortcut.key, shortcut.page)
        }
        tidy()
        save()
    }

    fun move(
        key: String,
        page: Int,
        screen: Screen = layout.screen,
    ) {
        val f = folderEntries.indexOfFirst { it.key == key }
        if (screen != Screen.MAIN) {
            if (f < 0) {
                val i = items.indexOfFirst { it.key == key }
                if (i < 0) return
                if (items[i].folder != null) {
                    items[i] = items[i].copy(folder = null)
                    tidy()
                    save()
                }
            }
            layout.setPage(key, page, screen)
            return
        }
        if (f >= 0) {
            folderEntries[f] = folderEntries[f].copy(page = page)
            for (i in items.indices) if (items[i].folder == key) items[i] = items[i].copy(page = page)
        } else {
            val i = items.indexOfFirst { it.key == key }
            if (i < 0) return
            items[i] = items[i].copy(page = page, folder = null)
            tidy()
        }
        save()
    }

    fun replace(
        apps: List<Shortcut>,
        folders: List<FolderEntry>,
    ) {
        val keep = apps.mapTo(HashSet()) { it.key } + folders.map { it.key }
        (items.map { it.key } + folderEntries.map { it.key }).filter { it !in keep }.forEach(layout::remove)
        items.clear()
        items += apps
        folderEntries.clear()
        folderEntries += folders
        tidy()
        save()
    }

    fun remove(key: String) {
        if (folderEntries.removeAll { it.key == key }) {
            items.filter { it.folder == key }.forEach { layout.remove(it.key) }
            items.removeAll { it.folder == key }
        }
        items.removeAll { it.key == key }
        tidy()
        save()
    }

    private fun save() {
        val array = JSONArray()
        for (s in items) {
            val o =
                JSONObject()
                    .put("key", s.key)
                    .put("page", s.page)
                    .put("label", s.label)
                    .putOpt("folder", s.folder)
                    .putOpt("owl", s.owl)
            s.component?.let { o.put("component", it.flattenToString()) }
            s.profile?.let { o.put("profile", it) }
            s.androidShortcut?.let { o.put("shortcut", JSONObject().put("package", it.packageName).put("id", it.id)) }
            s.linux?.let {
                o.put(
                    "linux",
                    JSONObject()
                        .put("name", it.name)
                        .put("exec", it.exec)
                        .put("terminal", it.terminal)
                        .put("id", it.id)
                        .putOpt("wmClass", it.wmClass)
                        .putOpt("icon", it.icon),
                )
            }
            array.put(o)
        }
        val folders = JSONArray()
        for (f in folderEntries) {
            folders.put(
                JSONObject()
                    .put("key", f.key)
                    .put("page", f.page)
                    .putOpt("name", f.name)
                    .apply { if (f.cover) put("cover", true) },
            )
        }
        prefs.edit {
            putString(ITEMS, Versioned.write(VERSION, array))
            putString(FOLDERS, Versioned.write(VERSION, folders))
        }
        onSave()
    }

    var onSave: () -> Unit = {}

    private companion object {
        const val ITEMS = "items"
        const val FOLDERS = "folders"
        const val VERSION = 1
    }
}

class AndroidWidgets(
    context: Context,
    private val layout: WidgetLayout,
) {
    private val prefs = context.getSharedPreferences("app_widgets", Context.MODE_PRIVATE)
    val items = mutableStateListOf<AndroidWidget>()

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items +=
                array.mapObjects { o ->
                    ComponentName.unflattenFromString(o.getString("provider"))?.let { provider ->
                        AndroidWidget(
                            id = o.getInt("id"),
                            page = o.optInt("page", 1),
                            provider = provider,
                            label = o.optString("label").ifEmpty { provider.shortClassName.substringAfterLast('.') },
                            size = o.optInt("w", 2) to o.optInt("h", 2),
                            minSize = o.optInt("minW", 1) to o.optInt("minH", 1),
                        )
                    }
                }
        }
    }

    val ids get() = items.map { it.id }.filter { it >= 0 }.toSet()

    fun onGrid(screen: Screen = layout.screen): List<AndroidWidget> {
        if (screen == Screen.MAIN) return items.toList()
        // Compose: reading it makes a page chosen on this screen recompute home's items.
        layout.pageStamp
        return items.map { it.copy(page = layout.page(it.key, screen) ?: screen.fromMain(it.page)) }
    }

    fun add(widget: AndroidWidget) {
        items.removeAll { it.id == widget.id }
        if (layout.screen == Screen.MAIN) {
            items += widget
        } else {
            items += widget.copy(page = 1)
            layout.setPage(widget.key, widget.page)
        }
        save()
    }

    fun move(
        key: String,
        page: Int,
        screen: Screen = layout.screen,
    ) {
        if (screen != Screen.MAIN) {
            layout.setPage(key, page, screen)
            return
        }
        val i = items.indexOfFirst { it.key == key }
        if (i < 0) return
        items[i] = items[i].copy(page = page)
        save()
    }

    fun remove(key: String) {
        val widget = items.firstOrNull { it.key == key } ?: return
        items.remove(widget)
        layout.remove(key)
        if (widget.id >= 0) onDelete(widget.id)
        save()
    }

    fun rebind(
        oldKey: String,
        newId: Int,
        label: String,
    ) {
        val i = items.indexOfFirst { it.key == oldKey }
        if (i < 0) return
        val old = items[i]
        val updated = old.copy(id = newId, label = label)
        for (screen in Screen.entries) {
            layout.cell(oldKey, screen)?.let { layout.set(updated.key, it, screen) }
            if (screen != Screen.MAIN) layout.page(oldKey, screen)?.let { layout.setPage(updated.key, it, screen) }
        }
        layout.remove(oldKey)
        items[i] = updated
        save()
    }

    fun detach(key: String): AndroidWidget? {
        val widget = items.firstOrNull { it.key == key } ?: return null
        items.remove(widget)
        layout.remove(key)
        save()
        return widget
    }

    fun replaceAll(widgets: List<AndroidWidget>) {
        val keep = widgets.mapTo(HashSet()) { it.id }
        items.filter { it.id >= 0 && it.id !in keep }.forEach { onDelete(it.id) }
        val keepKeys = widgets.mapTo(HashSet()) { it.key }
        items.filter { it.key !in keepKeys }.forEach { layout.remove(it.key) }
        items.clear()
        items += widgets
        save()
    }

    private fun save() {
        val array = JSONArray()
        for (w in items) {
            array.put(
                JSONObject()
                    .put("id", w.id)
                    .put("page", w.page)
                    .put("provider", w.provider.flattenToString())
                    .put("label", w.label)
                    .put("w", w.size.first)
                    .put("h", w.size.second)
                    .put("minW", w.minSize.first)
                    .put("minH", w.minSize.second),
            )
        }
        prefs.edit { putString(ITEMS, Versioned.write(VERSION, array)) }
        onSave()
    }

    var onSave: () -> Unit = {}

    var onDelete: (Int) -> Unit = {}

    private companion object {
        const val ITEMS = "items"
        const val VERSION = 1
    }
}

class WidgetStacks(
    context: Context,
    private val layout: WidgetLayout,
) {
    private val prefs = context.getSharedPreferences("widget_stacks", Context.MODE_PRIVATE)
    val items = mutableStateListOf<WidgetStack>()

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items += array.mapObjects(::parseStack)
        }
    }

    val androidIds: Set<Int>
        get() = items.flatMap { it.items }.filterIsInstance<StackEntry.Android>().map { it.id }.filter { it >= 0 }.toSet()

    fun containsOwl(file: String): Boolean = items.any { s -> s.items.any { it is StackEntry.Owl && it.file == file } }

    fun pageOfOwl(file: String): Int? = items.firstOrNull { s -> s.items.any { it is StackEntry.Owl && it.file == file } }?.page

    fun onGrid(screen: Screen = layout.screen): List<WidgetStack> {
        if (screen == Screen.MAIN) return items.toList()
        // Compose: reading it makes a page chosen on this screen recompute home's items.
        layout.pageStamp
        return items.map { it.copy(page = layout.page(it.key, screen) ?: screen.fromMain(it.page)) }
    }

    fun create(
        page: Int,
        entries: List<StackEntry>,
        size: Pair<Int, Int>,
        active: Int = 0,
        id: String = System.currentTimeMillis().toString(36),
    ): WidgetStack {
        val safeActive = if (entries.isEmpty()) 0 else active.floorMod(entries.size)
        val stack = WidgetStack(id, page, entries, safeActive, size)
        add(stack)
        return stack
    }

    fun add(stack: WidgetStack) {
        items.removeAll { it.id == stack.id }
        if (layout.screen == Screen.MAIN) {
            items += stack
        } else {
            items += stack.copy(page = 1)
            layout.setPage(stack.key, stack.page)
        }
        save()
    }

    fun addEntry(
        stackKey: String,
        entry: StackEntry,
    ) {
        val i = items.indexOfFirst { it.key == stackKey }
        if (i < 0) return
        val cur = items[i]
        val next = cur.items + entry
        items[i] = cur.copy(items = next, active = next.lastIndex)
        save()
    }

    fun bindPending(
        stackKey: String,
        index: Int,
        newId: Int,
        label: String,
    ) {
        val i = items.indexOfFirst { it.key == stackKey }
        if (i < 0) return
        val cur = items[i]
        val entry = cur.items.getOrNull(index) as? StackEntry.Android ?: return
        val next = cur.items.toMutableList()
        next[index] = entry.copy(id = newId, label = label)
        items[i] = cur.copy(items = next)
        save()
    }

    fun removeEntry(
        stackKey: String,
        index: Int,
    ) {
        val i = items.indexOfFirst { it.key == stackKey }
        if (i < 0) return
        val cur = items[i]
        val entry = cur.items.getOrNull(index) ?: return
        if (entry is StackEntry.Android && entry.id >= 0) onDelete(entry.id)
        val next = cur.items.filterIndexed { idx, _ -> idx != index }
        val active = if (next.isEmpty()) 0 else cur.active.coerceIn(0, next.lastIndex)
        items[i] = cur.copy(items = next, active = active)
        save()
    }

    fun moveEntry(
        stackKey: String,
        from: Int,
        to: Int,
    ) {
        val i = items.indexOfFirst { it.key == stackKey }
        if (i < 0) return
        val cur = items[i]
        if (from !in cur.items.indices || to !in cur.items.indices || from == to) return
        val next = cur.items.toMutableList()
        val moved = next.removeAt(from)
        next.add(to, moved)
        items[i] = cur.copy(items = next, active = to)
        save()
    }

    fun setActive(
        stackKey: String,
        index: Int,
    ) {
        val i = items.indexOfFirst { it.key == stackKey }
        if (i < 0) return
        val cur = items[i]
        if (cur.items.isEmpty()) return
        val safe = index.floorMod(cur.items.size)
        if (cur.active == safe) return
        items[i] = cur.copy(active = safe)
        save()
    }

    fun move(
        key: String,
        page: Int,
        screen: Screen = layout.screen,
    ) {
        if (screen != Screen.MAIN) {
            layout.setPage(key, page, screen)
            return
        }
        val i = items.indexOfFirst { it.key == key }
        if (i < 0) return
        items[i] = items[i].copy(page = page)
        save()
    }

    fun remove(key: String) {
        val stack = items.firstOrNull { it.key == key } ?: return
        items.remove(stack)
        layout.remove(key)
        stack.items.filterIsInstance<StackEntry.Android>().filter { it.id >= 0 }.forEach { onDelete(it.id) }
        save()
    }

    fun replaceAll(stacks: List<WidgetStack>) {
        val keepIds = stacks.flatMap { it.items }.filterIsInstance<StackEntry.Android>().map { it.id }.filter { it >= 0 }.toSet()
        androidIds.filter { it !in keepIds }.forEach { onDelete(it) }
        val keepKeys = stacks.mapTo(HashSet()) { it.key }
        items.filter { it.key !in keepKeys }.forEach { layout.remove(it.key) }
        items.clear()
        items += stacks
        save()
    }

    private fun parseStack(o: JSONObject): WidgetStack {
        val entries = ArrayList<StackEntry>()
        o.optJSONArray("entries")?.let { arr ->
            for (j in 0 until arr.length()) {
                val e = arr.optJSONObject(j) ?: continue
                when (e.optString("kind")) {
                    "owl" -> e.optString("file").takeIf { it.isNotEmpty() }?.let { entries += StackEntry.Owl(it) }
                    else ->
                        ComponentName.unflattenFromString(e.optString("provider"))?.let { provider ->
                            entries +=
                                StackEntry.Android(
                                    id = e.optInt("id", -1),
                                    provider = provider,
                                    label = e.optString("label").ifEmpty { provider.shortClassName.substringAfterLast('.') },
                                )
                        }
                }
            }
        }
        val active = if (entries.isEmpty()) 0 else o.optInt("active", 0).floorMod(entries.size)
        return WidgetStack(
            id = o.getString("id"),
            page = o.optInt("page", 1),
            items = entries,
            active = active,
            size = o.optInt("w", 4) to o.optInt("h", 2),
            minSize = o.optInt("minW", 2) to o.optInt("minH", 2),
        )
    }

    private fun save() {
        val array = JSONArray()
        for (s in items) {
            val entries = JSONArray()
            for (e in s.items) {
                when (e) {
                    is StackEntry.Android ->
                        entries.put(
                            JSONObject()
                                .put("kind", "android")
                                .put("id", e.id)
                                .put("provider", e.provider.flattenToString())
                                .put("label", e.label),
                        )
                    is StackEntry.Owl ->
                        entries.put(
                            JSONObject()
                                .put("kind", "owl")
                                .put("file", e.file),
                        )
                }
            }
            array.put(
                JSONObject()
                    .put("id", s.id)
                    .put("page", s.page)
                    .put("active", s.active)
                    .put("w", s.size.first)
                    .put("h", s.size.second)
                    .put("minW", s.minSize.first)
                    .put("minH", s.minSize.second)
                    .put("entries", entries),
            )
        }
        prefs.edit { putString(ITEMS, Versioned.write(VERSION, array)) }
        onSave()
    }

    private fun Int.floorMod(size: Int): Int = ((this % size) + size) % size

    var onSave: () -> Unit = {}

    var onDelete: (Int) -> Unit = {}

    private companion object {
        const val ITEMS = "items"
        const val VERSION = 1
    }
}

data class ShutterBinding(
    val shortcutKey: String,
    val widgetId: Int = -1,
    val provider: ComponentName? = null,
    val label: String = "",
)

class Shutters(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("shutters", Context.MODE_PRIVATE)
    val items = mutableStateListOf<ShutterBinding>()

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items +=
                array.mapObjects { o ->
                    ShutterBinding(
                        shortcutKey = o.getString("key"),
                        widgetId = o.optInt("id", -1),
                        provider = o.optString("provider").ifEmpty { null }?.let(ComponentName::unflattenFromString),
                        label = o.optString("label"),
                    )
                }
        }
    }

    val androidIds: Set<Int>
        get() = items.map { it.widgetId }.filter { it >= 0 }.toSet()

    fun get(shortcutKey: String): ShutterBinding? = items.firstOrNull { it.shortcutKey == shortcutKey }

    fun has(shortcutKey: String): Boolean = items.any { it.shortcutKey == shortcutKey }

    fun enable(
        shortcutKey: String,
        provider: ComponentName? = null,
        label: String = "",
    ) {
        val i = items.indexOfFirst { it.shortcutKey == shortcutKey }
        if (i >= 0) {
            if (provider != null && items[i].provider == null) {
                items[i] = items[i].copy(provider = provider, label = label.ifEmpty { items[i].label })
                save()
            }
            return
        }
        items += ShutterBinding(shortcutKey, -1, provider, label)
        save()
    }

    fun bind(
        shortcutKey: String,
        widgetId: Int,
        provider: ComponentName,
        label: String,
    ) {
        val i = items.indexOfFirst { it.shortcutKey == shortcutKey }
        val prev = items.getOrNull(i)?.widgetId ?: -1
        if (prev >= 0 && prev != widgetId) onDelete(prev)
        val next = ShutterBinding(shortcutKey, widgetId, provider, label)
        if (i >= 0) items[i] = next else items += next
        save()
    }

    fun clear(shortcutKey: String) {
        val existing = items.firstOrNull { it.shortcutKey == shortcutKey } ?: return
        items.remove(existing)
        if (existing.widgetId >= 0) onDelete(existing.widgetId)
        save()
    }

    fun replaceAll(bindings: List<ShutterBinding>) {
        val keepIds = bindings.map { it.widgetId }.filter { it >= 0 }.toSet()
        androidIds.filter { it !in keepIds }.forEach { onDelete(it) }
        items.clear()
        items += bindings
        save()
    }

    private fun save() {
        val array = JSONArray()
        for (b in items) {
            array.put(
                JSONObject()
                    .put("key", b.shortcutKey)
                    .put("id", b.widgetId)
                    .putOpt("provider", b.provider?.flattenToString())
                    .put("label", b.label),
            )
        }
        prefs.edit { putString(ITEMS, Versioned.write(VERSION, array)) }
    }

    var onDelete: (Int) -> Unit = {}

    private companion object {
        const val ITEMS = "items"
        const val VERSION = 1
    }
}
