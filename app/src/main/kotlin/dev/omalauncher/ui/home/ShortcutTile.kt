package dev.omalauncher.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import dev.omalauncher.apps.spokenLabel
import dev.omalauncher.widgets.Shortcut
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.tile

@Composable
fun ShortcutTile(
    shortcut: Shortcut,
    label: String,
    icon: ImageBitmap?,
    focused: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
    onSwipe: () -> Unit = onTap,
    paused: Boolean = false,
    clone: Boolean = false,
    dot: Boolean = false,
    shutter: Boolean = false,
) {
    val mono = LauncherStyle.monochromeIcons
    val bare = LauncherStyle.bareAppIcons
    val name = spokenLabel(label, shortcut.profile, clone)
    val spoken = if (dot) stringResource(R.string.home_app_has_notifications, name) else name
    BoxWithConstraints(
        modifier
            .alpha(if (paused) PausedAlpha else 1f)
            .tileFrame(focused)
            .verticalSwipeOrTap(shortcut.key to shutter, swipeEnabled = shutter, onTap = onTap, onSwipe = onSwipe)
            .padding(4.dp),
    ) {
        val showLabel = showsLabel()
        val iconSize = tileIconSize(showLabel)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            val bmp = icon
            Box(Modifier.notificationDot(dot).shutterIndicator(shutter)) {
                when {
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

@Composable
internal fun Modifier.shutterIndicator(show: Boolean): Modifier {
    if (!show) return this
    val fill = Palette.accent
    val ring = Palette.background
    return drawWithContent {
        drawContent()
        val w = size.width * 0.34f
        val h = size.height * 0.11f
        val left = size.width - w - size.width * 0.06f
        val top = size.height - h - size.height * 0.06f
        val pad = h * 0.28f
        drawRoundRect(ring, Offset(left - pad, top - pad), Size(w + pad * 2, h + pad * 2), CornerRadius(h, h))
        drawRoundRect(fill, Offset(left, top), Size(w, h), CornerRadius(h / 2f, h / 2f))
    }
}

internal fun BoxWithConstraintsScope.showsLabel() = maxHeight > 64.dp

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

private val NON_ALNUM = Regex("[^A-Za-z0-9]+")

internal fun initials(name: String): String {
    val words = name.split(NON_ALNUM).filter { it.isNotEmpty() }
    return when {
        words.size >= 2 -> "${words[0][0]}${words[1][0]}".uppercase()
        words.isNotEmpty() -> words[0].take(2).replaceFirstChar(Char::uppercase)
        else -> "?"
    }
}
