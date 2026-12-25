package dev.omalauncher.pp.ui.home

import android.content.Context
import android.content.res.Configuration
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.pp.ui.voice.VoiceIcon
import dev.omalauncher.pp.ui.voice.MicIcon
import dev.omalauncher.pp.system.AppLanguage
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.ui.EdgeGap
import dev.omalauncher.pp.ui.HomeGap
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.tile
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.apps.AppHandlers
import dev.omalauncher.pp.apps.recentApps
import dev.omalauncher.pp.ui.Mark

enum class HomeSide { Left, Right }

/**
 * Before Android 14, Compose hears of a configuration change through the application, before the activity's own
 * bounds follow: coming back from an app that forced landscape, the window measured as still landscape until the next
 * change.
 */
@Composable
internal fun windowSize(): IntSize {
    val size = LocalWindowInfo.current.containerSize
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    return if (portrait == size.width > size.height) IntSize(size.height, size.width) else size
}

@Composable
internal fun homeTurned(): Boolean = homeTurned(windowSize(), rememberRotation())

@Composable
private fun homeTurned(
    window: IntSize,
    rotation: Int,
): Boolean {
    if (window.width <= window.height || showsTwoPages(window) || unfoldedScreen(window)) return false
    return !coverScreen(window, rotation)
}

@Composable
internal fun coverScreen(): Boolean = coverScreen(windowSize(), rememberRotation())

@Composable
private fun coverScreen(
    window: IntSize,
    rotation: Int,
): Boolean = !showsTwoPages(window) && !unfoldedScreen(window) && isCoverScreen(window, rotation, with(LocalDensity.current) { window.height.toDp() }, LauncherStyle.coverScreen)

/**
 * Samsung letterboxes the launcher above the cameras of a Galaxy Z Flip's cover screen, so it gets a window wider than
 * tall (948x835 px on a Flip 8, 474x418 dp) while the display reports no rotation. A phone in landscape reports
 * ROTATION_90 or ROTATION_270.
 */
internal fun isCoverScreen(
    window: IntSize,
    rotation: Int,
    heightDp: Dp,
    enabled: Boolean,
): Boolean {
    if (!enabled || window.width <= window.height) return false
    if (rotation != Surface.ROTATION_0 && rotation != Surface.ROTATION_180) return false
    return heightDp < PHONE_MAX_SHORT_SIDE
}

internal val PHONE_MAX_SHORT_SIDE = 600.dp

