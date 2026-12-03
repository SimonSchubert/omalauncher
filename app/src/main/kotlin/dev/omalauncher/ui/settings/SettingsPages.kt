package dev.omalauncher.ui.settings

import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.WidgetSpec
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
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
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.home.GesturesScreen
import dev.omalauncher.ui.home.PagesScreen
import dev.omalauncher.ui.store.ShareWidgetScreen
import dev.omalauncher.ui.store.StoreScreen

enum class SettingsPage {
    Settings,
    Style,

    Pages,

    Themes,
    Store,

    FaceStore,

    AppStore,
    Packages,

    Linux,
    Licenses,
    Gestures,

    Permissions,

    Computers,
}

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

    when (page) {
        SettingsPage.Settings ->
            SettingsScreen(
                runtime,
                onDismiss = close,
                onStyle = { stack.push(SettingsPage.Style) },
                onPages = { stack.push(SettingsPage.Pages) },
                onPackages = { stack.push(SettingsPage.Packages) },
                onLinux = { stack.push(SettingsPage.Linux) },
                onLicenses = { stack.push(SettingsPage.Licenses) },
                onGestures = { stack.push(SettingsPage.Gestures) },
                onPermissions = { stack.push(SettingsPage.Permissions) },
                onComputers = { stack.push(SettingsPage.Computers) },
            )
        SettingsPage.Style -> StyleScreen(runtime, onDismiss = close, onBrowse = { stack.push(SettingsPage.Themes) }, onEdit = runtime::editWidget)
        SettingsPage.Pages -> {
            var sharing by remember { mutableStateOf<WidgetSpec?>(null) }
            PagesScreen(runtime, onDismiss = close, onEdit = runtime::editWidget, onShare = { sharing = it })
            sharing?.let { spec ->
                ShareWidgetScreen(
                    spec,
                    canSubmitToStore = runtime.widgets.isOwnWidget(spec),
                    onDismiss = { sharing = null },
                )
            }
        }
        SettingsPage.Themes -> ThemeCatalogScreen(runtime.themes, onDismiss = close)
        SettingsPage.Store -> StoreScreen(runtime.widgets, homePage, runtime.themes.picked, onDismiss = close, onOpenApp = runtime::openOwlApp)
        SettingsPage.FaceStore -> StoreScreen(runtime.widgets, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.Face, onOpenApp = runtime::openOwlApp)
        SettingsPage.AppStore -> StoreScreen(runtime.widgets, homePage, runtime.themes.picked, onDismiss = close, initialKind = OwlKind.App, onOpenApp = runtime::openOwlApp)
        SettingsPage.Packages -> PackagesScreen(runtime, onDismiss = close)
        SettingsPage.Linux -> LinuxScreen(runtime, onDismiss = close)
        SettingsPage.Licenses -> LicensesScreen(onDismiss = close)
        SettingsPage.Gestures -> GesturesScreen(runtime, onDismiss = close, onEdit = runtime::editWidget)
        SettingsPage.Permissions -> PermissionsScreen(runtime, onDismiss = close)
        SettingsPage.Computers -> LinkedComputersScreen(runtime, onDismiss = close, onLinux = { stack.push(SettingsPage.Linux) })
    }
}
