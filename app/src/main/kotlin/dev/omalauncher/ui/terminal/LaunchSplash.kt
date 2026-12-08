package dev.omalauncher.ui.terminal

import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal class AsciiTorus(
    val cols: Int,
    val rows: Int,
    private val aspect: Float,
) {
    val chars = CharArray(cols * rows) { ' ' }
    val light = FloatArray(cols * rows)
    private val depth = FloatArray(cols * rows)

    fun frame(
        t: Float,
        scale: Float = 1f,
    ) {
        chars.fill(' ')
        depth.fill(0f)
        val a = t * 1.1f
        val b = t * 0.55f
        val cosA = cos(a)
        val sinA = sin(a)
        val cosB = cos(b)
        val sinB = sin(b)
        val k1 = cols * K2 * 3f / (8f * (R1 + R2)) * scale
        var theta = 0f
        while (theta < TAU) {
            val cosT = cos(theta)
            val sinT = sin(theta)
            var phi = 0f
            while (phi < TAU) {
                val cosP = cos(phi)
                val sinP = sin(phi)
                val circleX = R2 + R1 * cosT
                val circleY = R1 * sinT
                val x = circleX * (cosB * cosP + sinA * sinB * sinP) - circleY * cosA * sinB
                val y = circleX * (sinB * cosP - sinA * cosB * sinP) + circleY * cosA * cosB
                val z = K2 + cosA * circleX * sinP + circleY * sinA
                val ooz = 1f / z
                val xp = (cols / 2f + k1 * ooz * x).toInt()
                val yp = (rows / 2f - k1 * ooz * y * aspect).toInt()
                if (xp in 0 until cols && yp in 0 until rows) {
                    val i = yp * cols + xp
                    if (ooz > depth[i]) {
                        depth[i] = ooz
                        val l = cosP * cosT * sinB - cosA * cosT * sinP - sinA * sinT + cosB * (cosA * sinT - cosT * sinA * sinP)
                        val level = ((l + SQRT2) / (2f * SQRT2)).coerceIn(0f, 1f)
                        light[i] = level
                        chars[i] = RAMP[(level * (RAMP.length - 1)).roundToInt()]
                    }
                }
                phi += PHI_STEP
            }
            theta += THETA_STEP
        }
    }

    companion object {
        const val RAMP = ".,-~:;=!*#\$@"
        private const val R1 = 1f
        private const val R2 = 2f
        private const val K2 = 5f
        private const val TAU = 6.2831855f
        private const val SQRT2 = 1.4142135f
        private const val THETA_STEP = 0.07f
        private const val PHI_STEP = 0.02f
    }
}

class ScreenText(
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
fun LaunchSplash(
    name: String,
    landing: ScreenText?,
    modifier: Modifier = Modifier,
) {
    val morph = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(landing) {
        if (landing == null) return@LaunchedEffect
        if (landing.size > 0) {
            morph.animateTo(1f, tween(MORPH_MS, easing = LinearEasing))
            alpha.snapTo(0f)
        } else {
            alpha.animateTo(0f, tween(FADE_OUT_MS))
        }
    }
    if (alpha.value == 0f) return
    SplashContent(name, landing, morph, modifier.graphicsLayer { this.alpha = alpha.value })
}

@Composable
private fun SplashContent(
    name: String,
    landing: ScreenText?,
    morph: Animatable<Float, *>,
    modifier: Modifier,
) {
    val time = clock()
    val ramp =
        listOf(
            lerp(Palette.muted, Palette.accent, 0.5f),
            Palette.accent,
            Palette.named("color5") ?: lerp(Palette.accent, Palette.foreground, 0.5f),
            Palette.foreground,
        ).map { it.toArgb() }
    val scramble = Palette.border.toArgb()
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val cellWidth = with(density) { min(maxWidth.toPx() * 0.9f / COLS, maxHeight.toPx() * 0.25f / ROWS) }
        val paint =
            remember(cellWidth) {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.MONOSPACE
                    textSize = cellWidth / 0.6f
                    textSize *= cellWidth / measureText("M")
                }
            }
        val cellHeight = paint.textSize * 1.2f
        val torus = remember(cellWidth) { AsciiTorus(COLS, ROWS, cellWidth / cellHeight) }
        val artHeight = cellHeight * ROWS
        val lift = with(density) { STATUS_ROOM.toPx() } / 2
        val sky = remember(torus, landing) { landing?.let { Sky(torus, it) } }
        Canvas(Modifier.fillMaxSize()) {
            val left = (size.width - cellWidth * COLS) / 2
            val top = (size.height - artHeight) / 2 - lift
            val canvas = drawContext.canvas.nativeCanvas
            val t = time.value
            if (sky != null) {
                sky.draw(canvas, paint, morph.value, left, top, cellWidth, cellHeight, ramp, scramble)
                return@Canvas
            }
            val intro = (t / INTRO_S).coerceIn(0f, 1f)
            torus.frame(t, 0.55f + 0.45f * (1f - (1f - intro).pow(3)))
            val baseline = cellHeight * 0.8f
            val tick = (t * 30).toInt()
            for (i in torus.chars.indices) {
                var c = torus.chars[i]
                if (c == ' ') continue
                val x = i % COLS
                val y = i / COLS
                if (intro < 1f && noise(x, y, tick) > intro) {
                    c = GLYPHS[(noise(y, x, tick) * GLYPHS.length).toInt()]
                    paint.color = scramble
                } else {
                    paint.color = gradient(ramp, torus.light[i])
                }
                canvas.drawText(c.toString(), left + x * cellWidth, top + y * cellHeight + baseline, paint)
            }
        }
        val statusAlpha = 1f - (morph.value * 4f).coerceAtMost(1f)
        Status(
            name,
            time,
            Modifier
                .offset { IntOffset(0, (artHeight / 2 + lift).roundToInt()) }
                .graphicsLayer { alpha = statusAlpha },
        )
    }
}

private class Sky(
    torus: AsciiTorus,
    private val landing: ScreenText,
) {
    private val cells: IntArray = torus.chars.indices.filter { torus.chars[it] != ' ' }.toIntArray()
    private val chars = CharArray(cells.size) { torus.chars[cells[it]] }
    private val light = FloatArray(cells.size) { torus.light[cells[it]] }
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
            val sx = left + (cell % COLS) * cellWidth
            val sy = top + (cell / COLS) * cellHeight + cellHeight * 0.8f
            val tx = landing.left[d]
            val ty = landing.baseline[d]
            val arc = sin(e * PI_F) * (seed - 0.5f) * cellHeight * 6f
            val x = sx + (tx - sx) * e + arc
            val y = sy + (ty - sy) * e
            val land = p >= 0.62f
            val text =
                when {
                    p < 0.3f -> chars[s].toString()
                    !land -> GLYPHS[(noise(s, d, tick) * GLYPHS.length).toInt()].toString()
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

private fun noise(
    x: Int,
    y: Int,
    tick: Int,
): Float {
    var h = x * 374761393 + y * 668265263 + tick * 1442695041
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xffff) / 65536f
}

@Composable
private fun clock(): State<Float> =
    produceState(0f) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { value = (it - start) / 1e9f }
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
private const val MORPH_MS = 900
private const val STAGGER = 0.35f
private const val MAX_LANDING = 4000
private const val PI_F = 3.1415927f
private val STATUS_ROOM = 48.dp
private const val INTRO_S = 0.8f
private const val TYPE_FROM_S = 0.4f
private const val COLS = 44
private const val ROWS = 22
private const val GLYPHS = "01<>/\\|{}[]#%&*+=?"
private const val SPINNER = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏"
