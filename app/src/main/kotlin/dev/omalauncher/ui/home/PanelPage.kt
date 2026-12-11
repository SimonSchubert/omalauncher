package dev.omalauncher.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.graphics.createBitmap
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Palette
import dev.omalauncher.widgets.ArtItem
import dev.omalauncher.widgets.Cell
import dev.omalauncher.widgets.HomeItem
import dev.omalauncher.widgets.Panel
import dev.omalauncher.widgets.PanelPoint
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.widgets.inside
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val APP_MAX_SIZE = 96.dp

private class PolygonShape(
    private val pts: List<Offset>,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Generic(polygonPath(pts))
}

private fun polygonPath(pts: List<Offset>) =
    Path().apply {
        pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }

private fun alongEdge(
    a: PanelPoint,
    b: PanelPoint,
): Boolean {
    val e = 1e-6
    return (abs(a.x) < e && abs(b.x) < e) ||
        (abs(a.x - 1) < e && abs(b.x - 1) < e) ||
        (abs(a.y) < e && abs(b.y) < e) ||
        (abs(a.y - 1) < e && abs(b.y - 1) < e)
}

internal fun panelOccupants(
    panels: List<Panel>,
    items: List<HomeItem>,
    cellOf: (String) -> Cell?,
): List<HomeItem?> {
    val used = HashSet<String>()
    val out = MutableList<HomeItem?>(panels.size) { null }
    for ((i, p) in panels.withIndex()) {
        items.firstOrNull { it.key !in used && cellOf(it.key) == p.cell }?.let {
            out[i] = it
            used += it.key
        }
    }
    for ((i, p) in panels.withIndex()) {
        if (out[i] != null) continue
        items.firstOrNull { it.key !in used && cellOf(it.key)?.overlaps(p.cell) == true }?.let {
            out[i] = it
            used += it.key
        }
    }
    return out
}

