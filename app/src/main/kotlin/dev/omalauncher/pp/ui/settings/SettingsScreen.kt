package dev.omalauncher.pp.ui.settings

import dev.omalauncher.pp.ui.LocalPanelScrollEnd
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.annotation.WorkerThread
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import dev.omalauncher.pp.net.GitHubStars
import dev.omalauncher.pp.system.openUrl
import dev.omalauncher.pp.ui.frame
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.ColorFilter
import dev.omalauncher.pp.ui.Icons
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.pp.system.AppLanguage
import dev.omalauncher.pp.BuildConfig
import dev.omalauncher.pp.net.LocalNetwork
import dev.omalauncher.pp.backup.ZipBackup
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.JobState
import dev.omalauncher.pp.linux.LinuxState
import dev.omalauncher.pp.widgets.Market
import dev.omalauncher.pp.widgets.WidgetEngine
import dev.omalauncher.pp.widgets.market.CatalogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import dev.omalauncher.pp.ui.BelowAnchorEnd
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.ChoicePopup
import dev.omalauncher.pp.ui.Glyph
import dev.omalauncher.pp.ui.JobLog
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.OverlayPanel
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.Symbol
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card
import dev.omalauncher.pp.ui.home.AnnouncementDialog
import dev.omalauncher.pp.ui.home.gestureLabel
import dev.omalauncher.pp.ui.passesKeys
import dev.omalauncher.pp.ui.rememberAskPermission
import dev.omalauncher.pp.ui.ConfirmDialog
import dev.omalauncher.pp.ui.hiddenAppsSubtitle
import dev.omalauncher.pp.ui.otherAppsRow
import dev.omalauncher.pp.ui.focus.focusSubtitle

