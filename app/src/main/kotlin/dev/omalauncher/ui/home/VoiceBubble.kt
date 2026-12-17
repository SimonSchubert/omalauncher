package dev.omalauncher.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.voice.Orb
import dev.omalauncher.ui.voice.rememberTalk
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun VoiceBubble(
    runtime: Runtime,
    modifier: Modifier = Modifier,
) {
    val session = runtime.voice
    if (session.phase == VoiceSession.Phase.Off || !session.homeBubble) return
    val context = LocalContext.current
    val speaker = runtime.speaker
    val speech = remember { Speech(context.applicationContext) { speaker.locale } }
    LifecycleStartEffect(speech) { onStopOrDispose { speech.cancel() } }
    val talk = rememberTalk(session, speech)
    val haptics = LocalHapticFeedback.current
    var right by rememberSaveable { mutableStateOf(true) }
    var down by rememberSaveable { mutableFloatStateOf(BUBBLE_START) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = with(LocalDensity.current) { BUBBLE.roundToPx() }
        val nearX = -side * EDGE_OVERHANG
        val farX = constraints.maxWidth - side + side * EDGE_OVERHANG
        val farY = (constraints.maxHeight - side).coerceAtLeast(0).toFloat()
        val x = remember { Animatable(if (right) farX else nearX) }
        val y = remember { Animatable(down * farY) }
        LaunchedEffect(farX, farY) {
            x.snapTo(if (right) farX else nearX)
            y.snapTo(down * farY)
        }
        val scope = rememberCoroutineScope()
        val touch = remember { MutableInteractionSource() }
        val pressed by touch.collectIsPressedAsState()
        val label = stringResource(R.string.activity_voice)
        val tapLabel = stringResource(R.string.voice_tap)
        val holdLabel = stringResource(R.string.home_back_to_voice)
        var dragging by remember { mutableStateOf(false) }
        val bin = with(LocalDensity.current) { BIN.roundToPx() }
        val binX = (constraints.maxWidth - bin) / 2f
        val binY = constraints.maxHeight - side / 2f - bin / 2f
        val over by remember(binX, binY) {
            derivedStateOf {
                val dx = x.value + side / 2f - (binX + bin / 2f)
                val dy = y.value + side / 2f - (binY + bin / 2f)
                dragging && dx * dx + dy * dy < side * side * DROP_REACH * DROP_REACH
            }
        }
        LaunchedEffect(over) { if (over) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
        fun settle() {
            val drop = over
            dragging = false
            if (drop) {
                scope.launch {
                    launch { x.animateTo(binX + (bin - side) / 2f) }
                    y.animateTo(binY + (bin - side) / 2f)
                    session.end()
                }
                return
            }
            right = x.value > (nearX + farX) / 2
            down = if (farY > 0f) y.value.coerceIn(0f, farY) / farY else BUBBLE_START
            scope.launch { x.animateTo(if (right) farX else nearX, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow)) }
            scope.launch { y.animateTo(down * farY) }
        }
        if (dragging) {
            val grow by animateFloatAsState(if (over) 1.25f else 1f, label = "bin")
            Image(
                Icons.Close,
                null,
                Modifier
                    .offset { IntOffset(binX.roundToInt(), binY.roundToInt()) }
                    .size(BIN)
                    .graphicsLayer {
                        scaleX = grow
                        scaleY = grow
                    }.background(Palette.background.copy(alpha = 0.9f), CircleShape)
                    .border(1.dp, if (over) Palette.red else Palette.muted, CircleShape)
                    .padding(BIN / 4),
                colorFilter = ColorFilter.tint(if (over) Palette.red else Palette.foreground),
            )
        }
        Orb(
            session = session,
            speech = speech,
            speaker = speaker,
            pressed = pressed,
            margin = 0.dp,
            cell = 2.dp,
            rest = BUBBLE_REST,
            modifier =
                Modifier
                    .offset { IntOffset(x.value.roundToInt(), y.value.coerceIn(0f, farY).roundToInt()) }
                    .size(BUBBLE)
                    .semantics { contentDescription = label }
                    .pointerInput(farX, farY, binX, binY) {
                        detectDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = ::settle,
                            onDragCancel = ::settle,
                        ) { change, drag ->
                            change.consume()
                            scope.launch { x.snapTo((x.value + drag.x).coerceIn(nearX, farX)) }
                            scope.launch { y.snapTo((y.value + drag.y).coerceIn(0f, farY)) }
                        }
                    }.combinedClickable(
                        interactionSource = touch,
                        indication = null,
                        onClickLabel = tapLabel,
                        onLongClickLabel = holdLabel,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            runtime.backToVoice()
                        },
                    ) { if (session.typing) runtime.backToVoice() else talk() },
        )
    }
}

private val BUBBLE = 109.dp

private const val BUBBLE_START = 0.6f

private const val EDGE_OVERHANG = 0.2f

private val BIN = 56.dp

private const val DROP_REACH = 0.5f

private const val BUBBLE_REST = 0.6f
