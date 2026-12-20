package dev.omalauncher.pp.ui.voice

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.voice.Speaker
import dev.omalauncher.pp.voice.Speech
import dev.omalauncher.pp.voice.VoiceSession
import kotlin.math.abs
import kotlin.math.hypot

internal object BubbleSize {
    val SIDE = 109.dp
    val BIN = 56.dp
    const val START = 0.6f
}

internal class BubbleRoom(
    width: Int,
    height: Int,
    private val side: Int,
) {
    val left = -side * OVERHANG
    val right = width - side + side * OVERHANG
    val bottom = (height - side).coerceAtLeast(0).toFloat()

    fun edge(onRight: Boolean) = if (onRight) right else left

    fun onRight(x: Float) = x > (left + right) / 2

    fun under(
        center: Pair<Float, Float>,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = abs(center.first - center.first.coerceIn(left, right)) <= side / 2f &&
        abs(center.second - center.second.coerceIn(top, bottom)) <= side / 2f

    fun down(y: Float) = if (bottom > 0f) y.coerceIn(0f, bottom) / bottom else BubbleSize.START

    fun reaches(
        x: Float,
        y: Float,
        binX: Float,
        binY: Float,
    ) = hypot(x + side / 2f - binX, y + side / 2f - binY) < side * DROP_REACH

    private companion object {
        const val OVERHANG = 0.2f
        const val DROP_REACH = 0.5f
    }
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
