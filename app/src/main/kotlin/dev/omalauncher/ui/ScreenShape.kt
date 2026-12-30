package dev.omalauncher.ui

import android.content.res.Resources
import android.os.Build
import android.os.Parcel
import android.view.DisplayShape
import android.view.RoundedCorner
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import androidx.annotation.MainThread
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import java.util.Objects
import kotlin.math.abs
import kotlin.math.hypot

@Immutable
class ScreenShape internal constructor(
    private val width: Int,
    private val height: Int,
    private val rotation: Int,
    val cornersClockwiseFromTopLeft: List<Float>,
    private val exact: Path?,
) : Shape {
    val radius: Float get() = cornersClockwiseFromTopLeft.max()

    fun shrunk(by: Float) = ScreenShape(0, 0, rotation, cornersClockwiseFromTopLeft.map { it * by }, null)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (exact != null && fillsWindow(size)) return Outline.Generic(exact)
        if (cornersClockwiseFromTopLeft.all { it <= 0f }) return Outline.Rectangle(size.toRect())
        val (tl, tr, br, bl) = cornersClockwiseFromTopLeft
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(tl), CornerRadius(tr), CornerRadius(br), CornerRadius(bl)))
    }

    fun fillsWindow(size: Size) = width > 0 && abs(size.width - width) < 1f && abs(size.height - height) < 1f

    override fun equals(other: Any?) =
        other is ScreenShape && width == other.width && height == other.height && rotation == other.rotation &&
            cornersClockwiseFromTopLeft == other.cornersClockwiseFromTopLeft && (exact == null) == (other.exact == null)

    override fun hashCode() = Objects.hash(width, height, rotation, cornersClockwiseFromTopLeft, exact == null)

    companion object {
        val None = ScreenShape(0, 0, Surface.ROTATION_0, listOf(0f, 0f, 0f, 0f), null)

        fun of(view: View): ScreenShape {
            val insets = view.rootWindowInsets ?: return None
            val root = view.rootView
            val rotation = view.display?.rotation ?: Surface.ROTATION_0
            val corners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) corners(insets) else frameworkDimenCorners(rotation)
            val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) exactPath(insets)?.takeIf { spansWindow(it.getBounds(), root.width, root.height) } else null
            return ScreenShape(root.width, root.height, rotation, corners, exact)
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun corners(insets: WindowInsets) =
            listOf(RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT, RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT)
                .map { insets.getRoundedCorner(it)?.radius?.toFloat() ?: 0f }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        private fun exactPath(insets: WindowInsets): Path? {
            val shape = insets.displayShape ?: return null
            return unlessSpecEmpty(specLength(shape)) { shape.path }?.takeUnless { it.isEmpty }?.asComposePath()
        }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        private fun specLength(shape: DisplayShape): Int {
            val parcel = Parcel.obtain()
            try {
                shape.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                return parcel.readInt()
            } finally {
                parcel.recycle()
            }
        }

        private fun frameworkDimenCorners(rotation: Int): List<Float> {
            val all = systemDimen("rounded_corner_radius")
            val top = systemDimen("rounded_corner_radius_top").takeIf { it > 0f } ?: all
            val bottom = systemDimen("rounded_corner_radius_bottom").takeIf { it > 0f } ?: all
            return turnedCorners(top, bottom, rotation)
        }

        private fun systemDimen(name: String): Float {
            val res = Resources.getSystem()
            @Suppress("DiscouragedApi")
            val id = res.getIdentifier(name, "dimen", "android")
            return if (id == 0) 0f else runCatching { res.getDimension(id) }.getOrDefault(0f)
        }
    }
}

internal fun spansWindow(
    bounds: Rect,
    width: Int,
    height: Int,
) = abs(bounds.left) <= 2f && abs(bounds.top) <= 2f && abs(bounds.right - width) <= 2f && abs(bounds.bottom - height) <= 2f

internal fun turnedCorners(
    uprightTop: Float,
    uprightBottom: Float,
    rotation: Int,
): List<Float> =
    when (rotation) {
        Surface.ROTATION_90 -> listOf(uprightTop, uprightBottom, uprightBottom, uprightTop)
        Surface.ROTATION_180 -> listOf(uprightBottom, uprightBottom, uprightTop, uprightTop)
        Surface.ROTATION_270 -> listOf(uprightBottom, uprightTop, uprightTop, uprightBottom)
        else -> listOf(uprightTop, uprightTop, uprightBottom, uprightBottom)
    }

val LocalScreenShape = compositionLocalOf { ScreenShape.None }

val CornerMaskOverlap = 1.5.dp

fun Modifier.screenBorder(
    width: Dp,
    color: Color,
    shape: ScreenShape,
): Modifier =
    drawWithCache {
        val ring = LastScreenRing.get(size, width.toPx(), CornerMaskOverlap.toPx(), shape, this)
        onDrawWithContent {
            drawContent()
            ring?.let { drawPath(it, color) }
        }
    }