/** Turning straight from one landscape to the other changes no size. */
@Composable
private fun rememberRotation(): Int {
    val view = LocalView.current
    var rotation by remember(view) { mutableIntStateOf(view.display?.rotation ?: Surface.ROTATION_0) }
    DisposableEffect(view) {
        val displays = view.context.getSystemService(DisplayManager::class.java)
        val listener =
            object : DisplayManager.DisplayListener {
                override fun onDisplayChanged(displayId: Int) {
                    view.display?.let { rotation = it.rotation }
                }

                override fun onDisplayAdded(displayId: Int) {}

                override fun onDisplayRemoved(displayId: Int) {}
            }
        displays.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    // A window's new size can arrive before the listener hears of the rotation, so ask the display.
    val heard = rotation
    return view.display?.rotation ?: heard
}

@Composable
internal fun homeSide(): HomeSide? {
    val rotation = rememberRotation()
    val window = windowSize()
    val tablet = with(LocalDensity.current) { minOf(window.width, window.height).toDp() } >= PHONE_MAX_SHORT_SIDE
    return when {
        !homeTurned(window, rotation) || tablet -> null
        rotation == Surface.ROTATION_270 -> HomeSide.Left
        else -> HomeSide.Right
    }
}

internal fun FocusProperties.toHome(
    side: HomeSide?,
    home: FocusRequester,
) {
    when (side) {
        null -> up = home
        HomeSide.Left -> right = home
        HomeSide.Right -> left = home
    }
}

@Composable
internal fun showsTwoPages(window: IntSize): Boolean = !LauncherStyle.forceSinglePage && !LauncherStyle.unfoldedLayout && unfoldedShape(window)

@Composable
internal fun unfoldedScreen(): Boolean = unfoldedScreen(windowSize())

@Composable
private fun unfoldedScreen(window: IntSize): Boolean = LauncherStyle.unfoldedLayout && unfoldedShape(window)

@Composable
private fun unfoldedShape(window: IntSize): Boolean {
    val context = LocalContext.current
    val hinge = remember(context) { hasHinge(context) }
    return isUnfoldedShape(window, with(LocalDensity.current) { (window.width / 2).toDp() }, hinge)
}

/**
 * Most inner screens' halves run from about 0.52 (Pixel 9 Pro Fold) to 0.6 (Pixel Fold) wide for their height; tablets
 * in landscape are 0.75 for 3:2 and 0.8 for 16:10. A Galaxy Z Fold8's halves are 0.662 (#246), as phone-shaped as a 4:3
 * tablet's (0.667).
 */
internal fun isUnfoldedShape(
    window: IntSize,
    halfWidth: Dp,
    hinge: Boolean,
): Boolean {
    if (window.height <= 0 || halfWidth < TWO_PAGES_MIN_WIDTH) return false
    val max = if (hinge) HINGED_HALF_MAX_ASPECT else UNFOLDED_HALF_MAX_ASPECT
    return window.width / 2f / window.height in 0.4f..max
}

private const val UNFOLDED_HALF_MAX_ASPECT = 0.65f

private const val HINGED_HALF_MAX_ASPECT = 0.7f

private fun hasHinge(context: Context): Boolean =
    context.packageManager.hasSystemFeature(FEATURE_HINGE_ANGLE) ||
        context.getSystemService(SensorManager::class.java)?.getDefaultSensor(TYPE_HINGE_ANGLE) != null

/** PackageManager.FEATURE_SENSOR_HINGE_ANGLE and Sensor.TYPE_HINGE_ANGLE are both API 30. */
private const val FEATURE_HINGE_ANGLE = "android.hardware.sensor.hinge_angle"
private const val TYPE_HINGE_ANGLE = 36

private val TWO_PAGES_MIN_WIDTH = 320.dp

@Composable
internal fun sideWidth(runtime: Runtime): Dp {
    val strip = stripRoom(runtime, vertical = true)
    return with(LocalDensity.current) {
        val gap = HomeGap.roundToPx()
        ((if (LauncherStyle.recentApps) strip.roundToPx() + gap else 0) + PromptBarHeight.roundToPx() + EdgeGap.roundToPx()).toDp()
    }
}

@Composable
internal fun SideRail(
    runtime: Runtime,
    state: LauncherState,
    handlers: AppHandlers,
    side: HomeSide,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxHeight().padding(vertical = EdgeGap),
        horizontalArrangement = if (side == HomeSide.Left) Arrangement.Start else Arrangement.End,
    ) {
        val alone = !(LauncherStyle.recentApps && recentApps(runtime, 1).isNotEmpty())
        val strip = @Composable {
            if (LauncherStyle.recentApps) {
                RecentStrip(
                    runtime,
                    if (alone) Modifier else Modifier.focusRequester(state.stripEntry).focusGroup(),
                    vertical = true,
                    home = state.homeEntry,
                    side = side,
                )
            }
        }
        if (side == HomeSide.Left) {
            Spacer(Modifier.width(EdgeGap))
            PromptRail(runtime, state, side, alone)
            Spacer(Modifier.width(HomeGap))
            strip()
        } else {
            strip()
            Spacer(Modifier.width(HomeGap))
            PromptRail(runtime, state, side, alone)
            Spacer(Modifier.width(EdgeGap))
        }
    }
}

@Composable
private fun PromptRail(
    runtime: Runtime,
    state: LauncherState,
    side: HomeSide,
    alone: Boolean,
) {
    val linux = linuxPhase(runtime) == LinuxPhase.Installed
    val agent = runtime.agents.default
    val opensVoice = rememberOpensVoice(runtime, agent, linux)
    val hints =
        listOfNotNull(
            agent?.takeIf { linux }?.let { stringResource(R.string.home_prompt_hint_agent, it.bin) },
            stringResource(R.string.home_prompt_hint),
            stringResource(R.string.home_prompt_hint_short),
        )
    val style = Mono.copy(fontSize = TextSize.Item, color = Palette.muted)
    Column(
        Modifier
            .then(if (alone) Modifier.focusRequester(state.stripEntry) else Modifier)
            .width(PromptBarHeight)
            .fillMaxHeight()
            .tile()
            .focusProperties { if (alone) toHome(side, state.homeEntry) }
            .clickable { state.open() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
            val line = with(LocalDensity.current) { style.fontSize.toDp() } * 1.3f
            val room = (maxHeight / line).toInt() - 2
            // One letter per line pulls Arabic script apart into letters that no longer join, so there the rail has no hint.
            val hint = if (AppLanguage.rightToLeft) "" else hints.firstOrNull { it.length <= room }.orEmpty()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(line), contentAlignment = Alignment.Center) {
                    Mark("❯", "right", Palette.accent, Modifier.rotate(90f), style.fontSize)
                }
                for (c in hint) {
                    Box(Modifier.height(if (c == ' ') line / 2 else line), contentAlignment = Alignment.Center) {
                        if (c != ' ') BasicText(c.toString(), style = style)
                    }
                }
                Box(Modifier.padding(top = 2.dp).size(10.dp, line * 0.8f).background(Palette.accent))
            }
        }
        Box(
            Modifier
                .size(PromptBarHeight)
                .clickable {
                    state.promptRequest = PromptRequest.Listen
                    state.open()
                },
            contentAlignment = Alignment.Center,
        ) { if (opensVoice) VoiceIcon(Palette.foreground) else MicIcon(Palette.foreground) }
    }
}
