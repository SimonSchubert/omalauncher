package dev.omalauncher.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import dev.omalauncher.apps.spokenLabel
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.tile
import dev.omalauncher.apps.initials

@Composable
fun ShortcutTile(
    shortcut: Shortcut,
    label: String,
    icon: ImageBitmap?,
    focused: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
    pairIcon: ImageBitmap? = null,
    paused: Boolean = false,
    clone: Boolean = false,
    dot: Boolean = false,
) {
    val mono = LauncherStyle.monochromeIcons
    val bare = LauncherStyle.bareAppIcons
    val name = spokenLabel(label, shortcut.profile, clone)
    val spoken = if (dot) stringResource(R.string.home_app_has_notifications, name) else name
    BoxWithConstraints(
        modifier
            .alpha(if (paused) PausedAlpha else 1f)
            .tileFrame(focused)
            .pointerInput(shortcut.key) { detectTapGestures(onTap = { onTap() }) }
            .padding(TilePad),
    ) {
        val showLabel = showsLabel()
        val iconSize = tileIconSize(showLabel)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            val bmp = icon
            Box(Modifier.notificationDot(dot)) {
                when {
                    pairIcon != null && bmp != null ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val half = iconSize * 0.48f
                            val filter = if (mono) ColorFilter.tint(Palette.accent) else null
                            Image(bmp, spoken, Modifier.size(half), colorFilter = filter)
                            Box(Modifier.width(1.dp).size(half * 0.85f).background(Palette.muted))
                            Image(pairIcon, null, Modifier.size(half), colorFilter = filter)
                        }
                    bare && (mono || bmp == null) ->
                        IconBadge(iconSize) {
                            if (bmp != null) {
                                Image(bmp, spoken, Modifier.size(iconSize * 0.75f), colorFilter = ColorFilter.tint(Palette.accent))
                            } else {
                                BasicText(initials(label), style = Mono.copy(color = Palette.accent, fontSize = (iconSize.value * 0.35f).sp))
                            }
                        }
                    bmp != null ->
                        Image(bmp, spoken, Modifier.size(iconSize), colorFilter = if (mono) ColorFilter.tint(Palette.accent) else null)
                    else ->
                        Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
                            BasicText(initials(label), style = Mono.copy(color = Palette.accent, fontSize = (iconSize.value * 0.45f).sp))
                        }
                }
            }
            if (showLabel) TileLabel(label)
        }
    }
}

@Composable
internal fun Modifier.notificationDot(show: Boolean): Modifier {
    if (!show) return this
    val fill = Palette.accent
    val ring = Palette.background
    return drawWithContent {
        drawContent()
        val radius = size.width * 0.114f
        val center = Offset(size.width * 0.85f, size.width * 0.15f)
        drawCircle(ring, radius * 1.25f, center)
        drawCircle(fill, radius, center)
    }
}

internal val TilePad = 4.dp

internal val LocalTileRow = staticCompositionLocalOf<Dp?> { null }

internal fun tileRow(
    cellH: Float,
    gap: Int,
    density: Density,
) = with(density) { (cellH - gap).toDp() } - TilePad * 2

@Composable
internal fun BoxWithConstraintsScope.showsLabel() = showsLabel(maxHeight, LocalTileRow.current)

internal fun showsLabel(
    height: Dp,
    row: Dp?,
) = (if (row != null && height <= row * 1.5f) row else height) > 64.dp

internal fun BoxWithConstraintsScope.tileIconSize(
    label: Boolean,
    full: Boolean = LauncherStyle.bareAppIcons,
) = min(maxWidth, maxHeight - if (label) 18.dp else 0.dp) * if (full) 0.95f else 0.85f

internal const val PausedAlpha = 0.4f

@Composable
internal fun Modifier.tileFrame(focused: Boolean) =
    when {
        !LauncherStyle.bareAppIcons -> tile(focused)
        focused -> frame(LauncherStyle.focusWidth, LauncherStyle.focusBorder)
        else -> this
    }

@Composable
internal fun TileLabel(text: String) {
    BasicText(
        text,
        style =
            if (LauncherStyle.bareAppIcons) {
                Mono.copy(fontSize = TextSize.Small, textAlign = TextAlign.Center, color = Color.White, shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 6f))
            } else {
                Mono.copy(fontSize = TextSize.Small, textAlign = TextAlign.Center)
            },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun IconBadge(
    size: Dp,
    fill: Color = Palette.surface,
    content: @Composable BoxScope.() -> Unit,
) = Box(Modifier.size(size).clip(LauncherStyle.shape(size / 2)).background(fill), contentAlignment = Alignment.Center, content = content)

