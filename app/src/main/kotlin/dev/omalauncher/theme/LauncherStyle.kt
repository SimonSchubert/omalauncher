package dev.omalauncher.theme

import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.R

fun hexColor(hex: String?): Color? {
    val h = hex?.trim()?.removePrefix("#") ?: return null
    val v = h.toLongOrNull(16) ?: return null
    return when (h.length) {
        6 -> Color(0xFF000000 or v)
        8 -> Color(v)
        else -> null
    }
}

internal fun contrast(
    a: Color,
    b: Color,
): Float {
    val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (light + 0.05f) / (dark + 0.05f)
}

private const val READABLE_CONTRAST = 4.5f

private const val MOST_TOWARD_TEXT = 0.6f

internal fun readable(
    color: Color,
    on: Color,
    text: Color,
): Color {
    var toward = 0f
    while (toward < MOST_TOWARD_TEXT && contrast(lerp(color, text, toward), on) < READABLE_CONTRAST) toward += 0.05f
    return lerp(color, text, toward.coerceAtMost(MOST_TOWARD_TEXT))
}

@Immutable
class ThemePalette(
    colors: Map<String, String>,
) {
    val named: Map<String, Color> = colors.mapNotNull { (k, v) -> hexColor(v)?.let { k to it } }.toMap()

    private fun color(
        key: String,
        fallback: Long,
    ) = named[key] ?: Color(fallback)

    val isLight = colors["mode"] == "light"
    val background = color("background", 0xFF1A1B26)
    val surface = color("lighter_background", 0xFF24283B)
    val overlay = background.copy(alpha = 0.9f)
    val foreground = color("foreground", 0xFFC0CAF5)
    val themeMuted =
        color("dark_foreground", 0xFF565F89).let { m ->
            // Omarchy's White theme: its dark_foreground is its lighter_background too.
            if (contrast(m, surface) < 1.2f) lerp(foreground, background, 0.5f) else m
        }
    val muted = readable(themeMuted, surface, foreground)
    val subtle = readable(lerp(background, foreground, 0.6f), surface, foreground)
    val themeAccent = color("accent", 0xFF7AA2F7)
    val accent = readable(themeAccent, surface, foreground)
    val border = color("muted", 0xFF414868)
    val red = readable(color("red", 0xFFF7768E), surface, foreground)
    val green = readable(color("green", 0xFF9ECE6A), surface, foreground)
}

/** The defaults above match Tokyo Night. */
object Palette {
    var current by mutableStateOf(ThemePalette(emptyMap()))
        private set

    fun apply(theme: Map<String, String>) {
        current = ThemePalette(theme)
    }

    fun restore(palette: ThemePalette) {
        current = palette
    }

    fun named(name: String): Color? = current.named[name]

    val isLight get() = current.isLight
    val background get() = current.background
    val surface get() = current.surface
    val overlay get() = current.overlay
    val foreground get() = current.foreground
    val muted get() = current.muted
    val themeMuted get() = current.themeMuted
    val subtle get() = current.subtle
    val themeAccent get() = current.themeAccent
    val accent get() = current.accent
    val border get() = current.border
    val red get() = current.red
    val green get() = current.green

    val glass get() = background.copy(alpha = LauncherStyle.style[Style.TILE_OPACITY].toFloat())
}

object LauncherStyle {
    var style by mutableStateOf(Style())

    var font by mutableStateOf<FontFamily>(FontFamily.Monospace)

    val monochromeIcons get() = style[Style.MONOCHROME_ICONS]

    val pixelIcons get() = style[Style.ICON_STYLE] == Style.PIXEL_ICONS

    val bareAppIcons get() = !style[Style.APP_TILES]

    val squareNotifications get() = style[Style.NOTIFICATION_SHAPE] == "square"

    val notificationColor: Color get() = color(style[Style.NOTIFICATION_COLOR], Palette.accent)

    val notificationSize get() = style[Style.NOTIFICATION_SIZE].toFloat()

    val recentApps get() = style[Style.RECENT_APPS]

    val appAnimation get() = style[Style.APP_ANIMATION]

    val emptyPageLeft get() = style[Style.EMPTY_PAGE_LEFT]

    val emptyPageRight get() = style[Style.EMPTY_PAGE_RIGHT]

    val parallax get() = style[Style.PARALLAX]

    val pageTurn get() = style[Style.PAGE_TURN]

    val homePage get() = style[Style.HOME_PAGE]

    val forceSinglePage get() = style[Style.FORCE_SINGLE_PAGE]

    /** A foldable's cover screen's window is wider than tall while the phone stands upright. */
    val coverScreen get() = style[Style.COVER_SCREEN]

    val unfoldedLayout get() = style[Style.UNFOLDED_LAYOUT]

    val tileBorder: Color get() = color(style[Style.TILE_BORDER], Palette.border)

    val focusBorder: Color get() = color(style[Style.TILE_BORDER_FOCUSED], Palette.accent)

    val borderWidth: Dp get() = style[Style.TILE_BORDER_WIDTH].toFloat().dp

    val panelBorderWidth: Dp get() = style[Style.SCREEN_BORDER_WIDTH].toFloat().dp

    val panelsWrapScreen: Boolean get() = style[Style.SCREEN_WRAP]

    val focusWidth: Dp get() = maxOf(borderWidth, 2.dp)

    val cornerScale get() = style[Style.CORNER_SCALE].toFloat()

    fun shape(radius: Dp = 16.dp): Shape = cornerScale.let { if (it == 0f) RectangleShape else RoundedCornerShape(radius * it) }

    fun barFill(bar: Style.Bar): Color? {
        if (!style[bar.framed]) return null
        return color(style[bar.background], Palette.background).copy(alpha = style[bar.opacity].toFloat())
    }

    fun barLineWidth(bar: Style.Bar): Dp = style[bar.borderWidth].toFloat().dp

    fun barLine(bar: Style.Bar): Color? =
        when (val spec = style[bar.border]) {
            ColorSpec.NONE -> null
            ColorSpec.THEME -> tileBorder
            else -> color(spec, Palette.border)
        }

    private fun color(
        spec: String,
        theme: Color,
    ): Color =
        when {
            spec == ColorSpec.THEME -> theme
            spec.startsWith("#") -> hexColor(spec) ?: theme
            else -> Palette.named(spec) ?: theme
        }
}

enum class Corners(
    /** What launchers before style.toml saved. */
    val id: String,
    @StringRes val label: Int,
    val scale: Float,
) {
    Edge("edge", R.string.style_corners_edge, 0f),
    Soft("soft", R.string.style_corners_soft, 0.5f),
    Round("round", R.string.style_corners_round, 1f),
    ;

    companion object {
        /** Also takes the enum names ("Round") launchers before versioning saved. */
        fun of(id: String?) = entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: Edge
    }
}
