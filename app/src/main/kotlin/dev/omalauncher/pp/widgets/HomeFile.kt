package dev.omalauncher.pp.widgets


sealed interface Tile {
    val cell: Cell?
}

data class WidgetTile(
    val file: String,
    override val cell: Cell? = null,
    val look: TileLook = TileLook.DEFAULT,
) : Tile

/**
 * How one widget's tile is drawn, over the style's widgets.*: [opacity] how much its glass covers the wallpaper
 * (widgets.opacity's, when null), and whether it has an outline at all ([border]); the focused one's shows either way.
 */
data class TileLook(
    val opacity: Double? = null,
    val border: Boolean = true,
) {
    val isDefault get() = this == DEFAULT

    companion object {
        val DEFAULT = TileLook()
    }
}
data class AppTile(
    val app: String,
    override val cell: Cell? = null,
) : Tile

data class FolderTile(
    val name: String?,
    val apps: List<String>,
    override val cell: Cell? = null,
) : Tile

/**
 * A widget from one of the phone's apps, by the id Android bound it to; [provider] says whose, for reading. Only the
 * phone adds one (Android asks the user first), so the file can move, resize and reorder them, not make new ones.
 */
data class AndroidTile(
    val provider: String,
    val id: Int,
    override val cell: Cell? = null,
) : Tile
sealed interface PageEntry {
    val background: String?
}

data class FacePage(
    val file: String,
    override val background: String? = null,
) : PageEntry

data class TilePage(
    val tiles: List<Tile>,
    override val background: String? = null,
) : PageEntry

data class HomeLayout(
    val columns: Int,
    val pages: List<PageEntry>,
)

/** Agents and the user edit layout.toml too: keys it doesn't know at the top are kept, as in style.toml. */
object HomeFile {
    const val VERSION = 1
    private const val VERSION_KEY = "version"
    private const val COLUMNS = "columns"
    private const val PAGE = "page"
    private const val OPACITY = "opacity"
    private const val BORDER = "border"

    private fun columnsKey(screen: Screen) = if (screen == Screen.MAIN) COLUMNS else "${screen.key}.$COLUMNS"

    private fun pageKey(screen: Screen) = if (screen == Screen.MAIN) PAGE else "${screen.key}.$PAGE"

    private val OWN = listOf(VERSION_KEY) + Screen.entries.flatMap { listOf(columnsKey(it), pageKey(it)) }

    /** Wider than [dev.omalauncher.pp.theme.Style.COLUMNS] takes: a newer launcher's file may say more. */
    private val COLUMN_RANGE = 1..20

    val HEADER =
        """
        |# Home's pages, left to right: a face, or tiles on a grid of `columns` columns (home.columns in
        |# ../style/style.toml sets the grid). Moving things on the phone rewrites this file, and home
        |# follows edits to it. A tile is { widget = "file.owl" }, { app = "…" }, { folder = "name", apps = [...] }
        |# or { android = "pkg/provider", id = n }, an Android app's widget, added from home's menu on the phone;
        |# at x, y (cells from the top left) and w, h wide and tall; without x and y it takes the first free spot.
        |# A widget tile may also take opacity = 0..1 (its own widgets.opacity) and border = false (no outline).
        |# A widget file or Android widget left out stays where it is, and a new file goes by its own page:, order: and size:;
        |# an app left out comes off home. An app is a package, "pkg/activity" (with "@profile" for a work
        |# profile's), "linux:<desktop id>", "owl:<file>" or "launcher:store", the app store.
        |# A foldable's cover screen has pages of its own under [cover], as [[cover.page]]; without them it
        |# starts from the pages above. With home.unfolded-layout, a Fold's inner screen has its own under
        |# [unfolded] (its columns home.unfolded-columns), starting from the pages above side by side.
        |# A page may take background = "file.jpg", an image from the style's backgrounds, or "wallpaper-name.owl", an animated wallpaper, shown behind that page only.
        |# What couldn't be read is in errors.txt next to this file.
        |
        """.trimMargin()

    data class Decoded(
        val layout: HomeLayout,
        val screens: Map<Screen, HomeLayout>,
        val problems: List<String>,
    )

    /**
     * Page numbers for [pages] in order, as [WidgetEngine.arrangePages] numbers them: the first page of tiles is
     * page 1, where home opens, the ones before it 0, -1, ... and the rest 2, 3, ....
     */
    fun numbers(pages: List<PageEntry>): List<Int> {
        val first = pages.indexOfFirst { it is TilePage }.let { if (it < 0) pages.size else it }
        return pages.indices.map { it - first + 1 }
    }

