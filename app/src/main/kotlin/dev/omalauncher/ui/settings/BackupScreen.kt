package dev.omalauncher.ui.settings

import android.content.ActivityNotFoundException
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.backup.Backup
import dev.omalauncher.backup.BackupInfo
import dev.omalauncher.backup.BackupJob
import dev.omalauncher.backup.BackupPart
import dev.omalauncher.backup.NewerBackup
import dev.omalauncher.backup.NotABackup
import dev.omalauncher.backup.SwapOutcome
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.LocalPanelScrollEnd
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.card
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

@Composable
fun BackupScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
) {
    val backup = runtime.backup
    val job = backup.job
    val context = LocalContext.current
    val resources = LocalResources.current
    var picked by rememberSaveable { mutableStateOf(BackupPart.entries.toList()) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { to -> to?.let { backup.export(it, picked.toSet()) } }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(backup::read) }
    val sizes by produceState(emptyMap<BackupPart, Long>()) { value = backup.sizes() }

    fun <T> ActivityResultLauncher<T>.pick(input: T) {
        try {
            launch(input)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, resources.getString(R.string.backup_no_picker), Toast.LENGTH_SHORT).show()
        }
    }

    OverlayPanel(stringResource(R.string.backup_title), onDismiss, contentWidth = ReadingWidth, scrollsUnderBars = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(LocalPanelScrollEnd.current), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Outcome(Backup.outcomeAtStart)
            BackupCard(stringResource(R.string.backup_export)) {
                Note(stringResource(R.string.backup_export_about))
                for (part in BackupPart.entries) {
                    PartRow(part, sizes[part], part in picked) { on -> picked = if (on) picked + part else picked - part }
                }
                Note(stringResource(R.string.backup_left_out), Palette.red)
                when (job) {
                    BackupJob.Exporting -> Note(stringResource(R.string.backup_exporting), Palette.accent)
                    else -> {
                        if (job == BackupJob.Exported) Note(stringResource(R.string.backup_exported), Palette.accent)
                        if (job is BackupJob.ExportFailed) Note(stringResource(R.string.backup_export_failed, job.reason), Palette.red)
                        if (picked.isNotEmpty()) BracketAction(stringResource(R.string.backup_export), Palette.accent) { create.pick("omalauncher-${LocalDate.now()}.tar.gz") }
                    }
                }
            }
            BackupCard(stringResource(R.string.backup_import)) {
                Note(stringResource(R.string.backup_import_about))
                when (job) {
                    BackupJob.Reading -> Note(stringResource(R.string.backup_reading), Palette.accent)
                    BackupJob.Restarting -> Note(stringResource(R.string.backup_restarting), Palette.accent)
                    else -> {
                        if (job is BackupJob.ImportFailed) Note(importError(job.error), Palette.red)
                        BracketAction(stringResource(R.string.backup_import), Palette.accent) { open.pick(arrayOf("*/*")) }
                    }
                }
            }
        }
    }
    if (job is BackupJob.Ready) {
        ConfirmDialog(
            stringResource(R.string.backup_confirm_title),
            describe(job.info) + "\n\n" + stringResource(R.string.backup_import_about),
            stringResource(R.string.backup_import),
            onDismiss = backup::cancelImport,
            onConfirm = backup::import,
        )
    }
}

@Composable
private fun Outcome(outcome: SwapOutcome?) {
    when (outcome) {
        null -> Unit
        SwapOutcome.Imported ->
            BackupCard(stringResource(R.string.backup_imported)) {
                Note(stringResource(R.string.backup_imported_todo))
            }
        SwapOutcome.Failed -> BackupCard(stringResource(R.string.backup_import_failed), Palette.red) {}
    }
}

@Composable
private fun describe(info: BackupInfo): String {
    val locale = LocalResources.current.configuration.locales[0]
    val created = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(info.created))
    return stringResource(R.string.backup_made, created, info.versionName) + "\n" + stringResource(R.string.backup_contents, info.parts.map { stringResource(it.title) }.joinToString(" · "))
}

private val BackupPart.title
    get() =
        when (this) {
            BackupPart.Home -> R.string.backup_part_home
            BackupPart.Style -> R.string.backup_part_style
            BackupPart.Settings -> R.string.backup_part_settings
        }

private val BackupPart.about
    get() =
        when (this) {
            BackupPart.Home -> R.string.backup_part_home_about
            BackupPart.Style -> R.string.backup_part_style_about
            BackupPart.Settings -> R.string.backup_part_settings_about
        }

@Composable
private fun PartRow(
    part: BackupPart,
    size: Long?,
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(on)
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(part.title), style = Mono)
            Note(stringResource(part.about))
        }
        if (size != null) Note(Formatter.formatShortFileSize(LocalContext.current, size))
    }
}

@Composable
private fun importError(error: Exception) =
    when (error) {
        is NewerBackup -> stringResource(R.string.backup_newer, error.versionName)
        is NotABackup -> stringResource(R.string.backup_not_an_export)
        else -> stringResource(R.string.backup_cant_read, error.message ?: error.toString())
    }

@Composable
private fun BackupCard(
    title: String,
    color: Color = Palette.foreground,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(title, style = Mono.copy(color = color, fontSize = TextSize.Item))
        content()
    }
}

@Composable
private fun Note(
    text: String,
    color: Color = Palette.muted,
) = BasicText(text, style = Mono.copy(color = color, fontSize = TextSize.Small))
