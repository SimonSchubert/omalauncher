package dev.omalauncher.ui.store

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
import dev.omalauncher.R
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.ThemeStore
import dev.omalauncher.theme.WallpaperPick
import dev.omalauncher.theme.WallpaperPlace
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.home.Gestures
import dev.omalauncher.ui.settings.WallpaperChooser
import dev.omalauncher.widgets.WidgetEngine
import dev.omalauncher.widgets.lang.OwlKind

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
            Placement(gestureChoices(gestures).filter { it.second.get() == file }.map { it.first }, R.string.store_panel_on, R.string.store_panel_pick)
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
    listOfNotNull(
        R.string.gestures_swipe_up to gestures::swipeUp,
        R.string.gestures_swipe_down to gestures::swipeDown,
        (R.string.gestures_swipe_down_left to gestures::swipeDownLeft).takeIf { gestures.swipeDownLeft != Gestures.SAME },
        (R.string.gestures_swipe_down_right to gestures::swipeDownRight).takeIf { gestures.swipeDownRight != Gestures.SAME },
        R.string.gestures_double_tap to gestures::doubleTap,
    ).map { (label, choice) -> stringResource(label) to choice }

@Composable
private fun gestureChoiceLabel(
    engine: WidgetEngine,
    gestures: Gestures,
    choice: String,
) = gestures.label(choice) ?: engine.panels().firstOrNull { it.file.name == choice }?.name ?: choice.removeSuffix(".owl")

@Composable
internal fun swipeUpText(
    engine: WidgetEngine,
    gestures: Gestures,
): String {
    val opens = stringResource(R.string.store_panel_will_open, stringResource(R.string.gestures_swipe_up))
    if (gestures.swipeUp == Style.SWIPE_UP.default) return opens
    return "$opens · " + stringResource(R.string.store_panel_instead, gestureChoiceLabel(engine, gestures, gestures.swipeUp))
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
                is WallpaperPick.System -> stringResource(R.string.style_wallpaper_system)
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
        PlaceChoice(label, now == file, gestureChoiceLabel(engine, gestures, now)) {
            choice.set(file)
            onDone()
        }
    }
}
