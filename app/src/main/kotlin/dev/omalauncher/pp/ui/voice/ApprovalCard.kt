package dev.omalauncher.pp.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.R
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.ui.CodeBlock
import dev.omalauncher.pp.ui.Mono
import dev.omalauncher.pp.ui.TextSize
import dev.omalauncher.pp.ui.card
import dev.omalauncher.pp.voice.Act
import dev.omalauncher.pp.voice.VoiceSession

@Composable
internal fun ApprovalCard(
    session: VoiceSession,
    a: VoiceSession.Approval,
    agentName: String,
) {
    val choices = a.choices
    if (choices != null) {
        Column(Modifier.padding(12.dp).card(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BasicText(stringResource(R.string.voice_asks, agentName), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            Box(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                BasicText(a.label, style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
            }
            for (choice in choices) Row { Answer(choice, Palette.accent) { session.ask(choice) } }
            Row { Answer(stringResource(R.string.voice_skip), Palette.muted) { session.reply(a.id, null) } }
            BasicText(stringResource(if (session.typing) R.string.voice_or_type_answer else R.string.voice_or_say_answer), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
        }
        return
    }
    Column(Modifier.padding(12.dp).card(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val showDetail = a.detail.isNotEmpty() && a.detail != a.label
        val what =
            if (showDetail && a.act.verb == Act.Verb.Run && a.act.what.isNotEmpty() && a.detail.startsWith(a.act.what)) {
                stringResource(R.string.voice_do_command)
            } else {
                a.said
            }
        BasicText(stringResource(R.string.voice_wants, agentName, what), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
        if (showDetail) Box(Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState())) { CodeBlock(a.detail) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Answer(stringResource(R.string.voice_allow), Palette.green, filled = true) { session.answer(a.id, true) }
            if (a.key != null) Answer(stringResource(R.string.voice_always), Palette.accent) { session.answer(a.id, true, always = true) }
            Answer(stringResource(R.string.voice_deny), Palette.red) { session.answer(a.id, false) }
        }
        BasicText(stringResource(if (session.typing) R.string.voice_or_type else R.string.voice_or_say), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
}

@Composable
private fun RowScope.Answer(
    label: String,
    color: Color,
    filled: Boolean = false,
    onClick: () -> Unit,
) = Box(
    Modifier
        .weight(1f)
        .clip(LauncherStyle.shape(8.dp))
        .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, color.copy(alpha = 0.6f), LauncherStyle.shape(8.dp)))
        .clickable(onClick = onClick)
        .padding(vertical = 12.dp),
    contentAlignment = Alignment.Center,
) { BasicText(label, style = Mono.copy(color = if (filled) Palette.background else color)) }
