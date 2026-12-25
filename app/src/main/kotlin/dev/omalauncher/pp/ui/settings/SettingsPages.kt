package dev.omalauncher.pp.ui.settings

import dev.omalauncher.pp.SettingsPage
import dev.omalauncher.pp.widgets.lang.OwlKind
import dev.omalauncher.pp.widgets.checkSecretsCommand
import dev.omalauncher.pp.widgets.publishWidgetCommand
import dev.omalauncher.pp.widgets.WidgetSpec
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.ui.LocalPanelBack
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.GesturesScreen
import dev.omalauncher.pp.ui.home.PagesScreen
import dev.omalauncher.pp.ui.store.ShareWidgetScreen
import dev.omalauncher.pp.ui.store.StoreScreen
import dev.omalauncher.pp.ui.HiddenAppsScreen
import dev.omalauncher.pp.ui.JobsScreen
import dev.omalauncher.pp.ui.QuickTilesScreen
import dev.omalauncher.pp.ui.SearchScreen
import dev.omalauncher.pp.ui.SnapshotsScreen
import dev.omalauncher.pp.ui.SshScreen
import dev.omalauncher.pp.ui.focus.FocusScreen

fun SnapshotStateList<SettingsPage>.push(page: SettingsPage) {
    val at = indexOf(page)
    if (at >= 0) removeRange(at + 1, size) else add(page)
}

fun SnapshotStateList<SettingsPage>.pop(page: SettingsPage) {
    val at = indexOf(page)
    if (at >= 0) removeRange(at, size)
}