@Composable
fun SettingsScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onStyle: () -> Unit,
    onPages: () -> Unit,
    onAgents: () -> Unit,
    onPackages: () -> Unit,
    onLinux: () -> Unit,
    onLicenses: () -> Unit,
    onGestures: () -> Unit,
    onSearch: () -> Unit,
    onHiddenApps: () -> Unit = {},
    onQuickTiles: () -> Unit,
    onFocus: () -> Unit = {},
    onPermissions: () -> Unit,
    onComputers: () -> Unit,
    onHallOfFame: () -> Unit,
    onBackup: () -> Unit,
) {
    val context = LocalContext.current
    val linux by runtime.bootstrap.state.collectAsState()
    val installed = linux == LinuxState.Installed
    val missingApps by produceState(0, installed, runtime.pacman.revision.intValue, runtime.widgets.missing.toMap()) { value = if (installed) runtime.missingApps.count() else 0 }
    var localNetworkMissing by remember { mutableStateOf(LocalNetwork.missing(context)) }
    // Once Android won't show its dialog any more, the switch is in the app's own settings.
    val askLocalNetwork = rememberAskPermission(LocalNetwork.PERMISSION) { localNetworkMissing = !it }
    val roles = remember { context.getSystemService(RoleManager::class.java) }
    val homeRoleMissing = { roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME) }
    var notHome by remember { mutableStateOf(homeRoleMissing()) }
    LifecycleResumeEffect(Unit) {
        notHome = homeRoleMissing()
        localNetworkMissing = LocalNetwork.missing(context)
        onPauseOrDispose {}
    }
    val askHome =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            notHome = homeRoleMissing()
            // Android stops asking after earlier refusals: the choice is then in its home app settings.
            if (notHome) context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    LaunchedEffect(Unit) { runtime.announcements.check() }
    AnnouncementDialog(runtime)
    OverlayPanel(stringResource(R.string.settings_title), onDismiss, contentWidth = ReadingWidth, scrollsUnderBars = true) {
        val linuxStatus =
            when (val l = linux) {
                LinuxState.Installed ->
                    stringResource(if (runtime.shuttingDown) R.string.fork_settings_linux_shutting_down else R.string.fork_settings_linux_running)
                LinuxState.Off -> stringResource(R.string.fork_settings_linux_off)
                is LinuxState.Installing ->
                    l.progress?.let { stringResource(R.string.settings_linux_installing_percent, (it * 100).toInt(), stringResource(l.stage.label)) }
                        ?: stringResource(R.string.settings_linux_installing, stringResource(l.stage.label))
                is LinuxState.Failed -> stringResource(R.string.settings_linux_failed)
                LinuxState.Removing -> stringResource(R.string.settings_linux_removing)
                LinuxState.Checking -> stringResource(R.string.settings_checking)
                LinuxState.NotInstalled -> stringResource(R.string.settings_linux_not_installed)
            }
        val needsLinux = stringResource(R.string.settings_needs_linux)
        val rows =
            listOfNotNull(
                SettingsRow(R.string.settings_style, runtime.themes.current?.title ?: stringResource(R.string.settings_style_subtitle), onStyle),
                SettingsRow(R.string.settings_pages, pluralStringResource(R.plurals.settings_pages_subtitle, runtime.widgets.pages.size, runtime.widgets.pages.size), onPages),
                SettingsRow(
                    R.string.settings_gestures,
                    stringResource(R.string.settings_gestures_subtitle, runtime.gestureLabel(runtime.gestures.swipeUp), runtime.gestureLabel(runtime.gestures.swipeDown)),
                    onGestures,
                ),
                SettingsRow(R.string.settings_search, stringResource(R.string.settings_search_subtitle), onSearch),
                SettingsRow(R.string.app_tweaks_settings, hiddenAppsSubtitle(runtime), onHiddenApps),
                SettingsRow(R.string.qs_tiles_title, stringResource(R.string.qs_tiles_subtitle), onQuickTiles),
                SettingsRow(R.string.focus_title, dev.omalauncher.pp.ui.focus.focusSubtitle(runtime), onFocus),
                languageRow(),
                otherAppsRow(),
                SettingsRow(R.string.settings_linux, linuxStatus, onLinux),
                if (installed) {
                    SettingsRow(
                        R.string.settings_agents,
                        runtime.agents.default?.let { stringResource(R.string.settings_agents_default, it.name) } ?: stringResource(R.string.settings_agents_install),
                        onAgents,
                    )
                } else {
                    SettingsRow(R.string.settings_agents, needsLinux, onLinux)
                },
                SettingsRow(R.string.settings_packages, if (!installed) needsLinux else if (missingApps > 0) stringResource(R.string.settings_packages_missing, missingApps) else stringResource(R.string.settings_packages_subtitle), if (installed) onPackages else onLinux),
                SettingsRow(R.string.link_computers_title, linkedComputersStatus(runtime), onComputers),
                if (notHome) {
                    SettingsRow(R.string.settings_home_app, stringResource(R.string.settings_home_app_subtitle)) {
                        askHome.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                    }
                } else {
                    null
                },
                if (localNetworkMissing) {
                    SettingsRow(R.string.settings_local_network, stringResource(R.string.settings_local_network_subtitle)) {
                        askLocalNetwork()
                    }
                } else {
                    null
                },
                SettingsRow(R.string.settings_permissions, stringResource(R.string.settings_permissions_subtitle), onPermissions),
                SettingsRow(R.string.backup_title, stringResource(R.string.backup_subtitle), onBackup),
                olderBackupRow(runtime),
                SettingsRow(R.string.settings_android, stringResource(R.string.settings_android_subtitle)) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                SettingsRow(R.string.settings_licenses, stringResource(R.string.settings_licenses_subtitle), onLicenses),
            )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(LocalPanelScrollEnd.current)) {
            UpdatesBox(runtime, installed)
            if (installed) SetupUpdates(runtime)
            SettingsRows(rows)
            CommunityChips(runtime, onHallOfFame)
        }
    }
}

internal class SettingsRow(
    @StringRes val title: Int,
    val subtitle: String,
    val onClick: () -> Unit,
) {
    var menu: (@Composable (close: () -> Unit) -> Unit)? = null
}

