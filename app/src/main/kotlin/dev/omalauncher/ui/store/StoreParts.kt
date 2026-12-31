package dev.omalauncher.ui.store

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.system.shareText
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.widgets.StoreMessage
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.StoreLink

@StringRes
internal fun kindPlural(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widgets
        OwlKind.Face -> R.string.store_kind_faces
        OwlKind.App -> R.string.store_kind_apps
        OwlKind.Panel -> R.string.store_kind_panels
        OwlKind.Keybar -> R.string.store_kind_keybars
        OwlKind.Strip -> R.string.store_kind_strips
        OwlKind.Wallpaper -> R.string.store_kind_wallpapers
    }

@StringRes
internal fun kindName(kind: OwlKind) =
    when (kind) {
        OwlKind.Widget -> R.string.store_kind_widget
        OwlKind.Face -> R.string.store_kind_face
        OwlKind.App -> R.string.store_kind_app
        OwlKind.Panel -> R.string.store_kind_panel
        OwlKind.Keybar -> R.string.store_kind_keybar
        OwlKind.Strip -> R.string.store_kind_strip
        OwlKind.Wallpaper -> R.string.store_kind_wallpaper
    }

@Composable
internal fun StoreMessage.resolve() = if (arg == null) stringResource(text) else stringResource(text, arg)

@Composable
internal fun ShareButton(
    name: String,
    link: StoreLink,
) {
    val context = LocalContext.current
    val chooser = stringResource(R.string.store_share_chooser, name)
    Box(Modifier.clip(CircleShape).clickable { context.shareText(link.url, name, chooser) }.padding(6.dp)) {
        Image(Icons.Share, stringResource(R.string.store_share_link), Modifier.size(20.dp), colorFilter = ColorFilter.tint(Palette.muted))
    }
}

@Composable
internal fun Caption(text: String) = BasicText(text, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))

@Composable
internal fun Chip(
    label: String,
    selected: Boolean,
    highlight: Boolean = false,
    onClick: () -> Unit,
) {
    BasicText(
        label,
        Modifier
            .then(if (highlight && !selected) Modifier.runningLine(Palette.accent, 14.dp) else Modifier)
            .frame(1.dp, if (selected) Palette.accent else Palette.border, if (selected) Palette.accent.copy(alpha = 0.15f) else Color.Transparent, radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        style = Mono.copy(color = if (selected) Palette.accent else Palette.foreground, fontSize = TextSize.Small),
    )
}
