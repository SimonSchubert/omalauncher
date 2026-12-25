package dev.omalauncher.pp.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.linux.Bootstrap
import dev.omalauncher.pp.linux.JobState
import dev.omalauncher.pp.linux.SystemUpdates
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.JobLog
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card

@Composable
internal fun SetupUpdates(
    bootstrap: Bootstrap,
    onRetry: () -> Unit,
) {
    val state by bootstrap.updates.collectAsState()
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
            if (failed != null) BracketAction(stringResource(R.string.settings_retry), Palette.accent, onClick = onRetry)
        }
        JobLog(state)
    }
}

@Composable
internal fun LinuxUpdatesRows(
    updates: SystemUpdates,
    onUpdate: () -> Unit,
) {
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
    UpdateLines(lines, ready, onUpdate)
    JobLog(job)
}

@Composable
internal fun UpdateLines(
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
internal fun ago(millis: Long): String {
    val minutes = (System.currentTimeMillis() - millis) / 60_000
    return when {
        minutes < 1 -> stringResource(R.string.settings_just_now)
        minutes < 60 -> stringResource(R.string.settings_minutes_ago, minutes)
        minutes < 48 * 60 -> stringResource(R.string.settings_hours_ago, minutes / 60)
        else -> stringResource(R.string.settings_days_ago, minutes / (24 * 60))
    }
}
