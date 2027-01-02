package dev.omalauncher.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import dev.omalauncher.widgets.render.LocalHomeCovered
import dev.omalauncher.widgets.render.LocalLongPressClaim
import dev.omalauncher.widgets.render.LongPressClaim
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.foundation.pager.PagerState
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.zIndex
import dev.omalauncher.widgets.Cell
import dev.omalauncher.widgets.clampResize
import dev.omalauncher.widgets.isFacePage
import dev.omalauncher.widgets.Folder
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.widgets.HomeItem
import dev.omalauncher.widgets.WidgetLayout
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import androidx.compose.ui.unit.toOffset
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import dev.omalauncher.ui.EdgeGap
import dev.omalauncher.ui.HomeGap
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.frame

internal fun physicalGridCellAxes(cellW: Float, cellH: Float, turned: Boolean): Pair<Float, Float> =
    if (turned) cellH to cellW else cellW to cellH

@Immutable
private class Grid(
    val width: Int,
    height: Int,
    val gap: Int,
    val pad: GridPad,
    val cols: Int,
    val turned: Boolean = false,
    portraitRows: Int? = null,
    used: Int = 0,
    val per: Int = 1,
) {
    val height = height

    private val across = width - pad.left - pad.right + gap
    private val down = height - pad.top - pad.bottom + gap

    val rows = maxOf(if (turned) portraitRows ?: squareRows(down, across, cols) else squareRows(across, down, cols), used)

    val cellW = across / (if (turned) rows else cols).toFloat()
    val cellH = down / (if (turned) cols else rows).toFloat()

    fun rect(c: Cell) =
        if (turned) {
            rect(c.y, c.x, c.bottom, c.right)
        } else {
            rect(c.x, c.y, c.right, c.bottom)
        }

    fun rect(
        item: HomeItem,
        c: Cell,
    ) = if (item.isFace) IntRect(0, 0, width, height) else rect(c)

    private fun rect(
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ) = IntRect(
        (pad.left + x0 * cellW).roundToInt(),
        (pad.top + y0 * cellH).roundToInt(),
        (pad.left + x1 * cellW - gap).roundToInt(),
        (pad.top + y1 * cellH - gap).roundToInt(),
    )

    fun fit(
        c: Cell,
        item: HomeItem,
    ): Cell {
        val w = if (item.resizable) c.w.coerceIn(1, cols) else 1
        val h = if (item.resizable) c.h.coerceIn(1, rows) else 1
        return Cell(c.x.coerceIn(0, cols - w), c.y.coerceIn(0, rows - h), w, h)
    }

    fun colLine(p: Offset) = (if (turned) line(p.y, pad.top, cellH) else line(p.x, pad.left, cellW)).coerceIn(0, cols)

    fun rowLine(p: Offset) = (if (turned) line(p.x, pad.left, cellW) else line(p.y, pad.top, cellH)).coerceIn(0, rows)

    private fun line(
        px: Float,
        start: Int,
        cell: Float,
    ) = ((px - start + gap / 2f) / cell).roundToInt()

    fun edges(e: Edges) = mapGridEdges(e, turned)

    fun side(p: Offset) = (p.x / width).toInt().coerceIn(0, per - 1)

    fun local(
        p: Offset,
        side: Int,
    ) = p - Offset((side * width).toFloat(), 0f)

    fun screen(
        r: IntRect,
        side: Int,
    ) = r.translate(side * width, 0)
}

private fun squareRows(
    short: Int,
    long: Int,
    cols: Int,
) = if (short <= 0) 1 else (long / (short / cols.toFloat())).toInt().coerceIn(1, MAX_CELL_ASPECT * cols)

private const val MAX_CELL_ASPECT = 4

private fun WidgetLayout.placed(
    items: List<HomeItem>,
    g: Grid,
): List<Pair<HomeItem, Cell>> {
    val owner = owner(items)?.key
    return items.mapNotNull { item -> if (item.key == owner) item to Cell(0, 0, g.cols, g.rows) else cell(item.key)?.let { item to g.fit(it, item) } }
}

