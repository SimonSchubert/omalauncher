package dev.omalauncher.pp.ui.settings

import dev.omalauncher.pp.ui.LocalPanelScrollEnd
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.theme.ForkStyle
import dev.omalauncher.pp.theme.OmarchyTheme
import dev.omalauncher.pp.theme.Style
import dev.omalauncher.pp.theme.StyleStore
import kotlinx.coroutines.launch
import dev.omalauncher.pp.ui.ConfirmDialog
import dev.omalauncher.pp.theme.Corners
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.OverlayPanel
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.DrawerIconsOption
import dev.omalauncher.pp.ui.IconOptions
import dev.omalauncher.pp.ui.TextDialog
import dev.omalauncher.pp.ui.TextSize

@Composable
fun StyleScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onBrowse: () -> Unit,
    onWallpapers: () -> Unit,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
) {
    val store = runtime.themes
    val scope = rememberCoroutineScope()
    RescanThemes(store)
    var installOpen by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<OmarchyTheme?>(null) }
    val linux by runtime.bootstrap.state.collectAsState()
    OverlayPanel(stringResource(R.string.style_title), onDismiss, scrollsUnderBars = true) {
        val style = runtime.style
        val draggedOpacity = remember { mutableStateOf<Double?>(null) }
        LazyColumn(contentPadding = LocalPanelScrollEnd.current) {
            item {
                ThemeSection(
                    store,
                    onBrowse = onBrowse,
                    onInstall = {
                        store.clearInstallError()
                        installOpen = true
                    },
                    onRemove = { removing = it },
                )
            }
            store.current?.let { theme -> item { WallpaperSection(runtime, theme, onAgent, onStore = onWallpapers) } }
            item { Heading(R.string.style_home_screen) }
            item { Flag(R.string.style_icons, R.string.style_monochrome, R.string.style_colored, style, Style.MONOCHROME_ICONS) }
            item { DrawerIconsOption(style) }
            item { ChoiceOption(R.string.style_launcher_icons, listOf(R.string.style_icons_smooth to Style.SMOOTH_ICONS, R.string.style_icons_pixel to Style.PIXEL_ICONS), Style.ICON_STYLE, style) }
            item { Flag(R.string.style_home_apps, R.string.style_boxed, R.string.style_icon_only, style, Style.APP_TILES) }
            item { Flag(R.string.style_recent_apps, R.string.style_shown, R.string.style_hidden, style, Style.RECENT_APPS) }
            if (style.style[Style.RECENT_APPS]) item { BarFileOption(runtime, onAgent, STRIP_TEXTS) }
            item { Flag(R.string.style_empty_page_left, R.string.style_shown, R.string.style_hidden, style, Style.EMPTY_PAGE_LEFT) }
            item { Flag(R.string.style_empty_page_right, R.string.style_shown, R.string.style_hidden, style, Style.EMPTY_PAGE_RIGHT) }
            item { Flag(R.string.style_parallax, R.string.style_on, R.string.style_off, style, Style.PARALLAX) }
            item { ChoiceOption(R.string.style_page_turn, listOf(R.string.style_page_turn_flat to "flat", R.string.style_page_turn_curl to "curl"), Style.PAGE_TURN, style) }
            item { ChoiceOption(R.string.style_page_backgrounds, listOf(R.string.style_page_backgrounds_fade to ForkStyle.FADE, R.string.style_page_backgrounds_slide to ForkStyle.SLIDE), ForkStyle.PAGE_BACKGROUNDS, style) }
            item { Flag(R.string.style_app_animation, R.string.style_on, R.string.style_off, style, Style.APP_ANIMATION) }
            item { CountOption(R.string.style_columns, Style.COLUMNS, style) }
            item { Flag(R.string.style_pages, R.string.style_pages_one, R.string.style_pages_auto, style, Style.FORCE_SINGLE_PAGE) }
            item { Flag(R.string.style_cover_screen, R.string.style_cover_upright, R.string.style_cover_turned, style, Style.COVER_SCREEN) }
            item { Flag(R.string.style_unfolded, R.string.style_unfolded_own, R.string.style_unfolded_pages, style, Style.UNFOLDED_LAYOUT) }
            if (style.style[Style.UNFOLDED_LAYOUT]) item { CountOption(R.string.style_unfolded_columns, Style.UNFOLDED_COLUMNS, style) }
            item { NumberOption(R.string.style_corners, Corners.entries.map { it.label to it.scale.toDouble() }, Style.CORNER_SCALE, style) }
            item { HomePreview(runtime, draggedOpacity.value) }
            // This fork's icon settings (style.toml's [icons], from Omalauncher+).
            item { IconOptions(runtime, style) }
            // Like Hyprland's gaps_in, gaps_out and border_size; the colors are in style.toml.
            item { Heading(R.string.style_widgets) }
            item { Stepper(R.string.style_gaps_in, style, Style.GAPS_IN) }
            item { Stepper(R.string.style_gaps_out, style, Style.GAPS_OUT) }
            item { Stepper(R.string.style_border_width, style, Style.TILE_BORDER_WIDTH) }
            item { NumberSlider(R.string.style_opacity, style, Style.TILE_OPACITY, draggedOpacity) }
            item { Flag(R.string.style_frosted_glass, R.string.style_on, R.string.style_off, style, Style.TILE_FROST) }
            item { WidgetPreview(draggedOpacity.value) }
            item { Heading(R.string.style_screens) }
            item { Flag(R.string.style_screens_frame, R.string.style_screens_wrap, R.string.style_screens_inset, style, Style.SCREEN_WRAP) }
            if (!style.style[Style.SCREEN_WRAP]) item { Stepper(R.string.style_gaps_out, style, Style.SCREEN_GAPS_OUT) }
            item { Stepper(R.string.style_border_width, style, Style.SCREEN_BORDER_WIDTH) }
            // keybar.owl reads these as gapsOut and borderWidth.
            item { Heading(R.string.style_keybar) }
            item { BarFileOption(runtime, onAgent, KEYBAR_TEXTS) }
            item { Stepper(R.string.style_gaps_out, style, Style.KEYBAR_GAPS_OUT) }
            item { Stepper(R.string.style_border_width, style, Style.KEYBAR_BORDER_WIDTH) }
            item { Heading(R.string.style_system_bars) }
            item { Flag(R.string.style_status_bar, R.string.style_shown, R.string.style_hidden, style, Style.STATUS_BAR_SHOWN) }
            item { Flag(R.string.style_bars_background, R.string.style_shown, R.string.style_hidden, style, Style.STATUS_BAR.framed, Style.NAVIGATION_BAR.framed) }
            item { Stepper(R.string.style_border_width, style, Style.STATUS_BAR.borderWidth, Style.NAVIGATION_BAR.borderWidth) }
            if (linux == LinuxState.Installed) {
                item { Heading(R.string.style_launcher_widgets) }
                item {
                    val fonts = listOf(Style.SYSTEM_FONT) + runtime.terminalFont.families
                    val systemFont = stringResource(R.string.style_system_font)
                    FontOption(fonts, style.style[Style.FONT], label = { if (it == Style.SYSTEM_FONT) systemFont else it }) { family ->
                        style.update { it.with(Style.FONT, family) }
                    }
                }
                item { TerminalSection(runtime.terminalFont, runtime.launcherFont, style, runtime.agents.default?.name) }
                item {
                    BasicText(
                        stringResource(R.string.style_more_settings, "~/${StyleStore.GUEST_DIR}/defaults.toml"),
                        Modifier.padding(top = 20.dp),
                        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                    )
                }
            }
        }
        if (installOpen) {
            TextDialog(
                stringResource(R.string.style_install_theme),
                "",
                stringResource(R.string.style_install),
                hint = stringResource(R.string.style_install_hint),
                onDismiss = { installOpen = false },
            ) { url ->
                installOpen = false
                scope.launch { store.install(url) }
            }
        }
        removing?.let { theme ->
            val builtIn = theme.dirs.size > 1
            ConfirmDialog(
                stringResource(R.string.style_remove_theme_title, theme.title.lowercase()),
                stringResource(if (builtIn) R.string.style_remove_theme_builtin else R.string.style_remove_deleted),
                stringResource(R.string.style_remove),
                onDismiss = { removing = null },
            ) {
                removing = null
                scope.launch { store.remove(theme) }
            }
        }
    }
}
