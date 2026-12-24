package dev.omaracle

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.ScreenAgent
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.system.hasPermission
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.ActionsRow
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.LocalPanelScrollEnd
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.appDetails
import dev.omalauncher.ui.card
import dev.omalauncher.ui.rememberAskPermission
import dev.omalauncher.ui.settings.Label
import dev.omalauncher.ui.settings.PhoneFoldersRow
import dev.omalauncher.ui.settings.RemoveLinux
import dev.omalauncher.ui.settings.RunningRow
import dev.omalauncher.ui.settings.SwitchRow

@Composable
fun SettingsScreen(
    runtime: AgentRuntime,
    onDismiss: () -> Unit,
    onAgents: () -> Unit,
) {
    val linux by runtime.bootstrap.state.collectAsState()
    OverlayPanel(stringResource(R.string.activity_settings).lowercase(), onDismiss, contentWidth = ReadingWidth, scrollsUnderBars = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(LocalPanelScrollEnd.current), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OpenRow(stringResource(R.string.agents_title), onAgents)
            if (runtime.linuxRunning) OpenRow(stringResource(R.string.activity_terminal).lowercase()) { runtime.openTerminal() }
            Label(stringResource(R.string.permissions_title))
            Permissions(runtime)
            if (linux == LinuxState.Installed) {
                Label(stringResource(R.string.linux_title))
                PhoneFoldersRow(runtime.phoneFolders)
                RunningRow(runtime.linuxStopped, runtime.linuxRunning, runtime::startLinux, runtime::stopLinux)
                RemoveLinux {
                    runtime.removeLinux()
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun OpenRow(
    title: String,
    onOpen: () -> Unit,
) {
    ActionsRow(Modifier.card(), actions = { BracketAction(stringResource(R.string.agents_open), Palette.accent, onClick = onOpen) }) {
        BasicText(title, style = Mono.copy(fontSize = TextSize.Item))
    }
}

@Composable
private fun Permissions(runtime: AgentRuntime) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val changed = {
        tick++
        runtime.location.recheck()
        runtime.calendar.recheck()
    }
    LifecycleResumeEffect(Unit) {
        changed()
        onPauseOrDispose {}
    }
    val open = { intent: Intent -> runCatching { context.startActivity(intent) }.let {} }
    val details = { open(appDetails(context)) }

    @Composable
    fun Row(
        @StringRes title: Int,
        uses: String,
        on: Boolean,
        turnOn: () -> Unit,
        turnOff: () -> Unit = details,
    ) = SwitchRow(stringResource(title), stringResource(if (on) R.string.permissions_on else R.string.permissions_off, uses), on, turnOn, turnOff)

    @Composable
    fun Asked(
        @StringRes title: Int,
        uses: String,
        permission: String,
    ) = Row(title, uses, context.hasPermission(permission), rememberAskPermission(permission) { changed() })

    tick
    val accessibility = { open(ScreenAgent.settings()) }
    Row(R.string.agent_screen, stringResource(R.string.agent_screen_uses), ScreenAgent.on, accessibility, accessibility)
    Asked(R.string.permissions_mic, stringResource(R.string.activity_voice).lowercase(), Manifest.permission.RECORD_AUDIO)
    Asked(R.string.permissions_location, stringResource(R.string.agent_location_uses), Manifest.permission.ACCESS_COARSE_LOCATION)
    Asked(R.string.permissions_calendar, stringResource(R.string.agent_calendar_uses), Manifest.permission.READ_CALENDAR)

    val notificationSettings =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    @SuppressLint("InlinedApi")
    val notifications = Manifest.permission.POST_NOTIFICATIONS
    val askNotifications = rememberAskPermission(notifications, notificationSettings) { changed() }
    Row(
        R.string.permissions_notifications,
        stringResource(R.string.agent_notifications_uses),
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
        turnOn = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.hasPermission(notifications)) askNotifications() else open(notificationSettings) },
        turnOff = { open(notificationSettings) },
    )
}
