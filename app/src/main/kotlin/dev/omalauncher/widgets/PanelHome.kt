package dev.omalauncher.widgets

fun panelsOf(
    spec: String?,
    cols: Int,
    rows: Int,
    style: PanelStyle = PanelStyle(),
    saved: List<PanelLayout> = emptyList(),
): List<Panel>? = spec?.let { PanelLayouts.panels(it, cols, rows, style, saved) }?.takeIf { it.isNotEmpty() }

fun inside(
    pts: List<PanelPoint>,
    x: Double,
    y: Double,
): Boolean {
    var result = false
    var j = pts.size - 1
    for (i in pts.indices) {
        val a = pts[i]
        val b = pts[j]
        if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) result = !result
        j = i
    }
    return result
}

fun panelAt(
    panels: List<Panel>,
    cols: Int,
    rows: Int,
    x: Double,
    y: Double,
): Int {
    if (x < 0.0 || y < 0.0 || x >= 1.0 || y >= 1.0) return -1
    panels.indexOfFirst { inside(it.outline, x, y) }.takeIf { it >= 0 }?.let { return it }
    val col = (x * cols).toInt()
    val row = (y * rows).toInt()
    return panels.indexOfFirst { p -> col >= p.cell.x && col < p.cell.right && row >= p.cell.y && row < p.cell.bottom }
}

fun panelOf(
    panels: List<Panel>,
    cell: Cell,
): Int {
    panels.indexOfFirst { it.cell == cell }.takeIf { it >= 0 }?.let { return it }
    val within = panels.indices.filter { i -> panels[i].cell.let { cell.x >= it.x && cell.y >= it.y && cell.right <= it.right && cell.bottom <= it.bottom } }
    return within.singleOrNull() ?: -1
}

data class PanelAim(
    val panel: Int,
    val cell: Cell,
    val occupant: String?,
)

fun panelAim(
    panels: List<Panel>,
    items: List<Pair<String, Cell>>,
    carried: String,
    cols: Int,
    rows: Int,
    x: Double,
    y: Double,
    inFolder: Boolean = false,
): PanelAim? {
    val i = panelAt(panels, cols, rows, x, y)
    if (i < 0) return null
    val cell = panels[i].cell
    if (items.any { (key, c) -> key == carried && c.overlaps(cell) }) return null
    val occupant = items.firstOrNull { (key, c) -> key != carried && c.overlaps(cell) }?.first
    if (occupant != null && inFolder) return null
    return PanelAim(i, cell, occupant)
}

data class PanelSettle(
    val cells: Map<String, Cell>,
    val noRoom: List<String>,
)

fun settleIntoPanels(
    panels: List<Panel>,
    items: List<Pair<String, Cell?>>,
    held: List<Cell> = emptyList(),
): PanelSettle {
    val taken = BooleanArray(panels.size) { i -> held.any { it.overlaps(panels[i].cell) } }
    val placed = HashMap<String, Int>()
    for ((key, cell) in items) {
        val i = cell?.let { c -> panels.indexOfFirst { it.cell == c } } ?: -1
        if (i >= 0 && !taken[i]) {
            taken[i] = true
            placed[key] = i
        }
    }
    for ((key, cell) in items) {
        if (key in placed || cell == null) continue
        val i = panelOf(panels, cell)
        if (i >= 0 && !taken[i]) {
            taken[i] = true
            placed[key] = i
        }
    }
    val cells = LinkedHashMap<String, Cell>()
    val noRoom = ArrayList<String>()
    for ((key, cell) in items) {
        val i = placed[key] ?: taken.indexOfFirst { !it }.takeIf { it >= 0 }?.also { taken[it] = true }
        if (i == null) noRoom += key else if (panels[i].cell != cell) cells[key] = panels[i].cell
    }
    return PanelSettle(cells, noRoom)
}
