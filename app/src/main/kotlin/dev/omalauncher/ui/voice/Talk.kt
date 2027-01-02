package dev.omalauncher.ui.voice

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.omalauncher.system.hasPermission
import dev.omalauncher.ui.rememberAskPermission
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession
import kotlinx.coroutines.delay

internal class Talk(
    private val speech: Speech,
) : () -> Unit {
    var quiet by mutableStateOf(false)
    var replying by mutableStateOf(false)
    var onStart: () -> Unit = {}
    var onTap: () -> Unit = {}

    override fun invoke() = onTap()

    fun start() {
        if (speech.listening) return
        quiet = false
        replying = false
        onStart()
    }

    fun end() {
        quiet = true
        replying = false
    }
}

@Composable
internal fun rememberTalk(
    session: VoiceSession,
    speech: Speech,
    continuous: Boolean = false,
    blocked: Boolean = false,
    speaking: Boolean = false,
): Talk {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    val talk = remember(session, speech) { Talk(speech) }

    fun listen() {
        // The reply still coming would be read aloud into the microphone.
        session.hush()
        // Android's recognizers' own end of speech cuts in at a breath.
        val after = session.sendAfter.takeIf { it > 0 } ?: QUIET_STOP_MS
        speech.start(hold = true, quietStop = after, waitStop = QUIET_STOP_MS) { heard -> if (heard.isNotBlank()) session.ask(heard) }
    }

    val askMic = rememberAskPermission(Manifest.permission.RECORD_AUDIO) { granted -> if (granted) listen() }
    talk.onStart = { listen() }
    talk.onTap = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (speech.listening) {
            talk.end()
            speech.stop()
        } else if (context.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            talk.start()
        } else {
            askMic()
        }
    }

    if (continuous) {
        LaunchedEffect(session.busy) { if (session.busy) talk.replying = true }
        LaunchedEffect(blocked, talk.quiet, talk.replying, session.busy, session.approvals.size, speaking) {
            if (blocked || talk.quiet || !talk.replying) return@LaunchedEffect
            if ((session.busy && session.approvals.isEmpty()) || speaking) return@LaunchedEffect
            if (!context.hasPermission(Manifest.permission.RECORD_AUDIO)) return@LaunchedEffect
            delay(800)
            if (!speech.listening && !speaking && (session.approvals.isNotEmpty() || !session.busy)) talk.start()
        }
    }
    return talk
}

private const val QUIET_STOP_MS = 30_000L