private object LastScreenRing {
    private data class Request(
        val size: Size,
        val width: Float,
        val cornerOverlap: Float,
        val shape: ScreenShape,
    )

    private var request: Request? = null
    private var ring: Path? = null

    @MainThread
    fun get(
        size: Size,
        width: Float,
        cornerOverlap: Float,
        shape: ScreenShape,
        density: Density,
    ): Path? {
        val wanted = Request(size, width, cornerOverlap, shape)
        if (wanted != request) {
            ring = screenRing(size, width, cornerOverlap, shape, density)
            request = wanted
        }
        return ring
    }
}

internal fun <P : Any> unlessSpecEmpty(
    specLength: Int,
    path: () -> P,
): P? =
    if (specLength > 0) {
        try {
            path()
        } catch (_: IllegalArgumentException) {
            null
        }
    } else {
        null
    }

internal fun screenRing(
    size: Size,
    width: Float,
    cornerOverlap: Float,
    shape: ScreenShape,
    density: Density,
): Path? {
    if (width <= 0f || size.isEmpty()) return null
    val outer = Path().apply { addOutline(shape.createOutline(size, LayoutDirection.Ltr, density)) }
    if (2f * width >= size.minDimension) return outer
    val inner =
        if (shape.fillsWindow(size)) {
            tracedInnerEdge(outer, size, width, cornerOverlap)
        } else {
            Path().apply { addRoundRect(concentricInnerEdge(size, width, shape.cornersClockwiseFromTopLeft)) }
        }
    val ring = Path()
    return if (ring.op(outer, inner, PathOperation.Difference)) ring else evenOddRing(outer, inner)
}

private fun evenOddRing(
    outer: Path,
    inner: Path,
): Path =
    Path().apply {
        fillType = PathFillType.EvenOdd
        addPath(outer)
        addPath(inner)
    }

internal fun concentricInnerEdge(
    size: Size,
    width: Float,
    corners: List<Float>,
): RoundRect {
    val (tl, tr, br, bl) = corners.map { CornerRadius((it - width).coerceAtLeast(0f)) }
    return RoundRect(width, width, size.width - width, size.height - width, tl, tr, br, bl)
}

private fun tracedInnerEdge(
    outer: Path,
    size: Size,
    width: Float,
    cornerOverlap: Float,
): Path {
    val measure = PathMeasure().apply { setPath(outer, true) }
    val count = (measure.length / OUTLINE_STEP_PX).toInt().coerceAtLeast(4)
    val outline =
        List(count) { i ->
            val at = measure.length * i / count
            OutlinePoint(measure.getPosition(at), measure.getTangent(at))
        }
    val inner = insetOutline(withoutStraightRuns(outline), size.center, width, cornerOverlap)
    return Path().apply {
        inner.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        close()
    }
}

internal class OutlinePoint(
    val position: Offset,
    val tangent: Offset,
)

internal fun withoutStraightRuns(outline: List<OutlinePoint>): List<OutlinePoint> {
    var turnedFrom = outline.last().tangent
    return outline.filterIndexed { i, point ->
        val bends = turns(turnedFrom, point.tangent) || turns(point.tangent, outline[(i + 1) % outline.size].tangent)
        if (bends) turnedFrom = point.tangent
        bends
    }
}

private fun turns(
    from: Offset,
    to: Offset,
) = (to - from).getDistanceSquared() > STRAIGHT_TANGENT_DRIFT * STRAIGHT_TANGENT_DRIFT

internal fun insetOutline(
    outline: List<OutlinePoint>,
    center: Offset,
    width: Float,
    cornerOverlap: Float,
): List<Offset> =
    outline.map { (p, t) ->
        val length = hypot(t.x, t.y).takeIf { it > 0f } ?: 1f
        var normal = Offset(-t.y / length, t.x / length)
        if ((center - p).let { it.x * normal.x + it.y * normal.y } < 0f) normal = -normal
        val diagonal = 2f * normal.x * normal.y
        p + normal * (width + cornerOverlap * diagonal * diagonal)
    }

private operator fun OutlinePoint.component1() = position

private operator fun OutlinePoint.component2() = tangent

private const val OUTLINE_STEP_PX = 1f

private const val STRAIGHT_TANGENT_DRIFT = 5e-4f

@Composable
fun ScreenShaped(content: @Composable () -> Unit) {
    val view = LocalView.current
    var shape by remember { mutableStateOf(ScreenShape.None) }
    DisposableEffect(view) {
        val listener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> shape = ScreenShape.of(v) }
        view.addOnLayoutChangeListener(listener)
        if (view.isAttachedToWindow) shape = ScreenShape.of(view)
        onDispose { view.removeOnLayoutChangeListener(listener) }
    }
    CompositionLocalProvider(LocalScreenShape provides shape, content = content)
}
