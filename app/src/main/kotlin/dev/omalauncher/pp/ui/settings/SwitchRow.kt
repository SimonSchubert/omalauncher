package dev.omalauncher.pp.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.omalauncher.pp.R
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.ActionsRow
import dev.omalauncher.pp.ui.BracketAction
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card

@Composable
internal fun SwitchRow(
    title: String,
    status: String,
    on: Boolean,
    turnOn: () -> Unit,
    turnOff: () -> Unit,
) {
    ActionsRow(
        Modifier.card(),
        actions = {
            if (on) {
                BracketAction(stringResource(R.string.linux_gpu_turn_off), Palette.red, onClick = turnOff)
            } else {
                BracketAction(stringResource(R.string.linux_gpu_turn_on), Palette.accent, onClick = turnOn)
            }
        },
    ) {
        Column {
            BasicText(title, style = Mono.copy(fontSize = TextSize.Item))
            BasicText(status, style = Mono.copy(color = if (on) Palette.green else Palette.muted, fontSize = TextSize.Small))
        }
    }
}
