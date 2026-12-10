package dev.omalauncher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.PromptBarRadius
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.tile
import dev.omalauncher.widgets.lang.Builtins
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Value
import dev.omalauncher.widgets.lang.num
import dev.omalauncher.widgets.render.fontFamily
import dev.omalauncher.widgets.render.textUnit
import dev.omalauncher.widgets.runtime.WidgetInstance

internal class PromptBarLook(
    val text: Color,
    val muted: Color,
    val accent: Color,
    private val font: FontFamily?,
    private val fontSize: TextUnit?,
    private val frame: Frame?,
) {
    class Frame(
        val background: Color,
        val border: Color?,
        val borderWidth: Dp,
        val bevel: Pair<Color, Color>?,
        val radius: Dp?,
    )

    fun style(
        color: Color,
        size: TextUnit = TextSize.Body,
    ): TextStyle = Mono.copy(color = color, fontSize = fontSize ?: size).let { if (font == null) it else it.copy(fontFamily = font) }

    @Composable
    fun frame(focused: Boolean, radius: Dp = PromptBarRadius): Modifier {
        val f = frame ?: return Modifier.tile(focused, radius)
        val shape = f.radius?.let { RoundedCornerShape(it) } ?: LauncherStyle.shape()
        val outline = f.border?.takeIf { f.borderWidth > 0.dp }
        return Modifier
            .clip(shape)
            .background(f.background)
            .then(if (outline != null) Modifier.border(f.borderWidth, outline, shape) else Modifier)
            .then(if (f.bevel != null) Modifier.bevel(f.bevel, if (outline != null) f.borderWidth else 0.dp) else Modifier)
    }

    private fun Modifier.bevel(
        colors: Pair<Color, Color>,
        inset: Dp,
    ) = drawWithContent {
        val (light, shade) = colors
        val at = inset.toPx()
        val line = BEVEL.toPx()
        val w = size.width - 2 * at
        val h = size.height - 2 * at
        drawRect(shade, Offset(at, at + h - line), Size(w, line))
        drawRect(shade, Offset(at + w - line, at), Size(line, h))
        drawRect(light, Offset(at, at), Size(w, line))
        drawRect(light, Offset(at, at), Size(line, h))
        drawContent()
    }

    companion object {
        private val BEVEL = 1.5.dp

        fun theme() = PromptBarLook(Palette.foreground, Palette.muted, Palette.accent, null, null, null)

        fun of(panel: WidgetInstance?): PromptBarLook {
            val look = panel?.barLook()?.fields ?: return theme()

            fun color(v: Value?) = v?.let { Builtins.argb(it, panel) }?.let(::Color)

            fun dp(key: String) = look[key]?.num()?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)?.toFloat()?.dp
            val edges = (look["bevel"] as? Lst)?.items.orEmpty()
            val light = color(edges.getOrNull(0))
            val shade = color(edges.getOrNull(1))
            return PromptBarLook(
                text = color(look["color"]) ?: Palette.foreground,
                muted = color(look["muted"]) ?: Palette.muted,
                accent = color(look["accent"]) ?: Palette.accent,
                font = look["font"]?.let { fontFamily(it, panel) },
                fontSize = look["fontSize"]?.let { textUnit(it) }?.takeIf { it.value in 8f..40f },
                frame =
                    Frame(
                        background = color(look["background"]) ?: Palette.background,
                        border = color(look["border"]),
                        borderWidth = dp("borderWidth") ?: 1.dp,
                        bevel = if (light != null && shade != null) light to shade else null,
                        radius = dp("radius"),
                    ),
            )
        }
    }
}
