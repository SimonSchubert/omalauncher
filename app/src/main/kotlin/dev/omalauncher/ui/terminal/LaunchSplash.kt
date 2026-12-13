package dev.omalauncher.ui.terminal

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import android.graphics.Canvas as NativeCanvas

internal class ScreenText(
    val textSize: Float,
    val textScaleX: Float,
    val typeface: Typeface?,
    val cellWidth: Float,
) {
    internal val left = ArrayList<Float>()
    internal val baseline = ArrayList<Float>()
    internal val text = ArrayList<String>()
    internal val color = ArrayList<Int>()

    val size get() = text.size

    fun add(
        left: Float,
        baseline: Float,
        text: String,
        color: Int,
    ) {
        if (size >= MAX_LANDING) return
        this.left += left
        this.baseline += baseline
        this.text += text
        this.color += color
    }
}

internal class Flight(
    val from: IntArray,
    val to: IntArray,
) {
    companion object {
        fun between(
            sources: Int,
            targets: Int,
        ): Flight {
            if (sources == 0 || targets == 0) return Flight(IntArray(0), IntArray(0))
            val from = ArrayList<Int>()
            val to = ArrayList<Int>()
            val reached = BooleanArray(targets)
            for (k in 0 until sources) {
                val t = spread(k, sources, targets)
                from += k
                to += t
                reached[t] = true
            }
            for (t in 0 until targets) {
                if (reached[t]) continue
                from += spread(t, targets, sources)
                to += t
            }
            return Flight(from.toIntArray(), to.toIntArray())
        }

        private fun spread(
            i: Int,
            count: Int,
            into: Int,
        ) = if (count == 1) 0 else ((i.toLong() * (into - 1) + (count - 1) / 2) / (count - 1)).toInt()
    }
}

@Composable
internal fun LaunchSplash(
    name: String,
    firstScreen: ScreenText?,
    typed: Boolean,
    art: AsciiArt.Kind,
    modifier: Modifier = Modifier,
) {
    val morph = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    var playedEnough by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MIN_PLAY_MS)
        playedEnough = true
    }
    val landing = firstScreen.takeIf { playedEnough }
    LaunchedEffect(landing, typed) {
        if (typed) {
            alpha.animateTo(0f, tween(FADE_OUT_MS))
        } else if (landing == null) {
            delay(GIVE_UP_MS)
            alpha.animateTo(0f, tween(FADE_OUT_MS))
        } else if (landing.size > 0) {
            morph.animateTo(1f, tween(MORPH_MS, easing = LinearEasing))
            alpha.snapTo(0f)
        } else {
            alpha.animateTo(0f, tween(FADE_OUT_MS))
        }
    }
    val gone by remember { derivedStateOf { alpha.value == 0f } }
    if (gone) return
    SplashContent(name, landing, morph, art, modifier.graphicsLayer { this.alpha = alpha.value })
}

@Composable
internal fun SplashLoop(
    name: String,
    kind: AsciiArt.Kind,
    modifier: Modifier = Modifier,
) {
    val still = remember { Animatable(0f) }
    SplashContent(name, null, still, kind, modifier)
}

@Composable
private fun SplashContent(
    name: String,
    landing: ScreenText?,
    morph: Animatable<Float, *>,
    kind: AsciiArt.Kind,
    modifier: Modifier,
) {
    val time = clock()
    val ramp = ramp()
    val scramble = Palette.border.toArgb()
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val cellWidth = with(density) { min(maxWidth.toPx() * 0.9f / COLS, maxHeight.toPx() * 0.25f / ROWS) }
        if (cellWidth < 1f) return@BoxWithConstraints
        val paint = remember(cellWidth) { cellPaint(cellWidth) }
        val cellHeight = paint.textSize * 1.2f
        val art = rememberArt(kind, cellWidth, cellHeight, with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() })
        val boxHeight = cellHeight * ROWS
        val lift = with(density) { STATUS_ROOM.toPx() } / 2
        val artLift = if (kind.fillsScreen) 0f else lift
        val sky = remember(art, landing) { landing?.let { Sky(art, it) } }
        Canvas(Modifier.fillMaxSize()) {
            val left = (size.width - cellWidth * art.cols) / 2
            val top = (size.height - cellHeight * art.rows) / 2 - artLift
            val canvas = drawContext.canvas.nativeCanvas
            val t = time.value
            if (sky != null) {
                sky.draw(canvas, paint, morph.value, left, top, cellWidth, cellHeight, ramp, scramble)
                return@Canvas
            }
            art.frame(t)
            drawArt(canvas, art, paint, left, top, cellWidth, cellHeight, ramp, scramble, intro = (t / INTRO_S).coerceIn(0f, 1f), tick = (t * 30).toInt())
        }
        Status(
            name,
            time,
            Modifier
                .offset { IntOffset(0, (boxHeight / 2 + lift).roundToInt()) }
                .graphicsLayer { alpha = 1f - (morph.value * 4f).coerceAtMost(1f) },
        )
    }
}

