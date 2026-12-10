package dev.omalauncher.ui

import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import dev.omalauncher.widgets.render.frost
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import dev.omalauncher.system.AppLanguage
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.ThemePalette

fun Modifier.frame(
    width: Dp,
    color: Color,
    fill: Color = Color.Transparent,
    radius: Dp = 16.dp,
    scaled: Boolean = true,
): Modifier {
    val shape = if (scaled) LauncherStyle.shape(radius) else RoundedCornerShape(radius)
    // 0.dp is Compose's hairline, which border() still draws.
    return clip(shape).background(fill, shape).then(if (width > 0.dp) Modifier.border(width, color, shape) else Modifier)
}

/** Omarchy's gaps, like Hyprland's gaps_in and gaps_out, from style.toml. */
val HomeGap: Dp get() = LauncherStyle.style[Style.GAPS_IN].toFloat().dp

val EdgeGap: Dp get() = LauncherStyle.style[Style.GAPS_OUT].toFloat().dp

val PromptBarGap: Dp get() = Style.promptBarGap(LauncherStyle.style).toFloat().dp

val PromptBarRadius: Dp get() = Style.promptBarRadius(LauncherStyle.style).toFloat().dp

val PanelGap: Dp get() = LauncherStyle.style[Style.SCREEN_GAPS_OUT].toFloat().dp

val ReadingWidth = 640.dp

val LocalTileOpacity = compositionLocalOf<Double?> { null }

@Composable
fun Modifier.tile(
    focused: Boolean = false,
    radius: Dp? = null,
): Modifier {
    val frostDp = if (LauncherStyle.style[Style.TILE_FROST]) Style.TILE_FROST_DP else 0.0
    val width = if (focused) LauncherStyle.focusWidth else LauncherStyle.borderWidth
    val color = if (focused) LauncherStyle.focusBorder else LauncherStyle.tileBorder
    val fill = LocalTileOpacity.current?.let { Palette.background.copy(alpha = it.toFloat()) } ?: Palette.glass
    return if (radius == null) {
        frost(frostDp) { 16f * LauncherStyle.cornerScale }.frame(width, color, fill)
    } else {
        frost(frostDp) { radius.value }.frame(width, color, fill, radius, scaled = false)
    }
}

/**
 * Where the launcher runs right to left, Compose would write all text right to left, and a file called .config would
 * show as "config.".
 */
val Mono: TextStyle
    get() {
        val palette = Palette.current
        val font = LauncherStyle.font
        val rtl = AppLanguage.rightToLeft
        monoCache?.let { if (it.palette === palette && it.font === font && it.rtl == rtl) return it.style }
        val style = if (rtl) palette.mono().copy(fontFamily = font, textDirection = TextDirection.Content, textAlign = TextAlign.Right) else palette.mono().copy(fontFamily = font)
        return style.also { monoCache = MonoCache(palette, font, rtl, it) }
    }

val MonoLtr: TextStyle get() = if (AppLanguage.rightToLeft) Mono.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left) else Mono

val TextAlignEnd: TextAlign get() = if (AppLanguage.rightToLeft) TextAlign.Left else TextAlign.End

private fun ThemePalette.mono() = TextStyle(fontFamily = FontFamily.Monospace, fontSize = TextSize.Body, color = foreground)

private var monoCache: MonoCache? = null

private class MonoCache(
    val palette: ThemePalette,
    val font: FontFamily,
    val rtl: Boolean,
    val style: TextStyle,
)

object TextSize {
    val Small = 12.sp

    val Body = 14.sp

    val Item = 15.sp

    val Large = 16.sp

    val Title = 18.sp
}

/**
 * The few Nerd Font glyphs omarchy uses that Android lacks: weather (U+E300–E3E3, see
 * weatherIcon()) plus the launcher's own [Glyph]s. A subset of Symbols Nerd Font 3.5.1, made
 * with pyftsubset; Weather Icons by Erik Flowers, SIL OFL 1.1; Material Design Icons, Apache 2.0.
 */
private val SmoothSymbols = FontFamily(Font(R.font.nerd_symbols))

private val PixelSymbols = FontFamily(Font(R.font.nerd_symbols_pixel))

val NerdSymbols get() = if (LauncherStyle.pixelIcons) PixelSymbols else SmoothSymbols

object Glyph {
    /** nf-md-check 󰄬 */
    const val Check = "\uDB80\uDD2C"

    /** nf-md-close 󰅖 */
    const val Close = "\uDB80\uDD56"

    /** nf-md-chevron_down 󰅀 */
    const val ChevronDown = "\uDB80\uDD40"

    /** nf-md-chevron_right 󰅂 */
    const val ChevronRight = "\uDB80\uDD42"

    /** nf-md-chevron_up 󰅃 */
    const val ChevronUp = "\uDB80\uDD43"

    val PIXEL = mapOf(Check to "check", Close to "close", ChevronDown to "down", ChevronRight to "right", ChevronUp to "up")
}

fun applySystemBars(
    activity: androidx.activity.ComponentActivity,
    light: Boolean,
) {
    val transparent = android.graphics.Color.TRANSPARENT
    val style =
        if (light) {
            androidx.activity.SystemBarStyle.light(transparent, transparent)
        } else {
            androidx.activity.SystemBarStyle.dark(transparent)
        }
    activity.enableEdgeToEdge(style, style)
}

/** A fold puts the bars back as the window had them at the start: white icons on a theme that had turned light since. */
@Composable
fun SystemBarsEffect(activity: androidx.activity.ComponentActivity) {
    val configuration = LocalConfiguration.current
    LaunchedEffect(Palette.isLight, configuration) { applySystemBars(activity, Palette.isLight) }
}

/** A swipe down from the top edge still brings a hidden status bar back for a moment, and the shade. */
fun showStatusBar(
    activity: android.app.Activity,
    shown: Boolean,
) {
    val bars = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    val status = androidx.core.view.WindowInsetsCompat.Type.statusBars()
    if (shown) {
        bars.show(status)
    } else {
        bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(status)
    }
}