@Immutable
internal data class GridPad(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

internal fun IntRect.has(p: Offset) = p.x >= left && p.x < right && p.y >= top && p.y < bottom

internal data class Edges(
    val left: Boolean,
    val top: Boolean,
    val right: Boolean,
    val bottom: Boolean,
) {
    val any get() = left || top || right || bottom
}

internal fun mapGridEdges(edges: Edges, turned: Boolean) =
    if (turned) Edges(left = edges.top, top = edges.left, right = edges.bottom, bottom = edges.right) else edges

internal fun filterResizeEdges(raw: Edges, resizeMode: Int): Edges {
    val allowed = dev.omalauncher.widgets.allowedResizeEdges(
        dev.omalauncher.widgets.ResizeEdges(raw.left, raw.right, raw.top, raw.bottom),
        resizeMode,
    )
    return Edges(allowed.left, allowed.top, allowed.right, allowed.bottom)
}

/** Android's back gesture claims the outermost strip of the screen's side edges. */
internal fun edgesAt(
    rect: IntRect,
    p: Offset,
    grab: Int,
    sideGrab: Int,
): Edges {
    val inY = p.y > rect.top - grab && p.y < rect.bottom + grab
    val inX = p.x > rect.left - grab && p.x < rect.right + grab
    val gx = minOf(sideGrab, rect.width / 3)
    val gy = minOf(grab, rect.height / 3)
    return Edges(
        left = inY && p.x > rect.left - grab && p.x < rect.left + gx,
        top = inX && p.y > rect.top - grab && p.y < rect.top + gy,
        right = inY && p.x <= rect.right + grab && p.x > rect.right - gx,
        bottom = inX && p.y < rect.bottom + grab && p.y > rect.bottom - gy,
    )
}

internal class Carry(
    val item: HomeItem,
    val from: Int,
    val cell: Cell,
    val grab: Offset,
)

@Stable
internal class Arrange {
    var carry by mutableStateOf<Carry?>(null)

    var finger by mutableStateOf(Offset.Zero)

    var page by mutableIntStateOf(0)
    var preview by mutableStateOf<Cell?>(null)
    var swapWith by mutableStateOf<String?>(null)

    var grouping by mutableStateOf(false)

    var folder by mutableStateOf<String?>(null)

    var naming by mutableStateOf(false)

    var bar by mutableStateOf<IntRect?>(null)

    var holding by mutableStateOf(false)

    fun backInPlace(
        from: Int,
        cell: Cell,
    ) = page == from && swapWith == null && preview == cell

    fun drop() {
        carry = null
        preview = null
        swapWith = null
        grouping = false
    }
}

internal const val PAGES_KEPT_EITHER_SIDE = 2

@Stable
internal class TilesMadeOutOfSight {
    private val made = mutableStateMapOf<String, Unit>()

    operator fun contains(key: String) = key in made

    fun make(key: String) {
        made[key] = Unit
    }

    fun keepOnly(keys: Set<String>) {
        (made.keys.toSet() - keys).forEach(made::remove)
    }
}

internal fun nearestFirst(
    current: Int,
    count: Int,
    reach: Int,
): List<Int> = (0..reach).flatMap { listOf(current + it, current - it) }.distinct().filter { it in 0 until count }

@Composable
internal fun HomeGrid(
    pager: PagerState,
    keepClear: GridPad,
    slots: List<List<Int>>,
    full: (Int) -> Boolean,
    itemsOn: (Int) -> List<HomeItem>,
    layout: WidgetLayout,
    arrange: Arrange,
    selected: String?,
    locked: Boolean,
    onSelect: (String?) -> Unit,
    render: @Composable (HomeItem, Modifier, Boolean) -> Unit,
    actions: @Composable (HomeItem) -> Unit,
    onLongPressEmpty: () -> Unit,
    onDoubleTap: (() -> Unit)?,
    feed: @Composable (Int) -> Unit,
    invite: @Composable () -> Unit,
    onNoRoom: (HomeItem) -> Unit,
    onMove: (HomeItem, Int) -> Unit,
    onGroup: (Shortcut, HomeItem) -> Unit,
    onReorder: (Shortcut, String?) -> Unit,
    onRenameFolder: (Folder, String) -> Unit,
    modifier: Modifier = Modifier,
    room: Dp = 0.dp,
    turned: Boolean = false,
    side: HomeSide? = null,
    per: Int = 1,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val claims = remember { LongPressClaim() }
    val latestRender by rememberUpdatedState(render)
    val tiles = remember { HashMap<String, MovableTile>() }
    val tile: @Composable (HomeItem, Modifier, Boolean) -> Unit =
        remember {
            { item, modifier, selected ->
                // Moved, a tile whose page the pager set aside brought its deactivated nodes along, and Compose crashed
                // measuring or updating them (Play, 0.12.1).
                val held = tiles[item.key]?.takeUnless { it.setAside }
                val t = held ?: MovableTile { t, i, m, s -> latestRender(i, m.then(TileAttached(t)), s) }.also { tiles[item.key] = it }
                t.content(item, modifier, selected)
            }
        }
    val latestSlots by rememberUpdatedState(slots)
    val latestItemsOn by rememberUpdatedState(itemsOn)
    LaunchedEffect(tiles) {
        snapshotFlow { latestSlots.flatten().flatMap(latestItemsOn).flatMapTo(HashSet()) { listOf(it.key) + (it as? Folder)?.apps?.map { a -> a.key }.orEmpty() } }
            .collect { tiles.keys.retainAll(it) }
    }

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val gap = with(density) { HomeGap.roundToPx() }
        val outer = with(density) { EdgeGap.roundToPx() }
        val pad =
            GridPad(
                left = keepClear.left + if (side == HomeSide.Left) gap else outer,
                top = keepClear.top + outer,
                right = keepClear.right + if (side == HomeSide.Right) gap else outer,
                bottom = keepClear.bottom + with(density) { room.roundToPx() } + if (side == null) gap else outer,
            )
        val height = constraints.maxHeight
        val width = constraints.maxWidth / per
        val window = LocalWindowInfo.current.containerSize
        val windowSize = "${minOf(window.width, window.height)}x${maxOf(window.width, window.height)}"
        val used by remember(slots, itemsOn, layout) {
            derivedStateOf {
                slots.flatten().flatMap(itemsOn).maxOfOrNull { item ->
                    val placedBottom = layout.cell(item.key)?.let { if (item.resizable) it.bottom else it.y + 1 } ?: 0
                    val providerMinBottom =
                        if (item is dev.omalauncher.widgets.AndroidWidgetItem && item.providerSizeReady && item.providerSizeFits) {
                            item.minSize.second
                        } else {
                            0
                        }
                    maxOf(placedBottom, providerMinBottom)
                } ?: 0
            }
        }
        val cols = layout.columns
        val grid =
            remember(width, height, gap, pad, cols, turned, windowSize, used, per) {
                Grid(width, height, gap, pad, cols, turned, if (turned) layout.portraitRows(windowSize) else null, used, per)
            }
        val wide =
            remember(grid, constraints.maxWidth) {
                if (per == 1) grid else Grid(constraints.maxWidth, height, gap, pad, cols, turned, if (turned) layout.portraitRows(windowSize) else null, grid.rows)
            }
        if (!turned) SideEffect { layout.setPortraitRows(windowSize, grid.rows) }
        SideEffect {
            val (physicalCellWidth, physicalCellHeight) = physicalGridCellAxes(grid.cellW, grid.cellH, turned)
            val geometry = dev.omalauncher.widgets.WidgetGridGeometry(
                cellWidthPx = physicalCellWidth,
                cellHeightPx = physicalCellHeight,
                gapPx = gap,
                availableWidthPx = grid.width - grid.pad.left - grid.pad.right,
                availableHeightPx = grid.height - grid.pad.top - grid.pad.bottom,
                columns = layout.columns, rows = grid.rows, screen = layout.screen, turned = turned,
            )
            if (layout.geometry != geometry) layout.geometry = geometry
            layout.pageSize = wide.width to wide.height
            layout.turned = turned
        }
        val grab = with(density) { 20.dp.roundToPx() }
        val sideGrab = with(density) { 36.dp.roundToPx() }
        val edge = with(density) { 28.dp.roundToPx() }
        val current by rememberUpdatedState(Triple(slots, grid to wide, selected))
        // The gesture below outlives recomposition.
        val lockedNow by rememberUpdatedState(locked)
        val doubleTapNow by rememberUpdatedState(onDoubleTap)
        val doubleTapSlop = with(density) { DoubleTapSlop.toPx() }

        fun placedOn(
            page: Int,
            g: Grid,
        ) = layout.placed(itemsOn(page), g)

        fun pagesAt(
            slot: Int,
            slots: List<List<Int>>,
        ) = slots.getOrElse(slot) { listOf(1) }

        fun gridFor(
            shown: List<Int>,
            grids: Pair<Grid, Grid>,
        ) = if (shown.size == 1 && full(shown[0])) grids.second else grids.first

        fun sideOf(
            key: String?,
            shown: List<Int>,
        ) = if (key == null) -1 else shown.indexOfFirst { page -> itemsOn(page).any { it.key == key } }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(pager) {
                    suspend fun AwaitPointerEventScope.moveDrag(
                        downId: PointerId,
                        start: Offset,
                        item: HomeItem,
                        cell: Cell,
                        from: Int,
                        origin: IntRect,
                        folder: FolderGeometry? = null,
                    ): Boolean {
                        val inFolder = (item as? Shortcut)?.folder != null
                        val hold = start - Offset(origin.left.toFloat(), origin.top.toFloat())
                        var moved = false
                        var position = start
                        var atEdgeSince = 0L
                        var sorting = folder
                        var aim = -1
                        var aimSince = 0L
                        var outSince = 0L
                        var reordered = false
                        while (true) {
                            val waiting = atEdgeSince > 0 || aimSince > 0 || outSince > 0
                            val event = withTimeoutOrNull(if (waiting) 50L else Long.MAX_VALUE) { awaitPointerEvent(PointerEventPass.Initial) }
                            if (event != null) {
                                val c = event.changes.firstOrNull { it.id == downId } ?: break
                                c.consume()
                                if (!c.pressed) break
                                position = c.position
                            }
                            if (!moved && (position - start).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                arrange.carry = Carry(item, from, cell, hold)
                            }
                            if (!moved) continue
                            arrange.finger = position
                            val now = SystemClock.uptimeMillis()
                            val fg = sorting
                            if (fg != null) {
                                if (fg.panel.has(position)) {
                                    outSince = 0L
                                    val apps = (itemsOn(from).firstOrNull { it.key == (item as Shortcut).folder } as? Folder)?.apps.orEmpty()
                                    val to = apps.indices.minByOrNull { (fg.app(it).center.toOffset() - position).getDistanceSquared() } ?: continue
                                    when {
                                        to == apps.indexOfFirst { it.key == item.key } -> aimSince = 0L
                                        to != aim || aimSince == 0L -> aimSince = now
                                        now - aimSince > REORDER_MS -> {
                                            onReorder(item as Shortcut, apps.filter { it.key != item.key }.getOrNull(to)?.key)
                                            reordered = true
                                            aimSince = 0L
                                        }
                                    }
                                    aim = to
                                    continue
                                }
                                aimSince = 0L
                                if (outSince == 0L) outSince = now
                                if (now - outSince <= FOLDER_EXIT_MS) continue
                                arrange.folder = null
                                sorting = null
                                outSince = 0L
                            }
                            val edgeSide = if (position.x < edge) -1 else if (position.x > size.width - edge) 1 else 0
                            when {
                                edgeSide == 0 -> atEdgeSince = 0L
                                atEdgeSince == 0L -> atEdgeSince = now
                                now - atEdgeSince > PAGE_TURN_MS && !pager.isScrollInProgress -> {
                                    val next = pager.currentPage + edgeSide
                                    if (next in 0 until pager.pageCount) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch { pager.animateScrollToPage(next) }
                                    }
                                    atEdgeSince = now + PAGE_TURN_MS
                                }
                            }
                            val (slots, grids) = current
                            val over = pagesAt(pager.targetPage, slots)
                            val g = gridFor(over, grids)
                            val side = g.side(position)
                            val at = g.local(position, side)
                            val page = over.getOrNull(side)
                            if (page == null) {
                                arrange.page = from
                                arrange.preview = null
                                arrange.swapWith = null
                                arrange.grouping = false
                                continue
                            }
                            arrange.page = page
                            val others = placedOn(page, g).filter { it.first.key != item.key }
                            val under = others.lastOrNull { (o, r) -> g.rect(o, r).has(at) }
                            val groups = item is Shortcut && (under?.first is Shortcut || under?.first is Folder)
                            val target = under?.takeIf { groups || (!inFolder && !item.isFace && !it.first.isFace) }
                            val onlyFaces = isFacePage(page) && !item.isFace
                            arrange.grouping = groups
                            arrange.swapWith = target?.first?.key
                            arrange.preview =
                                if (onlyFaces) {
                                    null
                                } else if (under != null) {
                                    target?.second
                                } else {
                                    val x = g.colLine(at - hold).coerceIn(0, (g.cols - cell.w).coerceAtLeast(0))
                                    val y = g.rowLine(at - hold).coerceIn(0, (g.rows - cell.h).coerceAtLeast(0))
                                    Cell(x, y, cell.w, cell.h).takeIf { n -> others.none { it.second.overlaps(n) } }
                                }
                        }
                        val page = arrange.page
                        val target = arrange.swapWith?.let { key -> itemsOn(page).firstOrNull { it.key == key } }
                        val drop = arrange.preview
                        val grouping = arrange.grouping
                        val stayed = if (inFolder) sorting != null && aimSince == 0L && !reordered else arrange.backInPlace(from, cell)
                        arrange.drop()
                        when {
                            target != null && grouping && moved -> onGroup(item as Shortcut, target)
                            target != null ->
                                layout.cell(target.key)?.let { other ->
                                    layout.set(target.key, cell)
                                    layout.set(item.key, other)
                                    if (page != from) {
                                        onMove(target, from)
                                        onMove(item, page)
                                    }
                                }
                            drop != null && moved -> {
                                if (!item.isFace) layout.set(item.key, drop)
                                if (page != from || inFolder) onMove(item, page)
                            }
                        }
                        layout.save()
                        return moved && !stayed
                    }

                    suspend fun AwaitPointerEventScope.awaitLongPress(
                        downId: PointerId,
                        start: Offset,
                    ) = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == downId } ?: return@withTimeoutOrNull
                            if (!c.pressed || (c.position - start).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull
                        }
                    } == null

                    suspend fun AwaitPointerEventScope.trackUntilUp(
                        downId: PointerId,
                        onMove: (Offset) -> Unit = {},
                    ): Offset? {
                        while (true) {
                            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == downId } ?: return null
                            c.consume()
                            if (!c.pressed) return c.position
                            onMove(c.position)
                        }
                    }

                    suspend fun AwaitPointerEventScope.awaitPress(
                        downId: PointerId,
                        start: Offset,
                    ): Press {
                        var up = false
                        val held =
                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                while (true) {
                                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == downId } ?: return@withTimeoutOrNull
                                    if ((c.position - start).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull
                                    if (!c.pressed) {
                                        up = true
                                        return@withTimeoutOrNull
                                    }
                                }
                            } == null
                        if (held) return Press.Held
                        if (!up) return Press.Other
                        val after = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == downId }
                        return if (after != null && !after.isConsumed) Press.Tapped(after.position, after.uptimeMillis) else Press.Other
                    }

                    val doubleTaps = DoubleTaps(viewConfiguration.doubleTapTimeoutMillis, doubleTapSlop)

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val start = down.position
                        if (lockedNow) {
                            doubleTaps.reset()
                            return@awaitEachGesture
                        }
                        val (slots, grids, sel) = current
                        val shown = pagesAt(pager.currentPage, slots)
                        val g = gridFor(shown, grids)
                        val side = g.side(start)
                        val page = shown.getOrElse(side) { shown[0] }
                        val at = g.local(start, side)
                        val placed = if (side < shown.size) placedOn(page, g) else emptyList()

                        val folderPage = shown.getOrNull(sideOf(arrange.folder, shown))
                        val open = folderPage?.let { p -> itemsOn(p).firstOrNull { it.key == arrange.folder } as? Folder }
                        if (open == null) arrange.folder = null
                        if (open != null && folderPage != null) {
                            doubleTaps.reset()
                            val fg = FolderGeometry(size.width, g.height, g.pad, g.cellW, g.cellH, g.gap, open.apps.size, this)
                            val hit = open.apps.indices.firstOrNull { fg.app(it).has(start) }
                            if (open.apps.any { it.key == sel }) {
                                if (arrange.bar?.has(start) == true) return@awaitEachGesture
                                down.consume()
                                if (hit != null && open.apps[hit].key == sel) {
                                    arrange.holding = true
                                    val moved =
                                        try {
                                            moveDrag(down.id, start, open.apps[hit], Cell(0, 0, 1, 1), folderPage, fg.app(hit), fg)
                                        } finally {
                                            arrange.holding = false
                                        }
                                    if (moved) onSelect(null)
                                } else {
                                    onSelect(null)
                                    trackUntilUp(down.id)
                                }
                                return@awaitEachGesture
                            }
                            if (hit == null) {
                                down.consume()
                                if (!fg.panel.has(start)) arrange.folder = null
                                trackUntilUp(down.id)?.let { up -> arrange.naming = fg.header.has(start) && fg.header.has(up) }
                                return@awaitEachGesture
                            }
                            if (!awaitLongPress(down.id, start)) return@awaitEachGesture
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            arrange.holding = true
                            val moved =
                                try {
                                    moveDrag(down.id, start, open.apps[hit], Cell(0, 0, 1, 1), folderPage, fg.app(hit), fg)
                                } finally {
                                    arrange.holding = false
                                }
                            if (!moved) onSelect(open.apps[hit].key)
                            return@awaitEachGesture
                        }

                        val selSide = sideOf(sel, shown)
                        val selectedItem = shown.getOrNull(selSide)?.let { p -> placedOn(p, g).firstOrNull { it.first.key == sel } }
                        val selAt = g.local(start, selSide.coerceAtLeast(0))
                        if (selectedItem != null && arrange.bar?.has(selAt) == true) return@awaitEachGesture
                        if (selectedItem != null) {
                            doubleTaps.reset()
                            down.consume()
                            val (item, cell) = selectedItem
                            arrange.holding = true
                            try {
                                val rect = g.rect(item, cell)
                                val physicalEdges = if (item.resizable) edgesAt(rect, selAt, grab, sideGrab) else Edges(false, false, false, false)
                                val edges = g.edges(if (item is dev.omalauncher.widgets.AndroidWidgetItem) filterResizeEdges(physicalEdges, item.resizeMode) else physicalEdges)
                                when {
                                    edges.any -> {
                                        val others = placed.filter { it.first.key != item.key }.map { it.second }
                                        trackUntilUp(down.id) { position ->
                                            val resizeMinimum = if (item is dev.omalauncher.widgets.AndroidWidgetItem) 1 to 1 else item.minSize
                                            val minW = resizeMinimum.first.coerceAtMost(g.cols)
                                            val minH = resizeMinimum.second
                                            val p = g.local(position, selSide)
                                            val resizeHorizontal = edges.left || edges.right
                                            val resizeVertical = edges.top || edges.bottom
                                            val x0 = if (resizeHorizontal && edges.left) g.colLine(p).coerceAtMost(cell.right - minW) else cell.x
                                            val x1 = if (resizeHorizontal && edges.right) g.colLine(p).coerceAtLeast(cell.x + minW) else cell.right
                                            val y0 = if (resizeVertical && edges.top) g.rowLine(p).coerceAtMost(cell.bottom - minH) else cell.y
                                            val y1 = if (resizeVertical && edges.bottom) g.rowLine(p).coerceAtLeast(cell.y + minH) else cell.bottom
                                            val next = clampResize(cell, Cell(x0, y0, x1 - x0, y1 - y0), resizeMinimum, item.maxSize, g.cols, g.rows)
                                            if (others.none { it.overlaps(next) }) layout.set(item.key, next)
                                        }
                                        layout.save()
                                    }
                                    rect.has(selAt) -> moveDrag(down.id, start, item, cell, shown[selSide], g.screen(rect, selSide))
                                    else -> {
                                        onSelect(null)
                                        trackUntilUp(down.id)
                                    }
                                }
                            } finally {
                                arrange.holding = false
                            }
                            return@awaitEachGesture
                        }

                        val hit = placed.lastOrNull { (i, c) -> g.rect(i, c).has(at) }
                        if (hit == null || hit.first.isFace) {
                            when (val press = awaitPress(down.id, start)) {
                                is Press.Tapped -> {
                                    if (doubleTaps.tap(down.uptimeMillis, press.upAt, press.at)) doubleTapNow?.invoke()
                                    return@awaitEachGesture
                                }
                                Press.Other -> {
                                    doubleTaps.reset()
                                    return@awaitEachGesture
                                }
                                Press.Held -> doubleTaps.reset()
                            }
                            if (hit == null) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressEmpty()
                                return@awaitEachGesture
                            }
                            val held = SystemClock.uptimeMillis()
                            withTimeoutOrNull(CLAIM_MS) { while (true) awaitPointerEvent(PointerEventPass.Initial) }
                            if (claims.at < held - viewConfiguration.longPressTimeoutMillis) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPressEmpty()
                            }
                            return@awaitEachGesture
                        }
                        doubleTaps.reset()
                        if (!awaitLongPress(down.id, start)) return@awaitEachGesture
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSelect(hit.first.key)
                        arrange.holding = true
                        val moved =
                            try {
                                moveDrag(down.id, start, hit.first, hit.second, page, g.screen(g.rect(hit.first, hit.second), side))
                            } finally {
                                arrange.holding = false
                            }
                        if (moved) onSelect(null)
                    }
                },
        ) {
            CompositionLocalProvider(LocalLongPressClaim provides claims) {
                val homeCovered = LocalHomeCovered.current
                val made = remember(pager) { TilesMadeOutOfSight() }
                LaunchedEffect(pager, made) {
                    snapshotFlow {
                        if (pager.isScrollInProgress) return@snapshotFlow null
                        nearestFirst(pager.currentPage, latestSlots.size, PAGES_KEPT_EITHER_SIDE).flatMap { latestSlots[it] }.flatMap(latestItemsOn).map { it.key }
                    }.collectLatest { near ->
                        if (near == null) return@collectLatest
                        made.keepOnly(near.toSet())
                        for (key in near) {
                            if (key in made) continue
                            withFrameNanos { }
                            made.make(key)
                        }
                    }
                }
                val curl = remember(pager) { PageCurlStage(pager) }
                curl.on = pagesCurl(LauncherStyle.pageTurn, reducedMotion())
                curl.isSpread = { index -> (slots.getOrNull(index)?.size ?: 1) == 2 }
                curl.backColor = Palette.background
                LaunchedEffect(curl) { curl.run() }
                val curlOver = remember(curl, curl.on) { curl.over() }
                val flatFling = PagerDefaults.flingBehavior(pager)
                val curlFling = remember(curl, flatFling) { CurlFling(curl, flatFling) }
                HorizontalPager(
                    pager,
                    Modifier.fillMaxSize().then(curlOver),
                    beyondViewportPageCount = PAGES_KEPT_EITHER_SIDE,
                    flingBehavior = if (curl.on) curlFling else flatFling,
                    key = { slots.getOrNull(it)?.first() ?: -it },
                    userScrollEnabled = !locked,
                ) { slot ->
                    val shown = pagesAt(slot, slots)
                    val g = gridFor(shown, grid to wide)
                    val covered = remember(homeCovered, pager, slot) { { homeCovered() || pager.layoutInfo.visiblePagesInfo.none { it.index == slot } } }
                    val inSight by remember(pager, slot) { derivedStateOf { pager.layoutInfo.visiblePagesInfo.let { v -> v.isEmpty() && slot == pager.currentPage || v.any { it.index == slot } } } }
                    LaunchedEffect(inSight, shown) { if (inSight) shown.flatMap(itemsOn).forEach { made.make(it.key) } }
                    CompositionLocalProvider(LocalHomeCovered provides covered) {
                        // Compose sent the first arrow on home to the first page made, which needn't be the one showing.
                        Row(Modifier.fillMaxSize().then(curl.slot(slot)).focusProperties { onEnter = { if (slot != pager.currentPage) cancelFocusChange() } }.focusGroup()) {
                            for (page in shown) {
                                Box(Modifier.width(with(density) { g.width.toDp() }).fillMaxHeight()) {
                                    TiledPage(page, itemsOn(page), { inSight || it in made }, layout, g, arrange, selected, tile, actions, onNoRoom, feed, invite)
                                }
                            }
                        }
                    }
                }
            }

            val openFolder = arrange.folder?.let { key -> pagesAt(pager.currentPage, slots).firstNotNullOfOrNull { p -> itemsOn(p).firstOrNull { it.key == key } as? Folder } }
            if (openFolder != null) {
                val fg = FolderGeometry(width * per, grid.height, grid.pad, grid.cellW, grid.cellH, gap, openFolder.apps.size, density)
                FolderPanel(
                    openFolder,
                    fg,
                    tile,
                    arrange.carry?.item?.key,
                    selected = selected.takeIf { !arrange.holding },
                    actions = actions,
                    onBar = { arrange.bar = it },
                    naming = arrange.naming,
                    onName = { onRenameFolder(openFolder, it) },
                    onNamed = { arrange.naming = false },
                )
            }

            arrange.carry?.let { carry ->
                val r = grid.rect(carry.item, carry.cell)
                androidx.compose.runtime.key(carry.item.key) {
                    tile(
                        carry.item,
                        Modifier
                            .offset {
                                val at = arrange.finger - carry.grab
                                IntOffset(at.x.roundToInt(), at.y.roundToInt())
                            }
                            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                            .zIndex(5f)
                            .graphicsLayer {
                                scaleX = 0.96f
                                scaleY = 0.96f
                                alpha = 0.85f
                            },
                        true,
                    )
                }
            }
        }
    }
}