@Composable
private fun languageRow(): SettingsRow {
    val context = LocalContext.current
    val picked by AppLanguage.language.collectAsState()
    val phone = stringResource(R.string.settings_language_phone)
    val label = { tag: String? -> tag?.let(AppLanguage::offeredName) ?: phone }
    return SettingsRow(R.string.settings_language, label(picked)) {}.apply {
        menu = { close -> ChoicePopup(listOf(null) + AppLanguage.supported, picked, BelowAnchorEnd, onDismiss = close, onPick = { AppLanguage.pick(context, it) }, label = label) }
    }
}

/**
 * Imports a zip from OmaLauncher++'s own backup, written before 2.9: it puts one in place and starts the launcher
 * again (see [ZipBackup]), once the user agrees to. Exports go through [BackupScreen].
 */
@Composable
private fun olderBackupRow(runtime: Runtime): SettingsRow {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf<Uri?>(null) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importing = it }
    importing?.let { uri ->
        ConfirmDialog(
            stringResource(R.string.fork_backup_import_title),
            stringResource(R.string.fork_backup_import_message),
            stringResource(R.string.fork_backup_import_confirm),
            onDismiss = { importing = null },
        ) {
            importing = null
            scope.launch {
                val error =
                    withContext(Dispatchers.IO) {
                        runCatching { ZipBackup.import(context, uri) { id, provider -> runtime.appWidgets.info(id)?.provider?.flattenToString() == provider } }
                            .exceptionOrNull()
                    }
                toast(
                    when {
                        error is ZipBackup.NotABackup && error.newer -> resources.getString(R.string.fork_backup_newer)
                        error is ZipBackup.NotABackup -> resources.getString(R.string.fork_backup_not_a_backup)
                        else -> resources.getString(R.string.fork_backup_import_failed, error?.message)
                    },
                )
            }
        }
    }
    return SettingsRow(R.string.fork_settings_older_backup, stringResource(R.string.fork_settings_older_backup_subtitle)) {
        // Some file managers call a zip just bytes.
        open.launch(arrayOf(ZipBackup.MIME, "application/x-zip-compressed", "application/octet-stream"))
    }
}