    fun backgrounds(pages: List<PageEntry>): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        numbers(pages).forEachIndexed { i, n ->
            val name = pages[i].background
            if (name != null && n !in out) out[n] = name
        }
        return out
    }

    fun encode(
        table: Map<String, Any>,
        layout: HomeLayout,
        screens: Map<Screen, HomeLayout> = emptyMap(),
    ): LinkedHashMap<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out[VERSION_KEY] = VERSION.toDouble()
        out[COLUMNS] = layout.columns.toDouble()
        for ((k, v) in table) if (k !in OWN) out[k] = v
        out[PAGE] = encodePages(layout)
        for ((screen, l) in screens) {
            if (screen == Screen.MAIN) continue
            out[columnsKey(screen)] = l.columns.toDouble()
            out[pageKey(screen)] = encodePages(l)
        }
        return out
    }

    private fun encodePages(layout: HomeLayout) =
        layout.pages.map { page ->
            when (page) {
                is FacePage -> linkedMapOf<String, Any>("face" to page.file)
                is TilePage -> linkedMapOf<String, Any>("tiles" to page.tiles.map(::encodeTile))
            }.also { out -> page.background?.let { out["background"] = it } }
        }

    private fun encodeTile(tile: Tile): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        when (tile) {
            is WidgetTile -> out["widget"] = tile.file
            is AppTile -> out["app"] = tile.app
            is FolderTile -> out["folder"] = tile.name.orEmpty()
            is AndroidTile -> {
                out["android"] = tile.provider
                out["id"] = tile.id.toDouble()
            }
        }
        tile.cell?.let { c ->
            out["x"] = c.x.toDouble()
            out["y"] = c.y.toDouble()
            if (tile is WidgetTile || tile is AndroidTile) {
                out["w"] = c.w.toDouble()
                out["h"] = c.h.toDouble()
            }
        }
        if (tile is FolderTile) out["apps"] = tile.apps
        if (tile is WidgetTile) {
            tile.look.opacity?.let { out[OPACITY] = it }
            if (!tile.look.border) out[BORDER] = false
        }
        return out
    }

    fun decode(
        table: Map<String, Any>,
        columns: Int,
        columnsOf: (Screen) -> Int = { columns },
    ): Decoded {
        val problems = ArrayList<String>()
        val screens = LinkedHashMap<Screen, HomeLayout>()
        for (screen in Screen.entries) {
            if (screen != Screen.MAIN && pageKey(screen) !in table && columnsKey(screen) !in table) continue
            screens[screen] = decodeScreen(table, screen, columnsOf(screen), problems)
        }
        return Decoded(screens.getValue(Screen.MAIN), screens, problems)
    }

    private fun decodeScreen(
        table: Map<String, Any>,
        screen: Screen,
        columns: Int,
        problems: MutableList<String>,
    ): HomeLayout {
        val prefix = if (screen == Screen.MAIN) "" else "${screen.key}."
        val pageKey = pageKey(screen)
        val cols =
            when (val v = table[columnsKey(screen)]) {
                null -> columns
                else -> whole(v)?.takeIf { it in COLUMN_RANGE } ?: columns.also { problems += "$prefix$COLUMNS: takes a whole number of columns; reading the cells as on $columns" }
            }
        val raw =
            when (val v = table[pageKey]) {
                null -> emptyList()
                is List<*> -> v
                else -> emptyList<Any>().also { problems += "$pageKey: write each page as [[$pageKey]]" }
            }
        val pages = ArrayList<PageEntry>()
        raw.forEachIndexed { i, p ->
            val where = "$prefix${PAGE} ${i + 1}"
            if (p !is Map<*, *>) {
                problems += "$where: write each page as [[$pageKey]]"
                return@forEachIndexed
            }
            for (k in p.keys) if (k != "face" && k != "tiles" && k != "background") problems += "$where: $k isn't a page's; a page has a face or tiles"
            val first = pages.size
            val face = p["face"]
            if (face != null) {
                if (face is String && face.isNotBlank()) pages += FacePage(face) else problems += "$where: face takes a widget file name in quotes"
            }
            val tiles = p["tiles"]
            if (tiles != null) {
                if (face != null) problems += "$where: a face fills its page; its tiles went on the next"
                if (tiles !is List<*>) {
                    problems += "$where: tiles takes a list, [ { widget = \"…\" }, … ]"
                } else {
                    val decoded = tiles.mapIndexedNotNull { j, t -> tile(t, "$where, tile ${j + 1}", problems) }
                    if (decoded.isNotEmpty()) pages += TilePage(decoded)
                }
            }
            val background = p["background"]
            if (background != null) {
                if (background !is String || background.isBlank()) {
                    problems += "$where: background takes an image's file name in quotes"
                } else if (pages.size == first) {
                    problems += "$where: a page has a face or tiles; its background went nowhere"
                } else {
                    val page = pages[first]
                    pages[first] =
                        when (page) {
                            is FacePage -> page.copy(background = background)
                            is TilePage -> page.copy(background = background)
                        }
                }
            }
        }
        return HomeLayout(cols, pages)
    }

    private fun tile(
        t: Any?,
        where: String,
        problems: MutableList<String>,
    ): Tile? {
        if (t !is Map<*, *>) {
            problems += "$where: write a tile as { widget = \"…\" }, { app = \"…\" }, { folder = \"…\", apps = [...] } or { android = \"…\", id = n }"
            return null
        }
        val kinds = listOf("widget", "app", "folder", "android").filter { it in t }
        if (kinds.size != 1) {
            problems += "$where: a tile is one of widget, app, folder or android"
            return null
        }
        val kind = kinds[0]
        val known =
            setOf(kind, "x", "y", "w", "h") +
                when (kind) {
                    "folder" -> setOf("apps")
                    "android" -> setOf("id")
                    "widget" -> setOf(OPACITY, BORDER)
                    else -> emptySet()
                }
        for (k in t.keys) if (k !in known) problems += "$where: $k isn't a $kind tile's"
        val name = t[kind] as? String
        if (name == null || (kind != "folder" && name.isBlank())) {
            problems += "$where: $kind takes a name in quotes"
            return null
        }
        val cell = cell(t, kind == "widget" || kind == "android", where, problems)
        return when (kind) {
            "widget" -> WidgetTile(name, cell, look(t, where, problems))
            "app" -> AppTile(name, cell)
            "android" -> {
                val id = t["id"]?.let(::whole)
                if (id == null) null.also { problems += "$where: id takes the whole number Android gave the widget" } else AndroidTile(name, id, cell)
            }
            else -> {
                val apps = (t["apps"] as? List<*>)?.filterIsInstance<String>()?.filter { it.isNotBlank() }.orEmpty()
                if (t["apps"] !is List<*> || apps.size != (t["apps"] as List<*>).size) problems += "$where: apps takes a list of apps in quotes"
                FolderTile(name.trim().ifEmpty { null }, apps, cell)
            }
        }
    }

    private fun look(
        t: Map<*, *>,
        where: String,
        problems: MutableList<String>,
    ): TileLook {
        val opacity =
            t[OPACITY]?.let { v -> (v as? Double)?.takeIf { it in 0.0..1.0 } ?: null.also { problems += "$where: $OPACITY takes a number from 0 (clear) to 1 (solid)" } }
        val border =
            when (val v = t[BORDER]) {
                null -> true
                is Boolean -> v
                else -> true.also { problems += "$where: $BORDER takes true or false" }
            }
        return TileLook(opacity, border)
    }

    private fun cell(
        t: Map<*, *>,
        sized: Boolean,
        where: String,
        problems: MutableList<String>,
    ): Cell? {
        fun get(
            key: String,
            min: Int,
        ): Int? {
            val v = t[key] ?: return null
            return whole(v)?.takeIf { it >= min } ?: null.also { problems += "$where: $key takes a whole number from $min" }
        }
        val x = get("x", 0)
        val y = get("y", 0)
        val w = if (sized) get("w", 1) else null
        val h = if (sized) get("h", 1) else null
        if (x == null || y == null) {
            if ("x" in t || "y" in t || w != null || h != null) problems += "$where: x and y place it, both or neither; it took the first free spot"
            return null
        }
        if ((w == null) != (h == null)) problems += "$where: w and h size it, both or neither"
        return Cell(x, y, if (w != null && h != null) w else 0, if (w != null && h != null) h else 0)
    }

    private fun whole(v: Any) = (v as? Double)?.takeIf { it == Math.rint(it) && kotlin.math.abs(it) < 1e6 }?.toInt()
}
