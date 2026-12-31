package dev.omalauncher.ui.settings

import dev.omalauncher.SettingsPage
import dev.omalauncher.StoreArrival
import dev.omalauncher.widgets.checkSecretsCommand
import dev.omalauncher.widgets.publishWidgetCommand
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.market.StoreLink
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
import dev.omalauncher.Runtime
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.home.GesturesScreen
import dev.omalauncher.ui.home.PagesScreen
import dev.omalauncher.ui.store.ShareWidgetScreen
import dev.omalauncher.ui.store.StoreScreen
import dev.omalauncher.ui.store.StoreTab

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
    arrival: StoreArrival?,
    onClose: () -> Unit,
) {
    val close = { page: SettingsPage -> if (stack.indexOf(page) == 0) onClose() else stack.pop(page) }
    // Compose runs the back handlers added later first: the screens' own (a store page, a license).
    BackHandler(enabled = stack.isNotEmpty()) { close(stack.last()) }
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        stack.toList().forEachIndexed { i, page ->
            key(page) {
                CompositionLocalProvider(LocalPanelBack provides if (i == 0) null else ({ close(page) })) {
                    SettingsPage(runtime, page, stack, homePage, arrival, onDismiss = { close(page) })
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
    arrival: StoreArrival?,
    onDismiss: () -> Unit,
) {
    val close = onDismiss
    val linuxInstalled = runtime.bootstrap.state.collectAsState().value == LinuxState.Installed && !runtime.linux.stopped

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
        SettingsPage.Themes -> Store(runtime, homePage, close, StoreTab.Themes)
        SettingsPage.Agents ->
            if (!linuxInstalled) {
                LinuxScreen(runtime, onDismiss = close)
            } else {
                AgentsScreen(
                    runtime.agents,
                    onDismiss = close,
                    onOpen = { agent ->
                        close()
                        runtime.terminal(agent.command, agent.name, agent)
                    },
                )
            }
        SettingsPage.Store -> key(arrival) { Store(runtime, homePage, close, link = arrival?.link) }
        SettingsPage.FaceStore -> Store(runtime, homePage, close, fullScreen = true)
        SettingsPage.AppStore -> Store(runtime, homePage, close, StoreTab.Apps)
        SettingsPage.PanelStore -> Store(runtime, homePage, close, StoreTab.Panels)
        SettingsPage.WallpaperStore -> Store(runtime, homePage, close, StoreTab.Wallpapers)
        SettingsPage.Packages -> PackagesScreen(runtime, onDismiss = close)
        SettingsPage.Linux -> LinuxScreen(runtime, onDismiss = close)
        SettingsPage.Licenses -> LicensesScreen(COMPONENTS, onDismiss = close)
        SettingsPage.Gestures -> {
            var sharing by remember { mutableStateOf<WidgetSpec?>(null) }
            GesturesScreen(runtime, onDismiss = close, onAgent = ::agent, onStore = { stack.push(SettingsPage.PanelStore) }, onShare = { sharing = it })
            sharing?.let { spec -> ShareOwl(runtime, spec, ::agent) { sharing = null } }
        }
        SettingsPage.Permissions -> PermissionsScreen(runtime, onDismiss = close)
        SettingsPage.Computers -> LinkedComputersScreen(runtime, onDismiss = close, onLinux = { stack.push(SettingsPage.Linux) })
        SettingsPage.Backup -> BackupScreen(runtime, onDismiss = close)
        SettingsPage.HallOfFame -> HallOfFameScreen(runtime.hallOfFame, onDismiss = close)
    }
}

@Composable
private fun Store(
    runtime: Runtime,
    homePage: Int,
    onDismiss: () -> Unit,
    tab: StoreTab = StoreTab.Widgets,
    fullScreen: Boolean = false,
    link: StoreLink? = null,
) = StoreScreen(
    runtime.widgets,
    runtime.agents.installed,
    homePage,
    runtime.themes,
    runtime.gestures,
    onDismiss = onDismiss,
    onOpenApp = runtime::openOwlApp,
    initialTab = tab,
    fullScreen = fullScreen,
    link = link,
)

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
