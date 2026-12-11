package dev.omalauncher.widgets

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.core.content.edit
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapObjects
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

data class PanelPoint(
    val x: Double,
    val y: Double,
)

data class PanelRect(
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
)

data class Panel(
    val cell: Cell,
    val outline: List<PanelPoint>,
    val bleed: List<PanelPoint>?,
    val inner: PanelRect,
) {
    val area: Double get() = polygonArea(outline)
}

sealed interface PanelCut {
    data object Leaf : PanelCut

    data class Across(
        val from: Double,
        val to: Double,
        val above: PanelCut,
        val below: PanelCut,
    ) : PanelCut

    data class Down(
        val from: Double,
        val to: Double,
        val left: PanelCut,
        val right: PanelCut,
    ) : PanelCut
}

data class PanelStyle(
    val marginLeft: Double = 2.4,
    val marginRight: Double = 2.4,
    val marginTop: Double = 3.0,
    val marginBottom: Double = 4.4,
    val gutterRows: Double = 2.3,
    val gutterCols: Double = 1.1,
    val pad: Double = 1.1,
)

data class PanelLayout(
    val id: String,
    val name: String,
    val tree: PanelCut,
)

object PanelLayouts {
    const val PAGE_W = 60.0
    const val PAGE_H = 96.0

    private val L = PanelCut.Leaf
    private fun h(from: Double, to: Double, above: PanelCut, below: PanelCut) = PanelCut.Across(from, to, above, below)
    private fun v(from: Double, to: Double, left: PanelCut, right: PanelCut) = PanelCut.Down(from, to, left, right)

    val all: List<PanelLayout> =
        listOf(
            PanelLayout("opening", "Opening", h(38.0, 38.0, L, h(62.0, 57.0, v(30.0, 30.0, L, L), v(23.0, 23.0, L, L)))),
            PanelLayout("beats", "Three beats", h(33.0, 33.0, L, h(63.0, 63.0, L, L))),
            PanelLayout("tallstack", "Tall + stack", v(29.0, 29.0, L, h(35.0, 35.0, L, h(65.0, 65.0, L, L)))),
            PanelLayout("action5", "Action 5", h(36.0, 36.0, v(27.0, 33.0, L, L), h(66.0, 66.0, L, v(24.0, 24.0, L, L)))),
            PanelLayout("splash3", "Splash + 3", h(47.0, 47.0, L, v(31.0, 31.0, L, h(72.0, 72.0, L, L)))),
            PanelLayout("yonkoma", "4-koma strip", h(25.5, 25.5, L, h(48.0, 48.0, L, h(70.5, 70.5, L, L)))),
            PanelLayout("grid6", "Grid of 6", h(33.0, 33.0, v(30.0, 30.0, L, L), h(64.0, 64.0, v(30.0, 30.0, L, L), v(30.0, 30.0, L, L)))),
            PanelLayout("splash", "Full splash", L),
        )

    val ids: List<String> = all.map { it.id }

    fun known(id: String?): Boolean = id != null && all.any { it.id == id }

    fun layout(id: String): PanelLayout? = all.firstOrNull { it.id == id }

    fun name(
        id: String,
        saved: List<PanelLayout> = emptyList(),
    ): String? = layout(id)?.name ?: saved.firstOrNull { it.id == id }?.name

    fun resolveTree(
        spec: String,
        saved: List<PanelLayout> = emptyList(),
    ): PanelCut? = layout(spec)?.tree ?: saved.firstOrNull { it.id == spec }?.tree ?: decodeCut(spec)

    fun isValidSpec(
        spec: String,
        saved: List<PanelLayout> = emptyList(),
    ): Boolean = resolveTree(spec, saved) != null

    fun encodeCut(cut: PanelCut): String =
        when (cut) {
            PanelCut.Leaf -> "L"
            is PanelCut.Across -> "h(${fmt(cut.from)},${fmt(cut.to)},${encodeCut(cut.above)},${encodeCut(cut.below)})"
            is PanelCut.Down -> "v(${fmt(cut.from)},${fmt(cut.to)},${encodeCut(cut.left)},${encodeCut(cut.right)})"
        }

    fun decodeCut(text: String): PanelCut? {
        val s = text.trim()
        if (s.isEmpty()) return null
        val parser = CutParser(s)
        val cut = parser.parse() ?: return null
        parser.skipSpaces()
        return if (parser.atEnd) cut else null
    }

    private fun fmt(v: Double): String = if (v == Math.rint(v)) v.toInt().toString() else v.toString()

