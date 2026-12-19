package dev.omalauncher.widgets

sealed interface Tile {
    val cell: Cell?
}

data class WidgetTile(
    val file: String,
    override val cell: Cell? = null,
) : Tile

data class AppTile(
    val app: String,
    override val cell: Cell? = null,
) : Tile

data class FolderTile(
    val name: String?,
    val apps: List<String>,
    override val cell: Cell? = null,
) : Tile

data class AndroidWidgetTile(
    val appWidgetId: Int,
    val provider: String? = null,
    override val cell: Cell? = null,
) : Tile

sealed interface PageEntry

data class FacePage(
    val file: String,
) : PageEntry

data class TilePage(
    val tiles: List<Tile>,
) : PageEntry

data class HomeLayout(
    val columns: Int,
    val pages: List<PageEntry>,
)

internal fun appendAndroidWidgetTiles(
    pages: List<PageEntry>,
    widgets: List<Pair<Int?, AndroidWidgetTile>>,
): List<PageEntry> {
    val result = pages.toMutableList()
    for ((targetPage, tile) in widgets) {
        val targetIndex = targetPage?.let { HomeFile.numbers(result).indexOf(it) } ?: -1
        when {
            targetIndex >= 0 && result[targetIndex] is TilePage -> {
                val page = result[targetIndex] as TilePage
                result[targetIndex] = page.copy(tiles = page.tiles + tile)
            }
            targetIndex >= 0 -> result.add(targetIndex + 1, TilePage(listOf(tile)))
            targetPage != null -> {
                val firstTile = result.indexOfFirst { it is TilePage }.let { if (it < 0) result.size else it }
                val insertion = (firstTile + targetPage - 1).coerceIn(0, result.size)
                result.add(insertion, TilePage(listOf(tile)))
            }
            else -> {
                val lastTile = result.indexOfLast { it is TilePage }
                if (lastTile >= 0) {
                    val page = result[lastTile] as TilePage
                    result[lastTile] = page.copy(tiles = page.tiles + tile)
                } else {
                    result += TilePage(listOf(tile))
                }
            }
        }
    }
    return result
}

internal fun declaredAndroidWidgetIds(layouts: Iterable<HomeLayout>): Set<Int> =
    buildSet {
        layouts.forEach { layout ->
            layout.pages.filterIsInstance<TilePage>().forEach { page ->
                page.tiles.filterIsInstance<AndroidWidgetTile>().forEach { add(it.appWidgetId) }
            }
        }
    }

/** Agents and the user edit layout.toml too: keys it doesn't know at the top are kept, as in style.toml. */
object HomeFile {
    const val VERSION = 1
    private const val VERSION_KEY = "version"
    private const val COLUMNS = "columns"
    private const val PAGE = "page"

    private fun columnsKey(screen: Screen) = if (screen == Screen.MAIN) COLUMNS else "${screen.key}.$COLUMNS"

    private fun pageKey(screen: Screen) = if (screen == Screen.MAIN) PAGE else "${screen.key}.$PAGE"

    private val OWN = listOf(VERSION_KEY) + Screen.entries.flatMap { listOf(columnsKey(it), pageKey(it)) }

    /** Wider than [dev.omalauncher.theme.Style.COLUMNS] takes: a newer launcher's file may say more. */
    private val COLUMN_RANGE = 1..20

    val HEADER =
        """
        |# Home's pages, left to right: a face, or tiles on a grid of `columns` columns (home.columns in
        |# ../style/style.toml sets the grid). Moving things on the phone rewrites this file, and home
        |# follows edits to it. A tile is { widget = "file.owl" }, { app = "…" }, { folder = "name", apps = [...] }
        |# or { androidWidget = <id>, provider = "package/class" }. Tiles can be placed at x, y and sized w, h; without a place it takes
        |# the first free spot.
        |# A widget file left out stays where it is, and a new one goes by its own page:, order: and size:;
        |# an app left out comes off home. An app is a package, "pkg/activity" (with "@profile" for a work
        |# profile's), "linux:<desktop id>", "owl:<file>" or "launcher:store", the app store.
        |# A foldable's cover screen has pages of its own under [cover], as [[cover.page]]; without them it
        |# starts from the pages above. With home.unfolded-layout, a Fold's inner screen has its own under
        |# [unfolded] (its columns home.unfolded-columns), starting from the pages above side by side.
        |# What couldn't be read is in errors.txt next to this file.
        |
        """.trimMargin()