@Composable
internal fun SplashThumbnail(
    kind: AsciiArt.Kind,
    modifier: Modifier = Modifier,
) {
    var onScreen by remember { mutableStateOf(false) }
    val time = clock(running = onScreen)
    val tick by remember { derivedStateOf { (time.value * THUMB_FPS).toInt() } }
    val ramp = ramp()
    val scramble = Palette.border.toArgb()
    BoxWithConstraints(modifier.onGloballyPositioned { onScreen = it.boundsInWindow().height > 0f }) {
        val density = LocalDensity.current
        val cellWidth = with(density) { if (kind.fillsScreen) THUMB_CELL.toPx() else min(maxWidth.toPx() / COLS, maxHeight.toPx() / (ROWS * 2f)) }
        if (cellWidth < 1f) return@BoxWithConstraints
        val paint = remember(cellWidth) { cellPaint(cellWidth) }
        val cellHeight = paint.textSize * 1.2f
        val art = rememberArt(kind, cellWidth, cellHeight, with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() })
        Canvas(Modifier.fillMaxSize()) {
            art.frame(tick / THUMB_FPS % THUMB_LOOP_S)
            val left = (size.width - cellWidth * art.cols) / 2
            val top = (size.height - cellHeight * art.rows) / 2
            drawArt(drawContext.canvas.nativeCanvas, art, paint, left, top, cellWidth, cellHeight, ramp, scramble, intro = 1f, tick = 0)
        }
    }
}

private fun drawArt(
    canvas: NativeCanvas,
    art: AsciiArt,
    paint: Paint,
    left: Float,
    top: Float,
    cellWidth: Float,
    cellHeight: Float,
    ramp: List<Int>,
    scramble: Int,
    intro: Float,
    tick: Int,
) {
    val baseline = cellHeight * 0.8f
    for (i in art.chars.indices) {
        if (art.chars[i] == ' ') continue
        val x = i % art.cols
        val y = i / art.cols
        val px = left + x * cellWidth
        val py = top + y * cellHeight + baseline
        if (intro < 1f && noise(x, y, tick) > intro) {
            val g = (noise(y, x, tick) * GLYPHS.length).toInt()
            paint.color = scramble
            canvas.drawText(GLYPHS, g, g + 1, px, py, paint)
        } else {
            paint.color = gradient(ramp, art.light[i])
            canvas.drawText(art.chars, i, 1, px, py, paint)
        }
    }
}

@Composable
private fun rememberArt(
    kind: AsciiArt.Kind,
    cellWidth: Float,
    cellHeight: Float,
    width: Float,
    height: Float,
): AsciiArt {
    val cols = if (kind.fillsScreen) (width / cellWidth).toInt() else COLS
    val rows = if (kind.fillsScreen) (height / cellHeight).toInt() else ROWS
    return remember(kind, cellWidth, cols, rows) { kind.make(cols, rows, cellWidth / cellHeight) }
}

private fun cellPaint(cellWidth: Float) =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = cellWidth / 0.6f
        textSize *= cellWidth / measureText("M")
    }

@Composable
private fun ramp() =
    listOf(
        lerp(Palette.muted, Palette.accent, 0.5f),
        Palette.accent,
        Palette.named("color5") ?: lerp(Palette.accent, Palette.foreground, 0.5f),
        Palette.foreground,
    ).map { it.toArgb() }