    fun panels(
        spec: String,
        columns: Int,
        rows: Int,
        style: PanelStyle = PanelStyle(),
        saved: List<PanelLayout> = emptyList(),
    ): List<Panel> {
        val tree = resolveTree(spec, saved) ?: return emptyList()
        return panels(tree, columns, rows, style)
    }

    fun panels(
        tree: PanelCut,
        columns: Int,
        rows: Int,
        style: PanelStyle = PanelStyle(),
    ): List<Panel> {
        if (columns < 1 || rows < 1) return emptyList()
        return cut(tree, columns, rows, style) ?: emptyList()
    }

    fun fits(
        spec: String,
        columns: Int,
        rows: Int,
        style: PanelStyle = PanelStyle(),
        saved: List<PanelLayout> = emptyList(),
    ): Boolean = panels(spec, columns, rows, style, saved).isNotEmpty()

    private class Cells(
        val c0: Int,
        val r0: Int,
        val c1: Int,
        val r1: Int,
    )

    private class Raw(
        val pts: List<PanelPoint>,
        val bleed: List<PanelPoint>,
        val cells: Cells,
    )

    private fun cut(
        tree: PanelCut,
        columns: Int,
        rows: Int,
        style: PanelStyle,
    ): List<Panel>? {
        val cellW = PAGE_W / columns
        val cellH = PAGE_H / rows
        val out = ArrayList<Raw>()
        fun rec(
            node: PanelCut,
            poly: List<PanelPoint>,
            bleed: List<PanelPoint>,
            cells: Cells,
        ): Boolean {
            val p1: PanelPoint
            val p2: PanelPoint
            val gutter: Double
            val a: Cells
            val b: Cells
            val first: PanelCut
            val second: PanelCut
            when (node) {
                PanelCut.Leaf -> {
                    out += Raw(poly, bleed, cells)
                    return poly.size >= 3
                }
                is PanelCut.Across -> {
                    if (cells.r1 - cells.r0 < 2) return false
                    val mx = (cells.c0 + cells.c1) / 2.0 * cellW
                    val y = node.from + (node.to - node.from) * mx / PAGE_W
                    val r = (y / cellH).roundToInt().coerceIn(cells.r0 + 1, cells.r1 - 1)
                    p1 = PanelPoint(0.0, node.from)
                    p2 = PanelPoint(PAGE_W, node.to)
                    gutter = style.gutterRows
                    a = Cells(cells.c0, cells.r0, cells.c1, r)
                    b = Cells(cells.c0, r, cells.c1, cells.r1)
                    first = node.above
                    second = node.below
                }
                is PanelCut.Down -> {
                    if (cells.c1 - cells.c0 < 2) return false
                    val my = (cells.r0 + cells.r1) / 2.0 * cellH
                    val x = node.from + (node.to - node.from) * my / PAGE_H
                    val c = (x / cellW).roundToInt().coerceIn(cells.c0 + 1, cells.c1 - 1)
                    p1 = PanelPoint(node.to, PAGE_H)
                    p2 = PanelPoint(node.from, 0.0)
                    gutter = style.gutterCols
                    a = Cells(cells.c0, cells.r0, c, cells.r1)
                    b = Cells(c, cells.r0, cells.c1, cells.r1)
                    first = node.left
                    second = node.right
                }
            }
            return rec(first, clip(poly, p1, p2, -1.0, gutter / 2), clip(bleed, p1, p2, -1.0, gutter / 2), a) &&
                rec(second, clip(poly, p1, p2, 1.0, gutter / 2), clip(bleed, p1, p2, 1.0, gutter / 2), b)
        }
        val page =
            listOf(
                PanelPoint(style.marginLeft, style.marginTop),
                PanelPoint(PAGE_W - style.marginRight, style.marginTop),
                PanelPoint(PAGE_W - style.marginRight, PAGE_H - style.marginBottom),
                PanelPoint(style.marginLeft, PAGE_H - style.marginBottom),
            )
        val sheet =
            listOf(
                PanelPoint(0.0, 0.0),
                PanelPoint(PAGE_W, 0.0),
                PanelPoint(PAGE_W, PAGE_H),
                PanelPoint(0.0, PAGE_H),
            )
        if (!rec(tree, page, sheet, Cells(0, 0, columns, rows))) return null
        fun frac(pts: List<PanelPoint>) = pts.map { PanelPoint(it.x / PAGE_W, it.y / PAGE_H) }
        return out.map { raw ->
            val xs = raw.pts.map { it.x }.sorted()
            val ys = raw.pts.map { it.y }.sorted()
            val n = raw.pts.size
            val pad = style.pad
            val inner =
                PanelRect(
                    (xs[1] + pad) / PAGE_W,
                    (ys[1] + pad) / PAGE_H,
                    ((xs[n - 2] - xs[1] - 2 * pad) / PAGE_W).coerceAtLeast(0.0),
                    ((ys[n - 2] - ys[1] - 2 * pad) / PAGE_H).coerceAtLeast(0.0),
                )
            val wide = raw.cells.c0 == 0 && raw.cells.c1 == columns
            Panel(
                Cell(raw.cells.c0, raw.cells.r0, raw.cells.c1 - raw.cells.c0, raw.cells.r1 - raw.cells.r0),
                frac(raw.pts),
                if (wide) frac(raw.bleed) else null,
                inner,
            )
        }
    }