@Composable
internal fun PanelPageView(
    page: Int,
    items: List<HomeItem>,
    cellOf: (String) -> Cell?,
    panels: List<Panel>,
    area: IntRect,
    room: IntSize,
    carried: String?,
    aim: () -> Cell?,
    selected: String?,
    render: @Composable (HomeItem, Modifier, Boolean) -> Unit,
    onEmptyTap: (Cell) -> Unit,
) {
    val density = LocalDensity.current
    val ink = Palette.foreground
    val spot = Palette.accent
    val held = panelOccupants(panels, items, cellOf)

    fun px(p: PanelPoint) = Offset(area.left + p.x.toFloat() * area.width, area.top + p.y.toFloat() * area.height)

    fun bled(p: PanelPoint): Offset {
        val o = px(p)
        val e = 1e-6
        return Offset(
            when {
                abs(p.x) < e -> 0f
                abs(p.x - 1) < e -> room.width.toFloat()
                else -> o.x
            },
            when {
                abs(p.y) < e -> 0f
                abs(p.y - 1) < e -> room.height.toFloat()
                else -> o.y
            },
        )
    }

    val frame = with(density) { LauncherStyle.focusWidth.toPx() }
    val toneBrush =
        remember(density.density, ink) {
            ShaderBrush(ImageShader(screentoneBitmap(with(density) { 6.dp.toPx() }, with(density) { 1.dp.toPx() }), TileMode.Repeated, TileMode.Repeated))
        }

    for ((i, panel) in panels.withIndex()) key(i) {
        val item = held[i]
        val lifted = item != null && item.key == carried
        val art = (item as? ArtItem)?.takeIf { !lifted }
        val shape = if (art != null) panel.bleed ?: panel.outline else panel.outline
        val pts = if (art != null && panel.bleed != null) shape.map(::bled) else shape.map(::px)
        val box = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
        key(item?.key) {
            Box(
                Modifier
                    .offset { IntOffset(box.left.roundToInt(), box.top.roundToInt()) }
                    .size(with(density) { box.width.toDp() }, with(density) { box.height.toDp() })
                    .clip(PolygonShape(pts.map { it - box.topLeft })),
            ) {
                when {
                    art != null -> render(art, Modifier.fillMaxSize(), false)
                    item == null || lifted -> {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(Palette.surface.copy(alpha = if (lifted) 0.35f else 0.5f))
                            drawRect(toneBrush, alpha = if (lifted) 0.18f else 0.12f)
                        }
                    }
                    else -> {
                        val inner = panel.inner
                        val at = px(PanelPoint(inner.x, inner.y)) - box.topLeft - Offset(frame, frame)
                        val most = if (item is Shortcut) with(density) { APP_MAX_SIZE.toPx() } else Float.MAX_VALUE
                        val w = (inner.w * area.width).toFloat().coerceAtMost(most) + 2 * frame
                        val h = (inner.h * area.height).toFloat().coerceAtMost(most) + 2 * frame
                        val roomW = (inner.w * area.width).toFloat() + 2 * frame
                        val roomH = (inner.h * area.height).toFloat() + 2 * frame
                        Box(
                            Modifier
                                .offset { IntOffset((at.x + frame).roundToInt(), (at.y + frame).roundToInt()) }
                                .size(with(density) { (roomW - 2 * frame).coerceAtLeast(0f).toDp() }, with(density) { (roomH - 2 * frame).coerceAtLeast(0f).toDp() }),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(with(density) { (w - 2 * frame).coerceAtLeast(0f).toDp() }, with(density) { (h - 2 * frame).coerceAtLeast(0f).toDp() })
                                    .graphicsLayer { clip = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                render(item, Modifier.requiredSize(with(density) { w.toDp() }, with(density) { h.toDp() }), selected == item.key)
                            }
                        }
                    }
                }
            }
        }
        if (item == null && carried == null) {
            Box(
                Modifier
                    .offset { IntOffset(box.left.roundToInt(), box.top.roundToInt()) }
                    .size(with(density) { box.width.toDp() }, with(density) { box.height.toDp() })
                    .pointerInput(page, i) {
                        detectTapGestures(
                            onLongPress = {},
                            onTap = { at ->
                                val fx = ((at.x + box.left - area.left) / area.width.coerceAtLeast(1)).toDouble()
                                val fy = ((at.y + box.top - area.top) / area.height.coerceAtLeast(1)).toDouble()
                                if (inside(shape, fx, fy)) onEmptyTap(panel.cell)
                            },
                        )
                    },
            )
        }
    }

    val inkWidth = with(density) { 2.dp.toPx() }
    val bold = with(density) { 3.dp.toPx() }
    val dash = with(density) { floatArrayOf(4.dp.toPx(), 3.dp.toPx()) }
    Canvas(Modifier.fillMaxSize().zIndex(1f)) {
        val target = aim()
        for ((i, panel) in panels.withIndex()) {
            val item = held[i]
            val lifted = item != null && item.key == carried
            val bleeds = item is ArtItem && !lifted && panel.bleed != null
            val shape = if (bleeds) panel.bleed else panel.outline
            val at: (PanelPoint) -> Offset = if (bleeds) ::bled else ::px
            val path = Path()
            for (j in shape.indices) {
                val a = shape[j]
                val b = shape[(j + 1) % shape.size]
                if (bleeds && alongEdge(a, b)) continue
                at(a).let { path.moveTo(it.x, it.y) }
                at(b).let { path.lineTo(it.x, it.y) }
            }
            when {
                target == panel.cell && carried != null -> {
                    drawPath(polygonPath(shape.map(at)), spot.copy(alpha = 0.12f))
                    drawPath(path, spot, style = Stroke(bold))
                }
                lifted -> drawPath(path, ink, style = Stroke(inkWidth, pathEffect = PathEffect.dashPathEffect(dash)))
                item != null && item.key == selected -> drawPath(path, spot, style = Stroke(bold))
                else -> drawPath(path, ink, style = Stroke(inkWidth))
            }
        }
    }
}

private fun screentoneBitmap(
    step: Float,
    radius: Float,
): ImageBitmap {
    val side = max(2, step.roundToInt())
    val bitmap = createBitmap(side, side)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.argb(140, 128, 128, 128) }
    android.graphics.Canvas(bitmap).drawCircle(side / 2f, side / 2f, max(0.6f, radius), paint)
    return bitmap.asImageBitmap()
}
