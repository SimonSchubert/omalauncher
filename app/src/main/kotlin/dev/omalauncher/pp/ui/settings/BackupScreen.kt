package dev.omalauncher.pp.ui.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.backup.Backup
import dev.omalauncher.pp.backup.BackupInfo
import dev.omalauncher.pp.backup.BackupJob
import dev.omalauncher.pp.backup.BackupKeys
import dev.omalauncher.pp.backup.BackupPart
import dev.omalauncher.pp.backup.NewerBackup
import dev.omalauncher.pp.backup.NotABackup
import dev.omalauncher.pp.backup.SwapOutcome
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.DialogFrame
import dev.omalauncher.pp.ui.LocalPanelScrollEnd
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.OverlayPanel
import dev.omalauncher.pp.ui.ReadingWidth
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card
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
    var picked by rememberSaveable { mutableStateOf(BackupPart.entries - BackupPart.Keys) }
    var toLock by rememberSaveable { mutableStateOf<Uri?>(null) }
    val sizes by produceState(emptyMap<BackupPart, Long>()) { value = backup.sizes() }
    val none = setOf(BackupPart.Keys, BackupPart.LinuxApps).filterTo(HashSet()) { sizes[it] == 0L }
    val chosen = picked.toSet() - none
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gzip")) { to ->
        if (BackupPart.Keys in chosen) toLock = to else to?.let { backup.export(it, chosen) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(backup::read) }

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
                    PartRow(part, sizes[part], part in chosen, enabled = part !in none) { on -> picked = picked.toggled(part, on) }
                }
                Note(stringResource(if (BackupPart.Keys in chosen) R.string.backup_left_out_with_keys else R.string.backup_left_out), Palette.red)
                when (job) {
                    BackupJob.Exporting -> Note(stringResource(R.string.backup_exporting), Palette.accent)
                    else -> {
                        if (job == BackupJob.Exported) Note(stringResource(R.string.backup_exported), Palette.accent)
                        if (job is BackupJob.ExportFailed) Note(stringResource(R.string.backup_export_failed, job.reason), Palette.red)
                        if (chosen.isNotEmpty()) BracketAction(stringResource(R.string.backup_export), Palette.accent) { create.pick("omalauncher-${LocalDate.now()}.tar.gz") }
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
        ImportDialog(job, onDismiss = backup::cancelImport, onImport = backup::import)
    }
    toLock?.let { to ->
        NewPasswordDialog(
            onDismiss = {
                toLock = null
                backup.cancelExport(to)
            },
            onConfirm = { password ->
                toLock = null
                backup.export(to, chosen, password)
            },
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

private fun List<BackupPart>.toggled(
    part: BackupPart,
    on: Boolean,
) = when {
    on && part == BackupPart.Keys -> (this + BackupPart.Home + part).distinct()
    on -> this + part
    part == BackupPart.Home -> this - part - BackupPart.Keys
    else -> this - part
}

@Composable
private fun ImportDialog(
    ready: BackupJob.Ready,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var confirmed by remember { mutableStateOf(ready.wrongPassword) }
    if (confirmed) {
        KeysPasswordDialog(ready.wrongPassword, onDismiss, onImport)
        return
    }
    val replaced = if (ready.replacedWidgets.isEmpty()) "" else "\n\n" + stringResource(R.string.backup_replaced, ready.replacedWidgets.joinToString(", "))
    DialogFrame(onDismiss) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(stringResource(R.string.backup_confirm_title), style = Mono.copy(fontSize = TextSize.Title))
            BasicText(describe(ready.info) + replaced + "\n\n" + stringResource(R.string.backup_import_about), style = Mono.copy(color = Palette.muted))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.files_cancel), Palette.muted, onClick = onDismiss)
            BracketAction(stringResource(R.string.backup_import), Palette.red) { if (ready.asksPassword) confirmed = true else onImport("") }
        }
    }
}

@Composable
private fun KeysPasswordDialog(
    wrong: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.backup_part_keys), style = Mono.copy(fontSize = TextSize.Title))
        BasicText(stringResource(R.string.backup_password_import), style = Mono.copy(color = Palette.muted))
        PasswordField(password, R.string.backup_password, { password = it }) { onImport(password) }
        if (wrong) Note(stringResource(R.string.backup_password_wrong), Palette.red)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.files_cancel), Palette.muted, onClick = onDismiss)
            BracketAction(stringResource(R.string.backup_import), Palette.red) { onImport(password) }
        }
    }
}

@Composable
private fun NewPasswordDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    val error =
        when {
            password.length < BackupKeys.MIN_PASSWORD -> stringResource(R.string.backup_password_short, BackupKeys.MIN_PASSWORD)
            password != again -> stringResource(R.string.backup_passwords_differ)
            else -> null
        }
    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.backup_password_new), style = Mono.copy(fontSize = TextSize.Title))
        BasicText(stringResource(R.string.backup_password_about), style = Mono.copy(color = Palette.muted))
        PasswordField(password, R.string.backup_password, { password = it })
        PasswordField(again, R.string.backup_password_again, { again = it }) { if (error == null) onConfirm(password) }
        if (error != null && password.isNotEmpty()) Note(error, Palette.red)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.files_cancel), Palette.muted, onClick = onDismiss)
            BracketAction(stringResource(R.string.backup_export), if (error == null) Palette.accent else Palette.muted) { if (error == null) onConfirm(password) }
        }
    }
}

@Composable
private fun PasswordField(
    text: String,
    @StringRes placeholder: Int,
    onChange: (String) -> Unit,
    onDone: (() -> Unit)? = null,
) {
    BasicTextField(
        value = text,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Mono.copy(fontSize = TextSize.Large),
        cursorBrush = SolidColor(Palette.accent),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(LauncherStyle.shape(12.dp))
                .background(Palette.background)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        decorationBox = { field ->
            Box {
                if (text.isEmpty()) BasicText(stringResource(placeholder), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Large))
                field()
            }
        },
    )
}

private val BackupPart.title
    get() =
        when (this) {
            BackupPart.Home -> R.string.backup_part_home
            BackupPart.Keys -> R.string.backup_part_keys
            BackupPart.Style -> R.string.backup_part_style
            BackupPart.Settings -> R.string.backup_part_settings
            BackupPart.LinuxApps -> R.string.backup_part_linux_apps
        }

private val BackupPart.about
    get() =
        when (this) {
            BackupPart.Home -> R.string.backup_part_home_about
            BackupPart.Keys -> R.string.backup_part_keys_about
            BackupPart.Style -> R.string.backup_part_style_about
            BackupPart.Settings -> R.string.backup_part_settings_about
            BackupPart.LinuxApps -> R.string.backup_part_linux_apps_about
        }

@Composable
private fun PartRow(
    part: BackupPart,
    size: Long?,
    on: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Check(on)
        Column(Modifier.weight(1f)) {
            BasicText(stringResource(part.title), style = if (enabled) Mono else Mono.copy(color = Palette.muted))
            Note(stringResource(part.about))
        }
        when {
            size == null -> Unit
            !enabled -> Note(stringResource(R.string.backup_part_none))
            else -> Note(Formatter.formatShortFileSize(LocalContext.current, size))
        }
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