    private fun clip(
        poly: List<PanelPoint>,
        p1: PanelPoint,
        p2: PanelPoint,
        sign: Double,
        off: Double,
    ): List<PanelPoint> {
        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val len = hypot(dx, dy)
        if (len <= 0.0) return emptyList()
        fun f(p: PanelPoint) = sign * ((dx * (p.y - p1.y) - dy * (p.x - p1.x)) / len) - off
        val out = ArrayList<PanelPoint>()
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val fa = f(a)
            val fb = f(b)
            if (fa >= 0) out += a
            if ((fa >= 0) != (fb >= 0)) {
                val t = fa / (fa - fb)
                out += PanelPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            }
        }
        return out
    }

    private class CutParser(private val s: String) {
        private var i = 0
        val atEnd get() = i >= s.length

        fun skipSpaces() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun parse(depth: Int = 0): PanelCut? {
            if (depth > MAX_DEPTH) return null
            skipSpaces()
            if (i >= s.length) return null
            val ch = s[i]
            if (ch == 'L') {
                i++
                return PanelCut.Leaf
            }
            if (ch != 'h' && ch != 'v') return null
            i++
            if (!consume('(')) return null
            val from = parseNumber() ?: return null
            if (!consume(',')) return null
            val to = parseNumber() ?: return null
            if (!consume(',')) return null
            val first = parse(depth + 1) ?: return null
            if (!consume(',')) return null
            val second = parse(depth + 1) ?: return null
            if (!consume(')')) return null
            val limit = if (ch == 'h') PAGE_H else PAGE_W
            if (from <= 0.0 || from >= limit || to <= 0.0 || to >= limit) return null
            return if (ch == 'h') PanelCut.Across(from, to, first, second) else PanelCut.Down(from, to, first, second)
        }

        private fun consume(expected: Char): Boolean {
            skipSpaces()
            if (i < s.length && s[i] == expected) {
                i++
                return true
            }
            return false
        }

        private fun parseNumber(): Double? {
            skipSpaces()
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (i == start) return null
            return s.substring(start, i).toDoubleOrNull()?.takeIf { it.isFinite() }
        }

        companion object {
            const val MAX_DEPTH = 12
        }
    }
}

internal fun polygonArea(pts: List<PanelPoint>): Double =
    abs(pts.indices.sumOf { i -> val p = pts[i]; val q = pts[(i + 1) % pts.size]; p.x * q.y - q.x * p.y }) / 2.0

class SavedPanelLayouts(context: Context) {
    private val prefs = context.getSharedPreferences("panel_layouts", Context.MODE_PRIVATE)
    val items = mutableStateListOf<PanelLayout>()

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items +=
                array.mapObjects { o ->
                    val id = o.getString("id")
                    val name = o.optString("name", id)
                    val cut = PanelLayouts.decodeCut(o.getString("cut"))
                    if (cut != null) PanelLayout(id, name, cut) else null
                }.filterNotNull()
        }
    }

    fun save(layout: PanelLayout) {
        items.removeAll { it.id == layout.id }
        items += layout
        persist()
    }

    fun remove(id: String) {
        if (items.removeAll { it.id == id }) persist()
    }

    private fun persist() {
        val array = JSONArray()
        for (l in items) {
            array.put(JSONObject().put("id", l.id).put("name", l.name).put("cut", PanelLayouts.encodeCut(l.tree)))
        }
        prefs.edit { putString(ITEMS, Versioned.write(VERSION, array)) }
    }

    private companion object {
        const val ITEMS = "items"
        const val VERSION = 1
    }
}