@Composable
fun SettingsPages(
    runtime: Runtime,
    stack: SnapshotStateList<SettingsPage>,
    homePage: Int,
    onClose: () -> Unit,
) {
    val close = { page: SettingsPage -> if (stack.indexOf(page) == 0) onClose() else stack.pop(page) }
    // Compose runs the back handlers added later first: the screens' own (a store page, a license).
    BackHandler(enabled = stack.isNotEmpty()) { close(stack.last()) }
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        stack.toList().forEachIndexed { i, page ->
            key(page) {
                CompositionLocalProvider(LocalPanelBack provides if (i == 0) null else ({ close(page) })) {
                    SettingsPage(runtime, page, stack, homePage, onDismiss = { close(page) })
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    runtime: Runtime,
    page: SettingsPage,
    stack: SnapshotStateList<SettingsPage>,
    homePage: Int,
    onDismiss: () -> Unit,
) {
    val close = onDismiss
    val linuxInstalled = runtime.bootstrap.state.collectAsState().value == LinuxState.Installed

    fun agent(
        title: String,
        command: (String) -> String,
    ) {
        val agent = runtime.agents.default ?: return stack.push(SettingsPage.Agents)
        runtime.terminal(command(agent.bin), title, agent)
    }

    when (page) {
        SettingsPage.Settings ->
            SettingsScreen(
                runtime,
                onDismiss = close,
                onStyle = { stack.push(SettingsPage.Style) },
                onPages = { stack.push(SettingsPage.Pages) },
                onAgents = { stack.push(SettingsPage.Agents) },
                onPackages = { stack.push(SettingsPage.Packages) },
                onLinux = { stack.push(SettingsPage.Linux) },
                onLicenses = { stack.push(SettingsPage.Licenses) },
                onGestures = { stack.push(SettingsPage.Gestures) },
                onSearch = { stack.push(SettingsPage.Search) },
                onHiddenApps = { stack.push(SettingsPage.HiddenApps) },
                onQuickTiles = { stack.push(SettingsPage.QuickTiles) },
                onFocus = { stack.push(SettingsPage.Focus) },
                onPermissions = { stack.push(SettingsPage.Permissions) },
                onComputers = { stack.push(SettingsPage.Computers) },
                onHallOfFame = { stack.push(SettingsPage.HallOfFame) },
                onBackup = { stack.push(SettingsPage.Backup) },
            )
        SettingsPage.Style -> StyleScreen(runtime, onDismiss = close, onBrowse = { stack.push(SettingsPage.Themes) }, onWallpapers = { stack.push(SettingsPage.WallpaperStore) }, onAgent = ::agent)
        SettingsPage.Pages -> {
            var sharing by remember { mutableStateOf<WidgetSpec?>(null) }
            PagesScreen(runtime, onDismiss = close, onAgent = ::agent, onShare = { sharing = it })
            sharing?.let { spec -> ShareOwl(runtime, spec, ::agent) { sharing = null } }
        }
        SettingsPage.Themes -> ThemeCatalogScreen(runtime.themes, onDismiss = close)
        SettingsPage.Agents ->
            if (!linuxInstalled) {
                LinuxScreen(runtime, onDismiss = close)
            } else {
                AgentsScreen(
                    runtime,
                    onDismiss = close,
                    onJobs = { stack.push(SettingsPage.Jobs) },
                    onOpen = { agent ->
                        close()
                        runtime.terminal(agent.command, agent.name, agent)
                    },
                )
            }
        SettingsPage.Store -> StoreScreen(runtime.widgets, runtime.agents.installed, homePage, runtime.themes.picked, onDismiss = close, onOpenApp = runtime::openOwlApp, gestures = runtime.gestures, themes = runtime.themes)
        SettingsPage.FaceStore -> StoreScreen(runtime.widgets, runtime.agents.installed, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.Face, onOpenApp = runtime::openOwlApp, gestures = runtime.gestures, themes = runtime.themes)
        SettingsPage.AppStore -> StoreScreen(runtime.widgets, runtime.agents.installed, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.App, onOpenApp = runtime::openOwlApp, gestures = runtime.gestures, themes = runtime.themes)
        SettingsPage.PanelStore -> StoreScreen(runtime.widgets, runtime.agents.installed, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.Panel, onOpenApp = runtime::openOwlApp, gestures = runtime.gestures, themes = runtime.themes)
        SettingsPage.WallpaperStore -> StoreScreen(runtime.widgets, runtime.agents.installed, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.Wallpaper, onOpenApp = runtime::openOwlApp, gestures = runtime.gestures, themes = runtime.themes)
        SettingsPage.Packages -> PackagesScreen(runtime, onDismiss = close)
        SettingsPage.Linux -> LinuxScreen(runtime, onDismiss = close, onSsh = { stack.push(SettingsPage.Ssh) }, onSnapshots = { stack.push(SettingsPage.Snapshots) })
        SettingsPage.Ssh -> SshScreen(runtime, onDismiss = close)
        SettingsPage.Licenses -> LicensesScreen(COMPONENTS, onDismiss = close)
        SettingsPage.Gestures -> {
            var sharing by remember { mutableStateOf<WidgetSpec?>(null) }
            GesturesScreen(runtime, onDismiss = close, onAgent = ::agent, onStore = { stack.push(SettingsPage.PanelStore) }, onShare = { sharing = it })
            sharing?.let { spec -> ShareOwl(runtime, spec, ::agent) { sharing = null } }
        }
        SettingsPage.Search -> SearchScreen(runtime, onDismiss = close)
        SettingsPage.HiddenApps -> HiddenAppsScreen(runtime, onDismiss = close)
        SettingsPage.QuickTiles -> QuickTilesScreen(runtime, onDismiss = close)
        SettingsPage.Focus -> dev.omalauncher.pp.ui.focus.FocusScreen(runtime, onDismiss = close)
        SettingsPage.Snapshots -> SnapshotsScreen(runtime, onDismiss = close)
        SettingsPage.Jobs -> JobsScreen(runtime, onDismiss = close)
        SettingsPage.Permissions -> PermissionsScreen(runtime, onDismiss = close)
        SettingsPage.Computers -> LinkedComputersScreen(runtime, onDismiss = close, onLinux = { stack.push(SettingsPage.Linux) })
        SettingsPage.Backup -> BackupScreen(runtime, onDismiss = close)
        SettingsPage.HallOfFame -> HallOfFameScreen(runtime.hallOfFame, onDismiss = close)
    }
}

@Composable
private fun ShareOwl(
    runtime: Runtime,
    spec: WidgetSpec,
    agent: (title: String, command: (String) -> String) -> Unit,
    onDone: () -> Unit,
) {
    ShareWidgetScreen(
        spec,
        onPublish =
            if (runtime.widgets.isOwnWidget(spec)) {
                {
                    onDone()
                    agent("Publish ${spec.name}") { publishWidgetCommand(it, spec) }
                }
            } else {
                null
            },
        onCheck = {
            onDone()
            agent("Check ${spec.name}") { checkSecretsCommand(it, spec) }
        },
        onDismiss = onDone,
    )
}
