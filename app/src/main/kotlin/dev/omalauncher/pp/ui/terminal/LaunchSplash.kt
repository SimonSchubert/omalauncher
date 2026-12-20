package dev.omalauncher.pp.ui.terminal

import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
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
import androidx.core.graphics.createBitmap
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import android.graphics.Canvas as NativeCanvas

@Composable
internal fun LaunchSplash(
    name: String,
    ready: Boolean,
    typed: Boolean,
    art: AsciiArt.Kind,
    modifier: Modifier = Modifier,
) {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(typed) {
        if (!typed) delay(GIVE_UP_MS)
        alpha.animateTo(0f, tween(FADE_OUT_MS))
    }
    val faded by remember { derivedStateOf { alpha.value == 0f } }
    if (ready || faded) return
    SplashLoop(name, art, modifier.graphicsLayer { this.alpha = alpha.value })
}

@Composable
internal fun SplashLoop(
    name: String,
    kind: AsciiArt.Kind,
    modifier: Modifier = Modifier,
) {
    val time = clock()
    val ramp = ramp()
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val cellWidth = with(density) { min(maxWidth.toPx() * 0.9f / COLS, maxHeight.toPx() * 0.25f / ROWS) }
        if (cellWidth < 1f) return@BoxWithConstraints
        val paint = remember(cellWidth) { cellPaint(cellWidth) }
        val cellHeight = paint.textSize * 1.2f
        val glyphs = remember(paint) { ArtGlyphs(paint, cellWidth, cellHeight) }
        val art = rememberArt(kind, cellWidth, cellHeight, with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() })
        val boxHeight = cellHeight * ROWS
        val lift = with(density) { STATUS_ROOM.toPx() } / 2
        val artLift = if (kind.fillsScreen) 0f else lift
        Canvas(Modifier.fillMaxSize()) {
            val left = (size.width - cellWidth * art.cols) / 2
            val top = (size.height - cellHeight * art.rows) / 2 - artLift
            art.frame(time.value)
            glyphs.draw(drawContext.canvas.nativeCanvas, art, left, top, ramp)
        }
        Status(
            name,
            time,
            Modifier.offset { IntOffset(0, (boxHeight / 2 + lift).roundToInt()) },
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
    BoxWithConstraints(modifier.onGloballyPositioned { onScreen = it.boundsInWindow().height > 0f }) {
        val density = LocalDensity.current
        val cellWidth = with(density) { if (kind.fillsScreen) THUMB_CELL.toPx() else min(maxWidth.toPx() / COLS, maxHeight.toPx() / (ROWS * 2f)) }
        if (cellWidth < 1f) return@BoxWithConstraints
        val paint = remember(cellWidth) { cellPaint(cellWidth) }
        val cellHeight = paint.textSize * 1.2f
        val glyphs = remember(paint) { ArtGlyphs(paint, cellWidth, cellHeight) }
        val art = rememberArt(kind, cellWidth, cellHeight, with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() })
        Canvas(Modifier.fillMaxSize()) {
            art.frame(tick / THUMB_FPS % THUMB_LOOP_S)
            val left = (size.width - cellWidth * art.cols) / 2
            val top = (size.height - cellHeight * art.rows) / 2
            glyphs.draw(drawContext.canvas.nativeCanvas, art, left, top, ramp)
        }
    }
}

private class ArtGlyphs(
    font: Paint,
    private val cellWidth: Float,
    private val cellHeight: Float,
) {
    private val pad = ceil(cellHeight / 4).toInt()
    private val slotW = ceil(cellWidth).toInt() + 2 * pad
    private val slotH = ceil(cellHeight).toInt() + 2 * pad
    private val bitmap = createBitmap(slotW * PER_ROW, slotH * ((LAST - FIRST) / PER_ROW + 1))
    val paint = Paint().apply { isFilterBitmap = false }

    private var verts = FloatArray(0)
    private var texs = FloatArray(0)
    private var colors = IntArray(0)

    init {
        val white = Paint(font).apply { color = android.graphics.Color.WHITE }
        val canvas = NativeCanvas(bitmap)
        val text = CharArray(1)
        for (c in FIRST..LAST) {
            text[0] = c
            canvas.drawText(text, 0, 1, slotX(c) + pad.toFloat(), slotY(c) + pad + cellHeight * BASELINE, white)
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    private fun slotX(c: Char) = (c - FIRST) % PER_ROW * slotW

    private fun slotY(c: Char) = (c - FIRST) / PER_ROW * slotH

    fun draw(
        canvas: NativeCanvas,
        art: AsciiArt,
        left: Float,
        top: Float,
        ramp: List<Int>,
    ) {
        val cells = art.chars.size
        if (colors.size < cells * 6) {
            verts = FloatArray(cells * 12)
            texs = FloatArray(cells * 12)
            colors = IntArray(cells * 6)
        }
        var quads = 0
        for (i in art.chars.indices) {
            val c = art.chars[i]
            if (c == ' ') continue
            val glyph = if (c in FIRST..LAST) c else '?'
            val l = left + i % art.cols * cellWidth - pad
            val t = top + i / art.cols * cellHeight - pad
            val r = l + slotW
            val b = t + slotH
            val tl = slotX(glyph).toFloat()
            val tt = slotY(glyph).toFloat()
            val tr = tl + slotW
            val tb = tt + slotH
            val v = quads * 12
            verts[v] = l; verts[v + 1] = t; verts[v + 2] = r; verts[v + 3] = t; verts[v + 4] = l; verts[v + 5] = b
            verts[v + 6] = r; verts[v + 7] = t; verts[v + 8] = r; verts[v + 9] = b; verts[v + 10] = l; verts[v + 11] = b
            texs[v] = tl; texs[v + 1] = tt; texs[v + 2] = tr; texs[v + 3] = tt; texs[v + 4] = tl; texs[v + 5] = tb
            texs[v + 6] = tr; texs[v + 7] = tt; texs[v + 8] = tr; texs[v + 9] = tb; texs[v + 10] = tl; texs[v + 11] = tb
            colors.fill(gradient(ramp, art.light[i]), quads * 6, quads * 6 + 6)
            quads++
        }
        if (quads == 0) return
        canvas.drawVertices(NativeCanvas.VertexMode.TRIANGLES, quads * 12, verts, 0, texs, 0, colors, 0, null, 0, 0, paint)
    }

    private companion object {
        const val FIRST = ' '
        const val LAST = '~'
        const val PER_ROW = 16
        const val BASELINE = 0.8f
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

internal fun gradient(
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
    val cursor by remember { derivedStateOf { (time.value * 2).toInt() % 2 == 0 } }
    val accent = Palette.accent
    val muted = Palette.muted
    val text =
        buildAnnotatedString {
            withStyle(SpanStyle(color = accent)) { append(spinner) }
            append("  ")
            append(name)
            withStyle(SpanStyle(color = if (cursor) accent else Color.Transparent)) { append('▌') }
        }
    BasicText(text, modifier, style = Mono.copy(color = muted))
}

private const val FADE_OUT_MS = 160
private const val GIVE_UP_MS = 30_000L
private val STATUS_ROOM = 48.dp
private val THUMB_CELL = 3.dp
private const val THUMB_LOOP_S = 8f
private const val THUMB_FPS = 24f
private const val COLS = 44
private const val ROWS = 22
private const val SPINNER = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏"
