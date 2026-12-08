package dev.omalauncher.ui.terminal

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import kotlinx.coroutines.delay

class SplashPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val only = intent.getStringExtra("art")
        val hold = intent.getFloatExtra("hold", 4f)
        setContent { Preview(only, hold) }
    }
}

private val names = AsciiArt.ALL.map { it.make(1, 1, 1f)::class.simpleName.orEmpty().removePrefix("Ascii").lowercase() }

@Composable
private fun Preview(
    only: String?,
    holdS: Float,
) {
    val arts = AsciiArt.ALL.indices.filter { only == null || names[it] == only.lowercase() }.ifEmpty { AsciiArt.ALL.indices.toList() }
    var round by remember { mutableIntStateOf(0) }
    val index = arts[round % arts.size]
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.background)
            .systemBarsPadding()
            .clickable(remember { MutableInteractionSource() }, null) { round++ },
    ) {
        key(round) { Round(index, holdS) { round++ } }
        BasicText(
            "${index + 1}/${AsciiArt.ALL.size}  ${names[index]}",
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            style = Mono.copy(color = Palette.muted),
        )
    }
}

@Composable
private fun Round(
    index: Int,
    holdS: Float,
    next: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val textPx = with(density) { 13.sp.toPx() }
        val pad = with(density) { 8.dp.toPx() }
        val screen = remember(textPx) { fakeScreen(textPx, pad) }
        var landing by remember { mutableStateOf<ScreenText?>(null) }
        LaunchedEffect(Unit) {
            delay((holdS * 1000).toLong())
            landing = screen
            delay(2500)
            next()
        }
        if (landing != null) {
            val paint =
                remember(screen) {
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        typeface = screen.typeface
                        textSize = screen.textSize
                    }
                }
            Canvas(Modifier.fillMaxSize()) {
                for (i in 0 until screen.size) {
                    paint.color = screen.color[i]
                    drawContext.canvas.nativeCanvas.drawText(screen.text[i], screen.left[i], screen.baseline[i], paint)
                }
            }
        }
        LaunchSplash("claude", landing, Modifier.background(Palette.background), art = AsciiArt.ALL[index])
    }
}

private fun fakeScreen(
    textPx: Float,
    pad: Float,
): ScreenText {
    val paint = Paint().apply {
        typeface = Typeface.MONOSPACE
        textSize = textPx
    }
    val cell = paint.measureText("M")
    val line = textPx * 1.2f
    val accent = Palette.accent.toArgb()
    val fg = Palette.foreground.toArgb()
    val muted = Palette.muted.toArgb()
    val lines =
        listOf(
            "╭──────────────────────────────────╮" to accent,
            "│ ✻ Welcome to Claude Code!        │" to accent,
            "│                                  │" to accent,
            "│   /help for help, /status for    │" to muted,
            "│   your current setup             │" to muted,
            "│                                  │" to accent,
            "│   cwd: /home/user                │" to muted,
            "╰──────────────────────────────────╯" to accent,
            "" to fg,
            " Tips for getting started:" to fg,
            "" to fg,
            " 1. Ask Claude to create a new app" to fg,
            " 2. Use Claude to edit files" to fg,
            " 3. Be specific" to fg,
            "" to fg,
            "╭────────────────────────────────────────────╮" to muted,
            "│ > Try \"write a test for <filepath>\"        │" to fg,
            "╰────────────────────────────────────────────╯" to muted,
            "  ? for shortcuts" to muted,
        )
    val text = ScreenText(textPx, 1f, Typeface.MONOSPACE, cell)
    lines.forEachIndexed { row, (s, color) ->
        s.forEachIndexed { col, c ->
            if (c != ' ') text.add(pad + col * cell, pad + row * line + textPx, c.toString(), color)
        }
    }
    return text
}
