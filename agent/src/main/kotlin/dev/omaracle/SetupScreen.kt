package dev.omaracle

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.linux.AGENTS
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.system.hasPermission
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.rememberAskPermission
import dev.omalauncher.ui.settings.AgentPicker
import dev.omalauncher.ui.settings.LinuxProgress
import dev.omalauncher.ui.settings.PrimaryButton
import dev.omalauncher.ui.settings.RunningRow

@Composable
fun SetupScreen(
    runtime: AgentRuntime,
    state: LinuxState,
) {
    var picked by rememberSaveable { mutableStateOf(listOf(AGENTS.first().bin)) }
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val width = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 24.dp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).then(width).padding(vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            BasicText("◆ omaracle", style = Mono.copy(color = Palette.accent, fontSize = 28.sp, fontWeight = FontWeight.Bold))
            when (state) {
                LinuxState.Checking -> BasicText(stringResource(R.string.linux_session_starting), style = Mono.copy(color = Palette.muted))
                LinuxState.NotInstalled -> {
                    BasicText(stringResource(R.string.agent_welcome), style = Mono.copy(lineHeight = 22.sp))
                    AgentPicker(picked) { bin -> picked = if (bin in picked) picked - bin else picked + bin }
                }
                is LinuxState.Installing, is LinuxState.Failed ->
                    LinuxProgress(
                        state,
                        runtime.bootstrap.chosenAgents,
                        runtime::retryLinux,
                        runtime::cancelLinux.takeIf { runtime.bootstrap.cancellable },
                        stringResource(R.string.linux_progress_background),
                    )
                LinuxState.Installed -> RunningRow(runtime.linuxStopped, runtime.linuxRunning, runtime::startLinux, runtime::stopLinux)
                LinuxState.Removing -> BasicText(stringResource(R.string.linux_removing), style = Mono.copy(color = Palette.accent))
            }
        }
        if (state == LinuxState.NotInstalled) Column(width.padding(top = 12.dp, bottom = 16.dp)) { Install(runtime, picked) }
    }
}

@Composable
private fun Install(
    runtime: AgentRuntime,
    picked: List<String>,
) {
    val context = LocalContext.current

    @SuppressLint("InlinedApi")
    val askNotifications = rememberAskPermission(Manifest.permission.POST_NOTIFICATIONS)
    val label = if (picked.isEmpty()) stringResource(R.string.linux_install) else pluralStringResource(R.plurals.linux_install_with_agents, picked.size, picked.size)
    PrimaryButton(label) {
        runtime.installLinux(AGENTS.filter { it.bin in picked })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)) askNotifications()
    }
    Spacer(Modifier.height(12.dp))
    BasicText(stringResource(R.string.agent_start_hint), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, lineHeight = 16.sp))
}
