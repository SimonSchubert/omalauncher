package dev.omalauncher.pp.ui.voice

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omalauncher.pp.theme.Palette
import dev.omalauncher.pp.voice.Speaker
import dev.omalauncher.pp.voice.Speech
import dev.omalauncher.pp.voice.VoiceSession
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private class OrbLoops(
    val turn: State<Float>,
    val breath: State<Float>,
    val ripple: State<Float>,
    val drift: State<Float>,
)

@Composable
private fun orbLoops(): OrbLoops {
    val loop = rememberInfiniteTransition(label = "orb")
    return OrbLoops(
        loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "turn"),
        loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath"),
        loop.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "ripple"),
        loop.animateFloat(0f, 2f * PI.toFloat(), infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "drift"),
    )
}

private const val MAX_PULSES = 6

private const val PULSE_MS = 1400

private const val STEADY_BEAT_MS = 650L

private fun hue(c: Color, degrees: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[0] = (hsv[0] + degrees + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv)).copy(alpha = c.alpha)
}

@Composable
internal fun Orb(
    session: VoiceSession,
    speech: Speech?,
    speaker: Speaker,
    pressed: Boolean,
    modifier: Modifier,
    margin: Dp = 10.dp,
    cell: Dp = ORB_CELL,
    rest: Float = 0f,
    frame: Color? = null,
) {
    val listening = speech?.listening == true
    val speaking = speaker.speaking
    val waiting = session.approvals.isNotEmpty()
    val color by animateColorAsState(
        when {
            listening -> Palette.green
            waiting || speaking || session.busy -> Palette.accent
            else -> Palette.muted
        },
        tween(300),
        label = "color",
    )
    val hollow by animateFloatAsState(if (listening) 1f else 0f, tween(400), label = "hollow")
    val speakingNow by rememberUpdatedState(speaking)
    val sizeNow = {
        when {
            speech?.listening == true -> 0.84f + 0.16f * speech.level
            speakingNow -> 0.86f
            session.approvals.isNotEmpty() -> 0.8f
            session.busy -> 0.74f
            else -> 0.7f
        }
    }
    val size = remember { Animatable(sizeNow()) }
    val level = remember { Animatable(0f) }
    LaunchedEffect(session, speech) {
        launch { snapshotFlow(sizeNow).collect { launch { size.animateTo(it, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)) } } }
        snapshotFlow { if (speech?.listening == true) speech.level else 0f }
            .collect { launch { level.animateTo(it, spring(stiffness = Spring.StiffnessMediumLow)) } }
    }
    // Not every text-to-speech engine says which word it's at.
    val pulses = remember { mutableStateListOf<Animatable<Float, AnimationVector1D>>() }
    val kick = remember { Animatable(0f) }
    val beats = rememberCoroutineScope()
    LaunchedEffect(speaking) {
        if (!speaking) return@LaunchedEffect
        var last = 0L
        fun beat() {
            last = System.currentTimeMillis()
            beats.launch { kick.snapTo(1f); kick.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow)) }
            if (pulses.size >= MAX_PULSES) return
            val ring = Animatable(0f)
            pulses += ring
            beats.launch {
                try {
                    ring.animateTo(1f, tween(PULSE_MS, easing = LinearOutSlowInEasing))
                } finally {
                    pulses.remove(ring)
                }
            }
        }
        launch { snapshotFlow { speaker.words }.drop(1).collect { beat() } }
        while (true) {
            delay(200)
            if (System.currentTimeMillis() - last > STEADY_BEAT_MS) beat()
        }
    }
    val working = session.busy && !waiting
    val active = listening || speaking || session.busy || waiting
    val fill by animateFloatAsState(if (active) 1f else 0f, tween(450), label = "fill")
    val wobble by animateFloatAsState(
        when {
            listening -> 0.03f
            speaking -> 0.035f
            waiting || session.busy -> 0.02f
            else -> 0f
        },
        tween(600),
        label = "wobble",
    )
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "press")
    val loops = if (working || speaking || waiting || listening) orbLoops() else null
    val background = Palette.background
    val foreground = Palette.foreground
    val ramp = remember(color, background, foreground) { listOf(lerp(hue(color, -32f), background, 0.3f), color, lerp(hue(color, 32f), foreground, 0.35f), foreground).map { it.toArgb() } }
    val grid = remember { OrbGrid() }
    val frameBack = background.copy(alpha = 0.85f)
    val drawing =
        Modifier.drawBehind {
            val art = grid.at(this.size.width, this.size.height, margin.toPx(), cell.toPx()) ?: return@drawBehind
            val fill = max(max(fill, rest), 0.45f * press)
            val swell = if (waiting) loops?.breath?.value ?: 0f else 0f
            art.fill = fill
            art.loud = level.value
            art.wobble = wobble
            art.swell = swell
            art.glow = 0.06f + fill * (0.14f + 0.10f * swell + 0.16f * level.value + 0.14f * kick.value) + 0.10f * press
            art.drift = loops?.drift?.value ?: 0f
            art.ripple = loops?.ripple?.value ?: 0f
            art.turn = loops?.turn?.value ?: 0f
            art.hollow = hollow
            art.listening = listening
            art.working = working
            art.pulseCount = 0
            art.scale = size.value * (1f - 0.07f * press) * (1f + 0.045f * kick.value)
            for (ring in pulses) if (art.pulseCount < art.pulses.size) art.pulses[art.pulseCount++] = ring.value
            art.frame(0f)
            if (frame != null) grid.frame(this, art.sphere + (art.outer - art.sphere) * hollow + FRAME_GAP, frameBack, frame)
            grid.draw(drawContext.canvas.nativeCanvas, ramp)
        }
    Spacer(modifier.then(drawing))
}

private const val FRAME_GAP = 3.5f

private class OrbGrid {
    private var width = -1f
    private var height = -1f
    private var pixels: OrbPixels? = null
    private var art: OrbArt? = null
    private var left = 0f
    private var top = 0f
    private var pixel = 0f

    fun at(
        width: Float,
        height: Float,
        margin: Float,
        cell: Float,
    ): OrbArt? {
        if (width != this.width || height != this.height) {
            this.width = width
            this.height = height
            val inner = min(width, height) - 2 * margin
            val cols = ((inner / cell).toInt() / 2 * 2 + 1).coerceIn(MIN_COLS, MAX_COLS)
            val side = floor(inner / cols / 2) * 2
            if (inner <= 0f || side < 2f) {
                pixels = null
                art = null
            } else {
                val made = OrbArt(cols).apply { pulses = FloatArray(MAX_PULSES) }
                pixels = OrbPixels(side, listOf(made.under, made))
                art = made
                pixel = side
                left = floor((width - side * cols) / 2)
                top = floor((height - side * cols) / 2)
            }
        }
        return art
    }

    fun frame(
        scope: DrawScope,
        radius: Float,
        back: Color,
        rim: Color,
    ) {
        val cols = art?.cols ?: return
        scope.pixelRing(left, top, pixel, cols, radius.coerceAtMost(cols / 2f), back, rim)
    }

    fun draw(
        canvas: android.graphics.Canvas,
        ramp: List<Int>,
    ) {
        pixels?.draw(canvas, left, top, ramp)
    }
}

private val ORB_CELL = 6.dp

private const val MIN_COLS = 21

private const val MAX_COLS = 41