private class Sky(
    art: AsciiArt,
    private val landing: ScreenText,
) {
    private val cols = art.cols
    private val cells: IntArray = art.chars.indices.filter { art.chars[it] != ' ' }.toIntArray()
    private val chars = Array(cells.size) { art.chars[cells[it]].toString() }
    private val light = FloatArray(cells.size) { art.light[cells[it]] }
    private val flight = Flight.between(cells.size, landing.size)
    private val target = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(
        canvas: NativeCanvas,
        paint: Paint,
        m: Float,
        left: Float,
        top: Float,
        cellWidth: Float,
        cellHeight: Float,
        ramp: List<Int>,
        scramble: Int,
    ) {
        val from = paint.textSize
        target.typeface = landing.typeface
        target.textScaleX = landing.textScaleX
        val tick = (m * 40).toInt()
        for (k in flight.from.indices) {
            val s = flight.from[k]
            val d = flight.to[k]
            val cell = cells[s]
            val seed = noise(cell, d, 0)
            val p = ((m - seed * STAGGER) / (1f - STAGGER)).coerceIn(0f, 1f)
            val e = if (p < 0.5f) 4f * p * p * p else 1f - (-2f * p + 2f).pow(3) / 2f
            val sx = left + (cell % cols) * cellWidth
            val sy = top + (cell / cols) * cellHeight + cellHeight * 0.8f
            val tx = landing.left[d]
            val ty = landing.baseline[d]
            val arc = sin(e * PI_F) * (seed - 0.5f) * cellHeight * 6f
            val x = sx + (tx - sx) * e + arc
            val y = sy + (ty - sy) * e
            val land = p >= 0.62f
            val text =
                when {
                    p < 0.3f -> chars[s]
                    !land -> GLYPH_TEXT[(noise(s, d, tick) * GLYPHS.length).toInt()]
                    else -> landing.text[d]
                }
            val color = ColorUtils.blendARGB(if (p < 0.3f) gradient(ramp, light[s]) else scramble, landing.color[d], ((p - 0.3f) / 0.7f).coerceIn(0f, 1f))
            val drawWith = if (land) target else paint
            drawWith.textSize = from + (landing.textSize - from) * e
            drawWith.color = color
            val w = drawWith.measureText(text)
            val span = if (land) landing.cellWidth else cellWidth
            canvas.drawText(text, x + ((span - w) / 2).coerceAtLeast(0f), y, drawWith)
        }
        paint.textSize = from
    }
}

private fun gradient(
    stops: List<Int>,
    at: Float,
): Int {
    val scaled = at * (stops.size - 1)
    val i = scaled.toInt().coerceAtMost(stops.size - 2)
    return ColorUtils.blendARGB(stops[i], stops[i + 1], scaled - i)
}

@Composable
private fun clock(running: Boolean = true): State<Float> =
    produceState(0f, running) {
        if (!running) return@produceState
        val from = value
        val start = withFrameNanos { it }
        while (true) withFrameNanos { value = from + (it - start) / 1e9f }
    }

@Composable
private fun Status(
    name: String,
    time: State<Float>,
    modifier: Modifier,
) {
    val spinner by remember { derivedStateOf { SPINNER[(time.value * 12).toInt() % SPINNER.length] } }
    val typed by remember(name) { derivedStateOf { min(name.length, max(0, ((time.value - TYPE_FROM_S) * 22).toInt())) } }
    val cursor by remember { derivedStateOf { (time.value * 2).toInt() % 2 == 0 } }
    val accent = Palette.accent
    val muted = Palette.muted
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(color = accent)) { append(spinner) }
            append("  ")
            append(name.take(typed))
            withStyle(SpanStyle(color = if (cursor) accent else Color.Transparent)) { append('▌') }
            withStyle(SpanStyle(color = Color.Transparent)) { append(name.drop(typed)) }
        }
    BasicText(text, modifier, style = Mono.copy(color = muted))
}

private const val FADE_OUT_MS = 160
private const val GIVE_UP_MS = 30_000L
private const val MIN_PLAY_MS = 600L
private const val MORPH_MS = 900
private const val STAGGER = 0.35f
private const val MAX_LANDING = 4000
private const val PI_F = 3.1415927f
private val STATUS_ROOM = 48.dp
private const val INTRO_S = 0.8f
private const val TYPE_FROM_S = 0.4f
private val THUMB_CELL = 3.dp
private const val THUMB_LOOP_S = 8f
private const val THUMB_FPS = 24f
private const val COLS = 44
private const val ROWS = 22
private const val GLYPHS = "01<>/\\|{}[]#%&*+=?"
private val GLYPH_TEXT = Array(GLYPHS.length) { GLYPHS[it].toString() }
private const val SPINNER = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏"
