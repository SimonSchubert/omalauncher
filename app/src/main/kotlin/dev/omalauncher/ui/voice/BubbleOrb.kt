package dev.omalauncher.ui.voice

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.theme.Palette
import dev.omalauncher.voice.Speaker
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession

internal object BubbleSize {
    val SIDE = 109.dp
    val BIN = 56.dp
    const val START = 0.6f
    const val OVERHANG = 0.2f
    const val DROP_REACH = 0.5f
}

@Composable
internal fun BubbleOrb(
    session: VoiceSession,
    speech: Speech,
    speaker: Speaker,
    pressed: Boolean,
    modifier: Modifier = Modifier,
) = Orb(
    session = session,
    speech = speech,
    speaker = speaker,
    pressed = pressed,
    margin = 0.dp,
    cell = 2.dp,
    rest = 0.6f,
    frame = Palette.accent,
    modifier = modifier.size(BubbleSize.SIDE),
)