@Composable
private fun SettingsRows(rows: List<SettingsRow>) {
    val next = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) {
            key(row.title) {
                var open by remember { mutableStateOf(false) }
                Row(
                    when (row.title) {
                        R.string.settings_home_app, R.string.settings_local_network -> Modifier.passesKeys(next)
                        R.string.settings_android -> Modifier.focusRequester(next)
                        else -> Modifier
                    }.card(onClick = { if (row.menu != null) open = !open else row.onClick() }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText(stringResource(row.title), style = Mono.copy(fontSize = TextSize.Item))
                        BasicText(row.subtitle, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                    }
                    Box {
                        Symbol(if (row.menu == null) Glyph.ChevronRight else if (open) Glyph.ChevronUp else Glyph.ChevronDown, Palette.accent, fontSize = TextSize.Title)
                        if (open) row.menu?.invoke { open = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupUpdates(runtime: Runtime) {
    val state by runtime.bootstrap.updates.collectAsState()
    val failed = state as? JobState.Failed
    val working = state as? JobState.Working
    if (failed == null && working == null) return
    Column(
        Modifier.padding(bottom = 8.dp).card(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                if (working != null) stringResource(R.string.settings_system_updating, stringResource(working.action).lowercase()) else stringResource(R.string.settings_system_update_failed),
                Modifier.weight(1f),
                style = Mono.copy(color = if (failed != null) Palette.red else Palette.accent),
            )
            if (failed != null) BracketAction(stringResource(R.string.settings_retry), Palette.accent, onClick = runtime::retryUpdates)
        }
        JobLog(state)
    }
}

@Composable
private fun UpdatesBox(
    runtime: Runtime,
    linux: Boolean,
) {
    val updates = runtime.updates
    val engine = runtime.widgets
    val markets = engine.markets
    val launcher = runtime.launcherUpdates
    // Out here: Play's screen answers after the launcher section may have gone.
    val playScreen = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { launcher.onResult(it.resultCode) }
    if (linux) LaunchedEffect(Unit) { updates.check() }
    LaunchedEffect(Unit) { launcher.check() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { markets.forEach { it.load() } }
        markets.forEach { it.refreshIfStale() }
    }
    val linuxPending = linux && (updates.pending?.count ?: 0) > 0
    val marketUpdates by produceState(MarketUpdates(emptyList(), emptyList()), markets) {
        snapshotFlow { markets.map { it.entries to it.installed.toMap() } to engine.specs.toList() }.collectLatest {
            value = withContext(Dispatchers.IO) { marketUpdates(markets) }
        }
    }
    val (held, ready) = marketUpdates
    val pending = held + ready
    val busy = updates.job is JobState.Working || updates.checking || engine.updating || markets.any { it.loading } || launcher.checking
    val widgets = pending.isNotEmpty() || engine.updating || engine.updateError != null
    val launcherShown = launcher.available || launcher.failed
    if (!linux && !widgets && !launcherShown) return
    Column(
        Modifier.padding(bottom = 8.dp).card(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val title =
                when {
                    linux -> R.string.settings_system_updates
                    widgets -> R.string.settings_widget_updates
                    else -> R.string.settings_launcher_updates
                }
            BasicText(stringResource(title), Modifier.weight(1f), style = Mono.copy(fontSize = TextSize.Item))
            when {
                busy -> {}
                linuxPending && ready.isNotEmpty() ->
                    BracketAction(stringResource(R.string.settings_update_all), Palette.accent) {
                        runtime.updateSystem()
                        engine.updateAll()
                    }
                linuxPending || ready.isNotEmpty() || launcher.available -> {}
                // A composition scope would cancel the check: this branch leaves composition as soon as checking starts.
                else ->
                    BracketAction(stringResource(R.string.settings_check), Palette.muted) {
                        runtime.checkUpdates()
                        engine.checkUpdates()
                    }
            }
        }
        if (linux) LinuxUpdatesRows(runtime)
        if (linux && widgets) BasicText(stringResource(R.string.settings_widget_updates), Modifier.padding(top = 8.dp), style = Mono.copy(fontSize = TextSize.Item))
        if (widgets) WidgetUpdatesRows(engine, markets, ready, held)
        if (launcherShown && (linux || widgets)) BasicText(stringResource(R.string.settings_launcher_updates), Modifier.padding(top = 8.dp), style = Mono.copy(fontSize = TextSize.Item))
        if (launcherShown) {
            // Play restarts the launcher, which would cut a running system or widget update off halfway.
            val launcherReady = launcher.available && !busy
            val line = launcher.version?.let { stringResource(R.string.settings_launcher_update_github, BuildConfig.VERSION_NAME, it) } ?: stringResource(R.string.settings_launcher_update_available)
            if (launcher.available) UpdateLines(listOf(line), launcherReady) { launcher.start(playScreen) }
            if (launcher.failed) BasicText(stringResource(R.string.settings_launcher_update_failed), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
        }
    }
}

@Composable
private fun LinuxUpdatesRows(runtime: Runtime) {
    val updates = runtime.updates
    val pending = updates.pending
    val job = updates.job
    val working = job is JobState.Working
    val lines =
        when {
            working -> listOf(stringResource(R.string.settings_updating))
            updates.checking -> listOf(stringResource(R.string.settings_checking))
            pending == null -> listOf(stringResource(R.string.settings_not_checked))
            pending.error != null -> listOf(stringResource(pending.error))
            pending.count == 0 -> listOf(stringResource(R.string.settings_up_to_date, ago(pending.checkedAt)))
            else -> pending.tools.map { "${it.name} ${it.current} → ${it.latest}" } + pending.packages
        }
    val ready = (pending?.count ?: 0) > 0 && !working && !updates.checking
    UpdateLines(lines, ready) { runtime.updateSystem() }
    JobLog(job)
}

private class MarketUpdate(
    val entry: CatalogEntry,
    val from: String?,
) {
    val line get() = "${entry.name} $from → ${entry.version}"
}

private data class MarketUpdates(
    val held: List<MarketUpdate>,
    val ready: List<MarketUpdate>,
)

@WorkerThread
private fun marketUpdates(markets: List<Market>): MarketUpdates {
    val (held, ready) = markets.flatMap { m -> m.updates.map { m to it } }.partition { (m, e) -> m.edited(e) }
    fun lines(updates: List<Pair<Market, CatalogEntry>>) = updates.map { (m, e) -> MarketUpdate(e, m.installedVersion(e)?.version) }
    return MarketUpdates(lines(held), lines(ready))
}

@Composable
private fun WidgetUpdatesRows(
    engine: WidgetEngine,
    markets: List<Market>,
    ready: List<MarketUpdate>,
    held: List<MarketUpdate>,
) {
    val checking = markets.any { it.loading }
    val lines =
        when {
            engine.updating -> listOf(stringResource(R.string.settings_updating))
            checking -> listOf(stringResource(R.string.settings_checking))
            ready.isNotEmpty() || held.isNotEmpty() -> ready.map { it.line }
            markets.any { it.error != null } -> listOf(stringResource(R.string.settings_store_unreachable))
            markets.any { it.refreshedAt == 0L } -> listOf(stringResource(R.string.settings_not_checked))
            else -> listOf(stringResource(R.string.settings_up_to_date, ago(markets.minOf { it.refreshedAt })))
        }
    UpdateLines(lines, ready.isNotEmpty() && !engine.updating && !checking, engine::updateAll)
    if (!engine.updating && !checking && held.isNotEmpty()) {
        val names = held.joinToString { it.line }
        BasicText(stringResource(R.string.settings_updates_held, names), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
    engine.updateError?.let { BasicText(it, style = Mono.copy(color = Palette.red, fontSize = TextSize.Small), maxLines = 3) }
}

@Composable
private fun UpdateLines(
    lines: List<String>,
    ready: Boolean,
    onUpdate: () -> Unit,
) {
    val shown = if (lines.size > MAX_LINES) lines.take(MAX_LINES - 1) + stringResource(R.string.settings_more_lines, lines.size - MAX_LINES + 1) else lines
    val style = Mono.copy(color = if (ready) Palette.accent else Palette.muted, fontSize = TextSize.Small)
    Row {
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            for (line in shown) BasicText(line, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (ready) BracketAction(stringResource(R.string.settings_update), Palette.accent, onClick = onUpdate)
    }
}

private const val MAX_LINES = 10

@Composable
private fun ago(millis: Long): String {
    val minutes = (System.currentTimeMillis() - millis) / 60_000
    return when {
        minutes < 1 -> stringResource(R.string.settings_just_now)
        minutes < 60 -> stringResource(R.string.settings_minutes_ago, minutes)
        minutes < 48 * 60 -> stringResource(R.string.settings_hours_ago, minutes / 60)
        else -> stringResource(R.string.settings_days_ago, minutes / (24 * 60))
    }
}

@Composable
private fun CommunityChips(
    runtime: Runtime,
    onHallOfFame: () -> Unit,
) {
    val context = LocalContext.current
    val stars = runtime.gitHubStars
    LaunchedEffect(Unit) {
        stars.check()
        runtime.hallOfFame.refresh()
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CommunityChip(Icons.X, HallOfFame.AUTHOR_HANDLE) { context.openUrl(HallOfFame.AUTHOR_URL) }
        CommunityChip(Icons.GitHub, "★ " + (stars.count?.let(GitHubStars::label) ?: "")) { context.openUrl(GitHubStars.REPO_URL) }
        CommunityChip(Icons.X, stringResource(R.string.settings_hall_of_fame), onHallOfFame)
    }
}

@Composable
private fun CommunityChip(
    icon: Painter,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .frame(1.dp, Palette.border, Color.Transparent, radius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(icon, null, Modifier.size(14.dp), colorFilter = ColorFilter.tint(Palette.foreground))
        Spacer(Modifier.width(8.dp))
        BasicText(label.trim(), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small))
    }
}
