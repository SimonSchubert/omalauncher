package dev.omalauncher.pp.ui.store

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextOverflow
import dev.omalauncher.pp.R
import dev.omalauncher.pp.theme.GestureAction
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.theme.ThemeStore
import dev.omalauncher.pp.theme.WallpaperPick
import dev.omalauncher.pp.theme.WallpaperPlace
import dev.omalauncher.pp.theme.panel
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.DialogFrame
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.home.Gestures
import dev.omalauncher.pp.ui.settings.WallpaperChooser
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.lang.OwlKind

internal val PLACED = listOf(OwlKind.Panel, OwlKind.Wallpaper)

internal class Placing(
    val kind: OwlKind,
    val name: String,
    val file: String,
)

internal class Placement(
    val on: List<String>,
    @param:StringRes val shown: Int,
    @param:StringRes val pick: Int,
)

@Composable
internal fun placement(
    kind: OwlKind,
    file: String,
    gestures: Gestures?,
    themes: ThemeStore?,
): Placement? =
    when {
        kind == OwlKind.Panel && gestures != null ->
            Placement(gestureChoices(gestures).filter { opens(it.second.get(), file) }.map { it.first }, R.string.store_panel_on, R.string.store_panel_pick)
        kind == OwlKind.Wallpaper && themes != null ->
            Placement(themes.placesShowing(file).map { stringResource(placeName(it)) }, R.string.store_wallpaper_on, R.string.store_wallpaper_pick)
        else -> null
    }

@StringRes
private fun placeName(place: WallpaperPlace) =
    when (place) {
        WallpaperPlace.Home -> R.string.style_home_screen
        WallpaperPlace.Lock -> R.string.style_wallpaper_lock
    }

@Composable
private fun gestureChoices(gestures: Gestures) =
    listOf(
        stringResource(R.string.gestures_swipe_up) to gestures::swipeUp,
        stringResource(R.string.gestures_swipe_down) to gestures::swipeDown,
        stringResource(R.string.gestures_double_tap) to gestures::doubleTap,
    )

@Composable
private fun gestureChoiceLabel(
    engine: WidgetEngine,
    choice: String,
) = when (val action = GestureAction.parseOrNull(choice) ?: GestureAction.None) {
    GestureAction.None -> stringResource(R.string.gestures_nothing)
    is GestureAction.OpenPanel -> engine.panels().firstOrNull { it.file.name == action.file }?.name ?: action.file.removeSuffix(".owl")
    else -> action.encoded
}

private fun opens(
    choice: String,
    file: String,
) = GestureAction.parseOrNull(choice)?.panel == file

@Composable
internal fun swipeUpText(
    engine: WidgetEngine,
    gestures: Gestures,
): String {
    val opens = stringResource(R.string.store_panel_will_open, stringResource(R.string.gestures_swipe_up))
    if (GestureAction.parseOrNull(gestures.swipeUp) == GestureAction.parse(Style.SWIPE_UP.default)) return opens
    return "$opens · " + stringResource(R.string.store_panel_instead, gestureChoiceLabel(engine, gestures.swipeUp))
}

@Composable
private fun PlaceDialog(
    title: String,
    onDone: () -> Unit,
    choices: @Composable () -> Unit,
) = DialogFrame(onDone) {
    BasicText(title, style = Mono.copy(fontSize = TextSize.Title))
    choices()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        BracketAction(stringResource(R.string.store_panel_not_now), Palette.muted, onClick = onDone)
    }
}

@Composable
private fun PlaceChoice(
    label: String,
    here: Boolean,
    insteadOf: String?,
    onPick: () -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically) {
    BracketAction(label, if (here) Palette.green else Palette.accent, onClick = onPick)
    if (!here && insteadOf != null) {
        BasicText(
            stringResource(R.string.store_panel_instead, insteadOf),
            Modifier.weight(1f),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun WallpaperPlaceDialog(
    engine: WidgetEngine,
    themes: ThemeStore,
    chooser: WallpaperChooser,
    name: String,
    file: String,
    onDone: () -> Unit,
) = PlaceDialog(stringResource(R.string.store_wallpaper_place_title, name), onDone) {
    val shown = themes.wallpaperShown
    val here = themes.placesShowing(file)
    for (place in WallpaperPlace.entries) {
        val both = place == WallpaperPlace.Home && themes.lockFollowsHome && WallpaperPlace.Lock in shown
        val now =
            when (val pick = themes.wallpaperOn(place)) {
                is WallpaperPick.Animated -> engine.wallpapers().firstOrNull { it.file.name == pick.file }?.name ?: pick.file.removeSuffix(".owl")
                is WallpaperPick.Image -> stringResource(R.string.style_wallpaper_image)
            }
        PlaceChoice(stringResource(if (both) R.string.store_wallpaper_both else placeName(place)), place in here, now.takeIf { place in shown }) {
            chooser.choose(place, WallpaperPick.Animated(file))
            onDone()
        }
    }
}

@Composable
internal fun PanelGestureDialog(
    engine: WidgetEngine,
    gestures: Gestures,
    name: String,
    file: String,
    onDone: () -> Unit,
) = PlaceDialog(stringResource(R.string.store_panel_gesture_title, name), onDone) {
    for ((label, choice) in gestureChoices(gestures)) {
        val now = choice.get()
        PlaceChoice(label, opens(now, file), gestureChoiceLabel(engine, now)) {
            choice.set(file)
            onDone()
        }
    }
}
