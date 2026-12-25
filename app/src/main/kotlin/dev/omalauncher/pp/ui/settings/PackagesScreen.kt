package dev.omalauncher.pp.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import dev.omalauncher.pp.linux.CorePackages
import dev.omalauncher.pp.ui.LocalPanelScrollEnd
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.R
import dev.omalauncher.pp.linux.AUR
import dev.omalauncher.pp.linux.JobState
import dev.omalauncher.pp.linux.MissingApp
import dev.omalauncher.pp.linux.Package
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.JobLog
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.OverlayPanel
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card
import dev.omalauncher.pp.ui.home.SearchField
import dev.omalauncher.pp.ui.passesKeys
import dev.omalauncher.pp.ui.takesPassedKeys

@Composable
fun PackagesScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
) {
    val pacman = runtime.pacman
    val scope = rememberCoroutineScope()
    // Opened from a package the bar found, on that package.
    var query by remember { mutableStateOf(runtime.search.takePackageQuery().orEmpty()) }
    val revision = pacman.revision.intValue
    val loaded by produceState<Pair<String, List<Package>>?>(null, query, revision) {
        val q = query.trim()
        if (q.isNotEmpty()) delay(350)
        value = q to (if (q.isEmpty()) pacman.installed() else pacman.search(q))
    }
    val missing by produceState(emptyList<MissingApp>(), revision, runtime.missingApps.installing, runtime.widgets.missing.toMap()) { value = runtime.missingApps.find() }
    val searching = loaded?.first != query.trim()
    val showMissing = query.isBlank() && missing.isNotEmpty()
    val listState = rememberLazyListState()
    LaunchedEffect(showMissing) {
        val belowInsertedCard = listState.firstVisibleItemIndex <= 2 && listState.firstVisibleItemScrollOffset == 0
        if (showMissing && belowInsertedCard) listState.requestScrollToItem(0)
    }

    fun act(block: suspend () -> Boolean) {
        scope.launch { if (block()) runtime.refreshApps() }
    }

    OverlayPanel(stringResource(R.string.packages_title), onDismiss, contentWidth = ReadingWidth, scrollsUnderBars = true) {
        SearchField(query, onChange = { query = it }, onGo = {}, placeholder = stringResource(R.string.packages_search))
        BasicText(
            stringResource(R.string.packages_intro),
            Modifier.padding(vertical = 8.dp),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
        )
        val list = loaded?.second.orEmpty()
        val status =
            when {
                searching -> stringResource(if (query.isBlank()) R.string.packages_loading else R.string.packages_searching)
                query.isBlank() -> stringResource(R.string.packages_installed, list.size)
                list.isEmpty() -> stringResource(R.string.packages_none)
                else -> pluralStringResource(R.plurals.packages_results, list.size, list.size)
            }
        val statusLine = @Composable { BasicText(status, style = Mono.copy(color = Palette.muted)) }
        if (!showMissing) Box(Modifier.padding(bottom = 6.dp)) { statusLine() }
        LazyColumn(state = listState, contentPadding = LocalPanelScrollEnd.current, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showMissing) {
                item(key = "missing") {
                    MissingAppsCard(
                        missing,
                        installing = runtime.missingApps.installing,
                        repoJob = runtime.missingApps.repoJob,
                        aurJobs = pacman.states,
                        onInstall = runtime::installMissing,
                        onForget = { scope.launch { runtime.missingApps.forgetImported() } },
                    )
                }
                item(key = "status") { statusLine() }
            }
            // pacman lists a package in two repos (one the user added) twice.
            items(list, key = { "${it.repo}/${it.name}" }) { pkg ->
                PackageRow(
                    pkg = pkg,
                    core = pkg.name in CorePackages.PROTECTED,
                    state = pacman.states[pkg.name] ?: JobState.Idle,
                    onInstall = { act { pacman.install(pkg) } },
                    onRemove = { act { pacman.remove(pkg.name) } },
                )
            }
        }
    }
}

@Composable
private fun MissingAppsCard(
    missing: List<MissingApp>,
    installing: Boolean,
    repoJob: JobState,
    aurJobs: Map<String, JobState>,
    onInstall: (List<MissingApp>) -> Unit,
    onForget: () -> Unit,
) {
    var changed by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val picked = missing.filter { it.fromAur == (it.name in changed) }
    Column(Modifier.card(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(stringResource(R.string.packages_missing, missing.size), style = Mono.copy(fontSize = TextSize.Item))
        BasicText(stringResource(R.string.packages_missing_about), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
        for (app in missing) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(app in picked, enabled = !installing, role = Role.Checkbox) { changed = if (app.name in changed) changed - app.name else changed + app.name }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Check(app in picked)
                BasicText(app.name, Modifier.weight(1f), style = Mono)
                if (app.fromAur) BasicText(AUR, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            }
            JobLog(aurJobs[app.name] ?: JobState.Idle)
        }
        JobLog(repoJob)
        Row {
            if (installing) {
                BasicText(stringResource(R.string.linux_job_working, stringResource(R.string.linux_job_installing)), style = Mono.copy(color = Palette.accent))
            } else {
                if (picked.isNotEmpty()) BracketAction(stringResource(R.string.packages_install), Palette.accent) { onInstall(picked) }
                if (missing.any { it.imported }) BracketAction(stringResource(R.string.packages_missing_forget), Palette.muted, onClick = onForget)
            }
        }
    }
}

@Composable
private fun PackageRow(
    pkg: Package,
    core: Boolean,
    state: JobState,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    var confirming by remember(pkg.name, pkg.installed) { mutableStateOf(false) }
    Column(
        Modifier.card(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(pkg.name, style = Mono.copy(fontSize = TextSize.Item))
                    Spacer(Modifier.padding(start = 8.dp))
                    BasicText(
                        listOfNotNull(pkg.repo, pkg.version).joinToString(" "),
                        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (pkg.description.isNotEmpty()) {
                    BasicText(pkg.description, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            val confirm = remember { FocusRequester() }
            when {
                state is JobState.Working -> BasicText(stringResource(R.string.linux_job_working, stringResource(state.action)), style = Mono.copy(color = Palette.accent))
                pkg.installed && core -> BasicText(stringResource(R.string.packages_required), Modifier.padding(horizontal = 8.dp), style = Mono.copy(color = Palette.muted))
                pkg.installed && confirming -> BracketAction(stringResource(R.string.packages_confirm), Palette.red, Modifier.focusRequester(confirm).passesKeys(), onRemove)
                pkg.installed -> BracketAction(stringResource(R.string.packages_remove), Palette.red, Modifier.takesPassedKeys().passesKeys(confirm)) { confirming = true }
                else -> BracketAction(stringResource(R.string.packages_install), Palette.accent, Modifier.takesPassedKeys().passesKeys(), onInstall)
            }
        }
        JobLog(state)
    }
}