    data class Decoded(
        val layout: HomeLayout,
        val screens: Map<Screen, HomeLayout>,
        val problems: List<String>,
        val isValid: Boolean,
    )

    /**
     * Page numbers for [pages] in order, as [WidgetEngine.arrangePages] numbers them: the first page of tiles is
     * page 1, where home opens, the ones before it 0, -1, ... and the rest 2, 3, ....
     */
    fun numbers(pages: List<PageEntry>): List<Int> {
        val first = pages.indexOfFirst { it is TilePage }.let { if (it < 0) pages.size else it }
        return pages.indices.map { it - first + 1 }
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
            }
        }

    private fun encodeTile(tile: Tile): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        when (tile) {
            is WidgetTile -> out["widget"] = tile.file
            is AppTile -> out["app"] = tile.app
            is FolderTile -> out["folder"] = tile.name.orEmpty()
            is AndroidWidgetTile -> {
                out["androidWidget"] = tile.appWidgetId.toDouble()
                tile.provider?.let { out["provider"] = it }
            }
        }
        tile.cell?.let { c ->
            out["x"] = c.x.toDouble()
            out["y"] = c.y.toDouble()
            if (tile is WidgetTile || tile is AndroidWidgetTile) {
                out["w"] = c.w.toDouble()
                out["h"] = c.h.toDouble()
            }
        }
        if (tile is FolderTile) out["apps"] = tile.apps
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
        return Decoded(screens.getValue(Screen.MAIN), screens, problems, problems.isEmpty())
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
            for (k in p.keys) if (k != "face" && k != "tiles") problems += "$where: $k isn't a page's; a page has a face or tiles"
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
        }
        return HomeLayout(cols, pages)
    }

    private fun tile(
        t: Any?,
        where: String,
        problems: MutableList<String>,
    ): Tile? {
        if (t !is Map<*, *>) {
            problems += "$where: write a tile as { widget = \"…\" }, { app = \"…\" }, { folder = \"…\", apps = [...] } or { androidWidget = <id> }"
            return null
        }
        val kinds = listOf("widget", "app", "folder", "androidWidget").filter { it in t }
        if (kinds.size != 1) {
            problems += "$where: a tile is one of widget, app, folder or androidWidget"
            return null
        }
        val kind = kinds[0]
        val known = setOf(kind, "x", "y", "w", "h") + when (kind) {
            "folder" -> setOf("apps")
            "androidWidget" -> setOf("provider")
            else -> emptySet()
        }
        for (k in t.keys) if (k !in known) problems += "$where: $k isn't a $kind tile's"
        if (kind == "androidWidget") {
            val id = whole(t[kind] ?: Double.NaN)?.takeIf { it >= 0 }
            if (id == null) {
                problems += "$where: androidWidget takes a non-negative widget ID"
                return null
            }
            val provider = t["provider"] as? String
            if ("provider" in t && (provider == null || !validProvider(provider))) {
                problems += "$where: provider takes a flattened component name in quotes"
            }
            return AndroidWidgetTile(id, provider, cell(t, true, where, problems))
        }
        val name = t[kind] as? String
        if (name == null || (kind != "folder" && name.isBlank())) {
            problems += "$where: $kind takes a name in quotes"
            return null
        }
        val cell = cell(t, kind == "widget", where, problems)
        return when (kind) {
            "widget" -> WidgetTile(name, cell)
            "app" -> AppTile(name, cell)
            else -> {
                val apps = (t["apps"] as? List<*>)?.filterIsInstance<String>()?.filter { it.isNotBlank() }.orEmpty()
                if (t["apps"] !is List<*> || apps.size != (t["apps"] as List<*>).size) problems += "$where: apps takes a list of apps in quotes"
                FolderTile(name.trim().ifEmpty { null }, apps, cell)
            }
        }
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

    private fun validProvider(value: String): Boolean {
        val separator = value.indexOf('/')
        if (separator <= 0 || separator == value.lastIndex) return false
        val packageName = value.substring(0, separator)
        val className = value.substring(separator + 1)
        return packageName.split('.').all { it.isNotBlank() } &&
            className.isNotBlank() && className.none(Char::isWhitespace)
    }
}
