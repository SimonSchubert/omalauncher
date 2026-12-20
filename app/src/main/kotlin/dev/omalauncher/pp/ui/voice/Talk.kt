package dev.omalauncher.pp.ui.voice

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.omalauncher.pp.system.hasPermission
import dev.omalauncher.pp.voice.Speech
import dev.omalauncher.pp.voice.VoiceSession

@Composable
internal fun rememberTalk(
    session: VoiceSession,
    speech: Speech,
): () -> Unit {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    fun listen() {
        // The reply still coming would be read aloud into the microphone.
        session.hush()
        // Android's recognizers' own end of speech cuts in at a breath.
        val after = session.sendAfter.takeIf { it > 0 } ?: QUIET_STOP_MS
        speech.start(hold = true, quietStop = after, waitStop = QUIET_STOP_MS) { heard -> if (heard.isNotBlank()) session.ask(heard) }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) listen() }
    return {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (speech.listening) {
            speech.stop()
        } else if (context.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            listen()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

private const val QUIET_STOP_MS = 30_000L
