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
import dev.omalauncher.widgets.lang.STORE_APP
import org.json.JSONArray
import org.json.JSONObject

sealed interface HomeItem {
    val key: String
    val page: Int
    val size: Pair<Int, Int>?
    val minSize: Pair<Int, Int>
    val maxSize: Pair<Int, Int>? get() = null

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

data class AndroidWidgetItem(
    val appWidgetId: Int,
    override val page: Int = 1,
    val provider: ComponentName? = null,
    override val minSize: Pair<Int, Int> = 1 to 1,
    override val maxSize: Pair<Int, Int>? = null,
    override val size: Pair<Int, Int>? = null,
    val resizeMode: Int = android.appwidget.AppWidgetProviderInfo.RESIZE_BOTH,
    val providerSizeReady: Boolean = false,
    val providerSizeFits: Boolean = true,
) : HomeItem {
    override val key = "android-widget:$appWidgetId"
}

fun clampResize(
    original: Cell,
    requested: Cell,
    minimum: Pair<Int, Int>,
    maximum: Pair<Int, Int>?,
    columns: Int,
    rows: Int = Int.MAX_VALUE,
): Cell {
    if (minimum.first > columns || minimum.second > rows) return original
    val minWidth = minimum.first.coerceAtLeast(1)
    val minHeight = minimum.second.coerceAtLeast(1)
    val maxWidth = (maximum?.first ?: columns).coerceIn(minWidth, columns)
    val maxHeight = maximum?.second?.coerceAtLeast(minHeight) ?: Int.MAX_VALUE
    val width = requested.w.coerceIn(minWidth, maxWidth)
    val height = requested.h.coerceIn(minHeight, maxHeight)
    val x = if (requested.x != original.x) original.right - width else original.x
    val y = if (requested.y != original.y) original.bottom - height else original.y
    return Cell(x.coerceIn(0, columns - width), y.coerceAtLeast(0), width, height)
}

fun clampCellSize(
    cell: Cell,
    minimum: Pair<Int, Int>,
    maximum: Pair<Int, Int>?,
    columns: Int,
    rows: Int = Int.MAX_VALUE,
): Cell {
    if (minimum.first > columns || minimum.second > rows) return cell
    val minWidth = minimum.first.coerceAtLeast(1)
    val minHeight = minimum.second.coerceAtLeast(1)
    val maxWidth = (maximum?.first ?: columns).coerceIn(minWidth, columns)
    val maxHeight = maximum?.second?.coerceAtLeast(minHeight) ?: Int.MAX_VALUE
    val width = cell.w.coerceIn(minWidth, maxWidth)
    val height = cell.h.coerceIn(minHeight, maxHeight)
    return cell.copy(x = cell.x.coerceIn(0, columns - width), y = cell.y.coerceAtLeast(0), w = width, h = height)
}

data class ResizeEdges(val left: Boolean, val right: Boolean, val top: Boolean, val bottom: Boolean) {
    val any get() = left || right || top || bottom
}

fun allowedResizeEdges(edges: ResizeEdges, resizeMode: Int): ResizeEdges {
    val (width, height) = allowedResizeDimensions(resizeMode)
    return ResizeEdges(edges.left && width, edges.right && width, edges.top && height, edges.bottom && height)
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

    val isStore get() = key == STORE_APP
}

data class Folder(
    override val key: String,
    override val page: Int,
    val apps: List<Shortcut>,
    val name: String? = null,
) : HomeItem {
    override val size get() = 1 to 1
    override val minSize get() = 1 to 1
    override val resizable get() = false
}

data class FolderEntry(
    val key: String,
    val page: Int,
    val name: String? = null,
)

internal fun <T> putBack(
    before: List<T>,
    now: List<T>,
    keys: Set<String>,
    keyOf: (T) -> String,
): List<T> {
    val current = now.associateBy(keyOf)
    val known = before.mapTo(HashSet(), keyOf)
    return before.mapNotNull { if (keyOf(it) in keys) it else current[keyOf(it)] } + now.filter { keyOf(it) !in known }
}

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
            folderEntries += array.mapObjects { FolderEntry(it.getString("key"), it.optInt("page", 1), it.optString("name").ifEmpty { null }) }
        }
        val known = folderEntries.map { it.key }.toSet()
        for (i in items.indices) if (items[i].folder?.let { it !in known } == true) items[i] = items[i].copy(folder = null)
    }

    fun onGrid(screen: Screen = layout.screen): List<HomeItem> {
        if (screen == Screen.MAIN) return items.filter { it.folder == null } + folderEntries.map { f -> Folder(f.key, f.page, items.filter { it.folder == f.key }, f.name) }
        // Compose: reading it makes a page chosen on this screen recompute home's items.
        layout.pageStamp
        return items.filter { it.folder == null }.map { it.copy(page = layout.page(it.key, screen) ?: screen.fromMain(it.page)) } +
            folderEntries.map { f -> Folder(f.key, layout.page(f.key, screen) ?: screen.fromMain(f.page), items.filter { it.folder == f.key }, f.name) }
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
                    for (screen in Screen.entries) {
                        layout.cell(target.key, screen)?.let { layout.set(key, it, screen) }
                        if (screen != Screen.MAIN) layout.page(target.key, screen)?.let { layout.setPage(key, it, screen) }
                    }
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

    fun removeLinux(id: String) {
        val key = "linux:$id"
        if (items.none { it.key == key }) return
        layout.remove(key)
        remove(key)
    }

    fun addAndroidShortcut(
        shortcut: AndroidShortcut,
        page: Int,
    ) = add(Shortcut(keyOf(shortcut), page, shortcut.label, profile = shortcut.profile, androidShortcut = shortcut.ref))

    fun addOwl(
        spec: WidgetSpec,
        page: Int,
    ) = add(Shortcut(keyOf(spec), page, spec.name, owl = spec.file.name))

    fun addStore(
        label: String,
        page: Int,
    ) = add(Shortcut(STORE_APP, page, label))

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
        if (onGrid().any { it.key == shortcut.key && it.page != shortcut.page }) layout.clearCell(shortcut.key)
        val before = items.firstOrNull { it.key == shortcut.key }
        items.removeAll { it.key == shortcut.key }
        if (layout.screen == Screen.MAIN) {
            items += shortcut
        } else {
            items += shortcut.copy(page = before?.page ?: 1)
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

    class Kept(
        val keys: Set<String>,
        val items: List<Shortcut>,
        val folders: List<FolderEntry>,
    )

    fun keep(key: String): Kept {
        val folder = items.firstOrNull { it.key == key }?.folder ?: key
        val keys = items.filter { it.folder == folder }.mapTo(hashSetOf(key, folder)) { it.key }
        return Kept(keys, items.toList(), folderEntries.toList())
    }

    fun putBack(kept: Kept) {
        val apps = putBack(kept.items, items, kept.keys) { it.key }
        val folders = putBack(kept.folders, folderEntries, kept.keys) { it.key }
        items.clear()
        items += apps
        folderEntries.clear()
        folderEntries += folders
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
        for (f in folderEntries) folders.put(JSONObject().put("key", f.key).put("page", f.page).putOpt("name", f.name))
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
