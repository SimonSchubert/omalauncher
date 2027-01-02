package dev.omalauncher.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.voice.OwnRecognizer
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.answerTo
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun AssistScreen(
    host: Runtime,
    opens: Int,
    shown: Boolean,
    earlier: Int,
    onClose: () -> Unit,
    onVoice: () -> Unit,
    onMore: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val session = host.voice
    val speaker = host.speaker
    val speech = remember { Speech(context.applicationContext) { speaker.locale } }
    val active by remember { derivedStateOf { speech.listening || speaker.speaking || session.busy || session.approvals.isNotEmpty() } }
    LifecycleResumeEffect(Unit) {
        OwnRecognizer.keep(context, speaker.locale)
        speaker.warmUp()
        onPauseOrDispose { OwnRecognizer.letGo() }
    }
    DisposableEffect(speech) { onDispose { speech.cancel() } }
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(shown) { if (!shown) speech.cancel() }
    LaunchedEffect(session.voiceAgents.map { it.bin }) { session.wake() }

    val talk = rememberTalk(session, speech, continuous = true, blocked = !shown, speaking = speaker.speaking)
    LaunchedEffect(opens) {
        if (opens == 0) return@LaunchedEffect
        val found = withTimeoutOrNull(AGENT_MS) { while (session.agent == null) delay(50) }
        if (found == null) onVoice() else if (!speech.listening) talk()
    }

    val outside = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Palette.background.copy(alpha = 0.9f)))
            .clickable(interactionSource = outside, indication = null, onClick = onClose)
            .safeDrawingPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val ask = session.approvals.firstOrNull()
            if (ask != null) ApprovalCard(session, ask, session.agent?.name.orEmpty()) else AssistCard(host, speech, earlier, onMore)
            val touch = remember { MutableInteractionSource() }
            val pressed by touch.collectIsPressedAsState()
            Column(
                Modifier.clickable(interactionSource = touch, indication = null) { talk() }.padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Orb(session, speech, speaker, pressed, Modifier.size(ORB), margin = 0.dp, cell = 3.dp, rest = 0.6f, frame = Palette.accent)
                VoiceStatus(session, speech, speaker, typing = false, Modifier.padding(top = 4.dp).clip(LauncherStyle.shape(8.dp)).background(Palette.background).padding(horizontal = 12.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun AssistCard(
    host: Runtime,
    speech: Speech,
    earlier: Int,
    onMore: () -> Unit,
) {
    val session = host.voice
    val trouble = session.notice ?: speech.error ?: host.speaker.problem?.let { stringResource(it) }
    val hearing = speech.text.takeIf { speech.listening && it.isNotBlank() }
    val said = session.transcript.drop(earlier)
    val text = hearing ?: session.reply.ifBlank { null } ?: answerTo(said) ?: said.lastOrNull { it.who == "you" }?.text
    if (text == null && trouble == null) return
    val shape = LauncherStyle.shape(12.dp)
    val scroll = rememberScrollState()
    LaunchedEffect(session.reply) { if (session.reply.isNotBlank()) scroll.scrollTo(scroll.maxValue) }
    Column(
        Modifier
            .padding(12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.background)
            .border(1.dp, Palette.accent, shape)
            .clickable(onClick = onMore)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (text != null) {
            Box(Modifier.heightIn(max = 280.dp).verticalScroll(scroll)) {
                BasicText(text, style = Mono.copy(color = if (hearing != null) Palette.muted else Palette.foreground, fontSize = TextSize.Body))
            }
        }
        if (trouble != null) BasicText(trouble, style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
        val agent = session.agent
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (agent != null && session.needsLogin) {
                BracketAction(stringResource(R.string.voice_log_in), Palette.accent) {
                    speech.cancel()
                    session.loggingIn()
                    host.logIn(agent)
                }
            }
            if (!speech.listening && (session.busy || host.speaker.speaking)) {
                BracketAction(stringResource(R.string.voice_stop), Palette.red) { session.stop() }
            }
            BracketAction(stringResource(R.string.home_back_to_voice), Palette.accent, onClick = onMore)
        }
    }
}

private val ORB = 168.dp

private const val AGENT_MS = 15_000L