@Composable
private fun DropPreview(
    page: Int,
    grid: Grid,
    arrange: Arrange,
) {
    if (arrange.page != page) return
    val cell = arrange.preview ?: return
    val density = LocalDensity.current
    val r = grid.rect(cell)
    Box(
        Modifier
            .offset { IntOffset(r.left, r.top) }
            .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
            .frame(2.dp, Palette.accent, Palette.accent.copy(alpha = if (arrange.grouping) 0.35f else 0.12f)),
    )
}

private const val CLAIM_MS = 100L

private val DoubleTapSlop = 100.dp

private const val PAGE_TURN_MS = 600L

/** Launcher3's REORDER_DELAY. */
private const val REORDER_MS = 250L

/** Launcher3's ON_EXIT_CLOSE_DELAY. */
private const val FOLDER_EXIT_MS = 400L

@Composable
private fun TiledPage(
    page: Int,
    items: List<HomeItem>,
    shown: (String) -> Boolean,
    layout: WidgetLayout,
    grid: Grid,
    arrange: Arrange,
    selected: String?,
    render: @Composable (HomeItem, Modifier, Boolean) -> Unit,
    actions: @Composable (HomeItem) -> Unit,
    onNoRoom: (HomeItem) -> Unit,
    feed: @Composable (Int) -> Unit,
    invite: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val carried = arrange.carry?.item?.key
    val unplaced = items.filter { item ->
        layout.cell(item.key) == null && (item !is dev.omalauncher.widgets.AndroidWidgetItem || item.providerSizeReady)
    }.map { it.key }
    LaunchedEffect(items.map { it.key }, unplaced, grid.cols, grid.rows) {
        layout.place(items, grid.cols, grid.rows).forEach(onNoRoom)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageWidth = constraints.maxWidth
        val faceSelected = items.any { it.key == selected && it.isFace }
        if ((selected != null && !faceSelected) || (carried != null && arrange.folder == null)) {
            Canvas(Modifier.fillMaxSize()) {
                for (x in 0 until grid.cols) {
                    for (y in 0 until grid.rows) {
                        val r = grid.rect(Cell(x, y, 1, 1))
                        drawRect(
                            Palette.border.copy(alpha = 0.35f),
                            topLeft = Offset(r.left.toFloat(), r.top.toFloat()),
                            size = androidx.compose.ui.geometry.Size(r.width.toFloat(), r.height.toFloat()),
                            style = Stroke(1.dp.toPx()),
                        )
                    }
                }
            }
        }
        if (isFacePage(page) && carried == null && items.isEmpty()) {
            feed(page)
        } else if (items.none { it.key != carried } && (carried != null || LauncherStyle.emptyPageRight || page == 1)) {
            if (carried == null && !isFacePage(page)) {
                invite()
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BasicText(
                        stringResource(if (isFacePage(page) && arrange.carry?.item?.isFace != true) R.string.home_drop_face_only else R.string.home_drop_here),
                        Modifier.background(Palette.background.copy(alpha = 0.8f)).padding(horizontal = 12.dp, vertical = 6.dp),
                        style = Mono,
                    )
                }
            }
        }
        if (carried != null) DropPreview(page, grid, arrange)
        val placed = layout.placed(items, grid)
        CompositionLocalProvider(LocalTileRow provides tileRow(grid.cellH, grid.gap, density)) {
            for ((item, cell) in placed) {
                if (item.key == carried || !shown(item.key)) continue
                val rect = grid.rect(item, cell)
                androidx.compose.runtime.key(item.key) {
                    render(
                        item,
                        Modifier
                            .offset { IntOffset(rect.left, rect.top) }
                            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() }),
                        selected == item.key || arrange.swapWith == item.key,
                    )
                }
            }
        }
        val (sel, selCell) = placed.firstOrNull { it.first.key == selected } ?: (null to null)
        if (sel != null && selCell != null && carried == null) {
            val r = grid.rect(sel, selCell)
            val handle = with(density) { 14.dp.roundToPx() }
            if (sel.resizable) {
                Canvas(Modifier.fillMaxSize().zIndex(2f)) {
                    drawRect(
                        Palette.accent,
                        topLeft = Offset(r.left.toFloat(), r.top.toFloat()),
                        size = androidx.compose.ui.geometry.Size(r.width.toFloat(), r.height.toFloat()),
                        style = Stroke(3.dp.toPx()),
                    )
                    for (p in listOf(
                        Offset(r.center.x.toFloat(), r.top.toFloat()),
                        Offset(r.center.x.toFloat(), r.bottom.toFloat()),
                        Offset(r.left.toFloat(), r.center.y.toFloat()),
                        Offset(r.right.toFloat(), r.center.y.toFloat()),
                    )) {
                        drawCircle(Palette.background, handle / 2f + 2.dp.toPx(), p)
                        drawCircle(Palette.accent, handle / 2f, p)
                    }
                }
                // Android honours at most 200dp of back gesture exclusion per edge.
                val zoneW = with(density) { 48.dp.roundToPx() }
                val zoneH = minOf(r.height, with(density) { 160.dp.roundToPx() })
                for (x in listOf(r.left, r.right)) {
                    Box(
                        Modifier
                            .offset { IntOffset(x - zoneW / 2, r.center.y - zoneH / 2) }
                            .size(with(density) { zoneW.toDp() }, with(density) { zoneH.toDp() })
                            .systemGestureExclusion(),
                    )
                }
            }
            if (!arrange.holding) {
                val barGap = with(density) { 8.dp.roundToPx() }
                val inset = with(density) { 28.dp.roundToPx() }
                fun at(size: IntSize): IntOffset {
                    val above = r.top - size.height - barGap
                    val below = r.bottom + barGap
                    return when {
                        above >= grid.pad.top -> IntOffset(r.left.coerceAtMost(pageWidth - grid.pad.right - size.width).coerceAtLeast(grid.pad.left), above)
                        below + size.height <= grid.height - grid.pad.bottom + grid.gap -> IntOffset(r.left.coerceAtMost(pageWidth - grid.pad.right - size.width).coerceAtLeast(grid.pad.left), below)
                        else -> IntOffset(r.center.x - size.width / 2, r.top + inset)
                    }
                }
                DisposableEffect(Unit) { onDispose { arrange.bar = null } }
                Box(
                    Modifier
                        .zIndex(3f)
                        .layout { measurable, constraints ->
                            val bar = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            layout(bar.width, bar.height) { bar.place(at(IntSize(bar.width, bar.height))) }
                        }
                        .onSizeChanged { arrange.bar = IntRect(at(it), it) },
                ) { actions(sel) }
            }
        }
    }
}

/**
 * Compose's pager keeps pages it scrolled away from for reuse with their nodes deactivated, which detaches the tile's
 * modifier node.
 */
private class MovableTile(
    render: @Composable (MovableTile, HomeItem, Modifier, Boolean) -> Unit,
) {
    val content = movableContentOf { item: HomeItem, modifier: Modifier, selected: Boolean -> render(this, item, modifier, selected) }

    var node: Modifier.Node? = null

    val setAside get() = node?.isAttached == false
}

private class TileAttached(
    private val tile: MovableTile,
) : ModifierNodeElement<Modifier.Node>() {
    override fun create() = object : Modifier.Node() {}.also { tile.node = it }

    override fun update(node: Modifier.Node) {
        tile.node = node
    }

    override fun equals(other: Any?) = other is TileAttached && other.tile === tile

    override fun hashCode() = System.identityHashCode(tile)
}
