package dev.omalauncher.ui.voice

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import dev.omalauncher.graphics.decodeForScreen
import java.io.File
import android.net.ConnectivityManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.max as maxDp
import androidx.compose.ui.unit.min as minDp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.R
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.linux.JobState
import dev.omalauncher.Runtime
import dev.omalauncher.voice.Parakeet
import dev.omalauncher.voice.ModelFiles
import dev.omalauncher.voice.ParakeetModel
import dev.omalauncher.voice.SupertonicModel
import dev.omalauncher.voice.Speaker
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession
import dev.omalauncher.voice.VoiceSession.Phase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.min
import dev.omalauncher.system.hasPermission
import dev.omalauncher.ui.BelowAnchorStart
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.CodeBlock
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.JobLog
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.card
import dev.omalauncher.ui.home.MicIcon
import dev.omalauncher.ui.home.VoiceIcon
import dev.omalauncher.SettingsPage

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceScreen(
    runtime: Runtime,
    opens: Int,
    shown: Boolean,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val session = runtime.voice
    val speaker = runtime.speaker
    val speech = remember { Speech(context.applicationContext) { speaker.locale } }
    LifecycleResumeEffect(Unit) {
        Parakeet.keep(context, speaker.locale)
        onPauseOrDispose { Parakeet.letGo() }
    }
    val haptics = LocalHapticFeedback.current
    var viewing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var tuning by remember { mutableStateOf(false) }
    var showSteps by remember { mutableStateOf(false) }
    val draft = rememberTextFieldState()
    var attaching by remember { mutableStateOf(false) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val typing = session.typing
    val view = LocalView.current
    val active by remember { derivedStateOf { speech.listening || speaker.speaking || session.busy || session.approvals.isNotEmpty() } }

    DisposableEffect(Unit) { onDispose { speech.cancel() } }
    DisposableEffect(view, active) {
        view.keepScreenOn = active
        onDispose { view.keepScreenOn = false }
    }
    // The phone's text-to-speech engine may have been changed meanwhile.
    LifecycleResumeEffect(Unit) {
        speaker.warmUp()
        onPauseOrDispose {}
    }
    // A recognizer may have been installed or picked meanwhile.
    val canHear = remember(shown) { speech.available }
    LaunchedEffect(shown) { if (!shown) speech.cancel() }
    LaunchedEffect(session.voiceAgents.map { it.bin }) { session.wake() }

    fun listen() {
        // The reply still coming would be read aloud into the microphone.
        session.hush()
        // Android's recognizers' own end of speech cuts in at a breath.
        val after = session.sendAfter.takeIf { it > 0 } ?: QUIET_STOP_MS
        speech.start(hold = true, quietStop = after, waitStop = QUIET_STOP_MS) { heard -> if (heard.isNotBlank()) session.ask(heard) }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) listen() }

    fun talk() {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (speech.listening) return speech.stop()
        if (context.hasPermission(Manifest.permission.RECORD_AUDIO)) listen() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(opens) {
        while (session.phase == Phase.Starting) delay(100)
        if (session.agent != null && canHear && !typing && !speech.listening) talk()
    }
    LaunchedEffect(typing, session.agent != null) { if (typing && session.agent != null) runCatching { field.requestFocus() } }

    fun send() {
        if (draft.text.isBlank() && session.attached.isEmpty()) return
        session.ask(draft.text.toString())
        draft.clearText()
    }

    // The phone's photo picker needs no permission.
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) session.attachPicture(uri) }

    fun paste() {
        val item = context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return
        val uri = item.uri
        val mime = uri?.let { runCatching { context.contentResolver.getType(it) }.getOrNull() }
        if (uri != null && mime?.startsWith("image/") == true) session.attachPicture(uri, mime) else item.coerceToText(context)?.let { session.attachText(it.toString()) }
    }

    fun switchTyping() {
        if (!typing) {
            speech.cancel()
            session.type(true)
        } else {
            session.type(false)
            focus.clearFocus()
            if (canHear) talk()
        }
    }
    LaunchedEffect(session.approvals.firstOrNull()) { if (session.approvals.isNotEmpty()) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

    val agentName = session.agent?.name ?: "agent"
    val items = {
        buildList {
            if (speech.listening && speech.text.isNotBlank()) add(VoiceSession.Entry(HEARING, speech.text))
            if (session.reply.isNotBlank()) add(VoiceSession.Entry("agent", session.reply))
            addAll(session.transcript.asReversed())
        }
    }
    val talking by remember(session, speech) {
        derivedStateOf { (speech.listening && speech.text.isNotBlank()) || session.reply.isNotBlank() || session.transcript.isNotEmpty() }
    }
    val bitmaps = remember(session) { HashMap<String, ImageBitmap>() }
    val viewed = remember(session) { HashMap<String, ImageBitmap>() }
    val installing = session.installing
    val linux by runtime.bootstrap.state.collectAsState()
    val ready = session.agent != null && installing == null && (canHear || typing)
    val yellow = Palette.named("yellow") ?: Palette.accent
    // The keyboard coming up mustn't turn a phone held upright into landscape.
    val wide = LocalWindowInfo.current.containerSize.let { it.width > it.height }

    Box(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    val options = if (linux == LinuxState.Installed) session.linked else session.voiceAgents
                    val installed = session.voiceAgents
                    val many = options.size > 1
                    val name = (installing ?: session.agent)?.name ?: stringResource(R.string.activity_voice)
                    val pickable = many && !session.busy && !speech.listening
                    BasicText(
                        if (many) "$name ▾" else name,
                        Modifier
                            .clip(LauncherStyle.shape(8.dp))
                            .clickable(enabled = pickable) { picking = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .graphicsLayer { alpha = if (pickable || !many) 1f else 0.5f },
                        style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (picking) {
                        val install = stringResource(R.string.agents_install)
                        val installingNow = stringResource(R.string.linux_job_installing) + "…"
                        ChoicePopup(
                            options = options,
                            selected = installing ?: session.agent,
                            position = BelowAnchorStart,
                            onDismiss = { picking = false },
                            onPick = {
                                speaker.stop()
                                if (it in installed) {
                                    session.switchTo(it)
                                } else {
                                    speech.cancel()
                                    session.install(it)
                                }
                            },
                            label = { it.name },
                            minWidth = 160.dp,
                            sublabel = { agent ->
                                when {
                                    agent in installed -> null
                                    runtime.agents.states[agent.bin] is JobState.Working -> installingNow
                                    else -> install
                                }
                            },
                        )
                    }
                }
                if (ready) Chip((if (session.approveAll) "● " else "○ ") + stringResource(R.string.voice_allow_all), if (session.approveAll) yellow else Palette.muted) { session.approveEverything(!session.approveAll) }
                if (ready && !session.busy) {
                    if (session.transcript.isNotEmpty()) {
                        TopIcon(Icons.Plus, stringResource(R.string.voice_new)) {
                            speaker.stop()
                            session.startOver()
                        }
                    } else if (session.canResume) {
                        Chip(stringResource(R.string.voice_resume), Palette.accent) {
                            speech.cancel()
                            session.resume()
                        }
                    }
                }
                if (ready) {
                    TopIcon(Icons.Gear, stringResource(R.string.voice_voice)) {
                        // Listening while samples play would hear them.
                        speech.cancel()
                        tuning = true
                    }
                }
            }

            if (installing != null) {
                val state = session.installState
                Column(
                    Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { VoiceIcon(Palette.muted) }
                    Column(Modifier.widthIn(max = CONVERSATION)) {
                        if (state is JobState.Working) BasicText("${stringResource(state.action)}…", style = Mono.copy(color = Palette.accent))
                        JobLog(state)
                        if (state is JobState.Failed) BracketAction(stringResource(R.string.home_retry), Palette.accent) { session.install(installing) }
                    }
                }
            } else if (!canHear && !typing && session.agent != null) {
                Missing(Modifier.weight(1f).fillMaxWidth(), stringResource(R.string.voice_no_speech), stringResource(R.string.voice_input_settings), stringResource(R.string.voice_type) to { switchTyping() }) {
                    val settings = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(settings) }.onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            } else if (session.agent == null) {
                Missing(Modifier.weight(1f).fillMaxWidth(), stringResource(R.string.voice_no_agent), stringResource(R.string.voice_agents)) { runtime.openSettings(SettingsPage.Agents) }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val most = if (typing) 96f else 250f
                    val orb = (if (wide) min(min((maxHeight - CAPTION).value * 0.8f, maxWidth.value * 0.36f), most) else min(min(maxWidth.value * 0.62f, maxHeight.value * 0.42f), most)).dp
                    val unit = orb + CAPTION
                    val list = minDp(maxWidth - if (wide) orb + 32.dp else 0.dp, CONVERSATION)
                    val left = if (wide) maxDp(16.dp, (maxWidth - orb - 16.dp - list) / 2) else 0.dp
                    val orbTop by animateDpAsState(if (talking && !wide) 0.dp else ((maxHeight - unit) / 2).coerceAtLeast(0.dp), spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "orb")
                    val orbStart by animateDpAsState(if (talking && wide) left else (maxWidth - orb) / 2, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow), label = "orbX")
                    if (talking) {
                        LazyColumn(
                            Modifier
                                .fillMaxHeight()
                                .padding(top = if (wide) 0.dp else unit)
                                .then(if (wide) Modifier.offset(x = left + orb + 16.dp) else Modifier.align(Alignment.TopCenter))
                                .width(list),
                            reverseLayout = true,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            val entries = items()
                            val newest = entries.size - session.transcript.size
                            items(entries.size, key = { i -> if (i < newest) entries[i].who else entries.size - 1 - i }) { i -> Message(entries[i], bitmaps, onErase = speech::erase) { viewing = it } }
                        }
                    }
                    val touch = remember { MutableInteractionSource() }
                    val pressed by touch.collectIsPressedAsState()
                    Column(
                        Modifier
                            .offset { IntOffset(orbStart.roundToPx(), orbTop.roundToPx()) }
                            .width(orb)
                            .clickable(interactionSource = touch, indication = null, enabled = !typing) { talk() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Orb(session = session, speech = speech, speaker = speaker, pressed = pressed, modifier = Modifier.size(orb))
                        Box(Modifier.height(CAPTION).offset(y = -orb * 0.1f), contentAlignment = Alignment.TopCenter) {
                            VoiceStatus(session, speech, speaker, typing, Modifier.wrapContentWidth(unbounded = true))
                        }
                    }
                }
            }

            if (ready) {
                Column(Modifier.fillMaxWidth().onSizeChanged { bottomHeight = it.height }) {
                    if (session.busy && session.approvals.isEmpty()) StepsStrip(session, showSteps, yellow) { showSteps = !showSteps }
                    val trouble = session.notice ?: speech.error
                    val silent = if (!typing) speaker.problem else null
                    (trouble ?: silent)?.let { BasicText(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), style = Mono.copy(color = if (trouble != null) Palette.red else Palette.muted, fontSize = TextSize.Small)) }
                    val agent = session.agent
                    if (agent != null && session.notice != null && session.needsLogin) {
                        BracketAction(stringResource(R.string.voice_log_in), Palette.accent, Modifier.padding(start = 8.dp)) {
                            speech.cancel()
                            session.loggingIn()
                            runtime.terminal(agent.command, agent.name, agent)
                        }
                    }

                    if (session.attached.isNotEmpty() || session.attaching > 0) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (a in session.attached) Attached(a, bitmaps, onOpen = { viewing = it }) { session.detach(a) }
                            repeat(session.attaching) { Box(Modifier.size(ATTACHED).clip(LauncherStyle.shape(10.dp)).background(Palette.surface)) }
                        }
                    }

                    val stoppable = session.busy || (!typing && speaker.speaking)
                    fun stop() {
                        speech.cancel()
                        session.stop()
                    }

                    @Composable
                    fun AttachButton(modifier: Modifier = Modifier) =
                        Box(modifier) {
                            Box(Modifier.size(44.dp).clip(LauncherStyle.shape(22.dp)).clickable { attaching = true }, contentAlignment = Alignment.Center) {
                                Image(Icons.Attach, stringResource(R.string.voice_attach), Modifier.size(22.dp), colorFilter = ColorFilter.tint(Palette.accent))
                            }
                            if (attaching) {
                                val hasClip = remember { context.getSystemService(ClipboardManager::class.java)?.hasPrimaryClip() == true }
                                val picture = stringResource(R.string.voice_attach_picture)
                                val pasteLabel = stringResource(R.string.voice_attach_paste)
                                ChoicePopup(
                                    options = listOfNotNull(picture, pasteLabel.takeIf { hasClip }),
                                    selected = null,
                                    position = BelowAnchorStart,
                                    onDismiss = { attaching = false },
                                    onPick = {
                                        if (it == picture) {
                                            pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        } else {
                                            paste()
                                        }
                                    },
                                    label = { it },
                                    minWidth = 140.dp,
                                )
                            }
                        }
                    if (typing) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (canHear) {
                                Box(Modifier.size(44.dp).clip(LauncherStyle.shape(22.dp)).clickable { switchTyping() }, contentAlignment = Alignment.Center) { MicIcon(Palette.accent) }
                            }
                            AttachButton()
                            val style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item)
                            BasicTextField(
                                state = draft,
                                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                                textStyle = style,
                                cursorBrush = SolidColor(Palette.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                onKeyboardAction = { send() },
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .focusRequester(field)
                                        .contentReceiver { content ->
                                            if (!content.hasMediaType(MediaType.Image)) return@contentReceiver content
                                            val description = content.clipEntry.clipData.description
                                            val mime = (0 until description.mimeTypeCount).map(description::getMimeType).firstOrNull { it.startsWith("image/") }
                                            content.consume { item ->
                                                val uri = item.uri ?: return@consume false
                                                session.attachPicture(uri, mime, keep = content)
                                                true
                                            }
                                        }
                                        .onPreviewKeyEvent {
                                            if (it.key != Key.Enter || it.isShiftPressed) return@onPreviewKeyEvent false
                                            if (it.type == KeyEventType.KeyDown) send()
                                            true
                                        }
                                        .clip(LauncherStyle.shape(20.dp))
                                        .background(Palette.surface)
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                decorator = { inner ->
                                    Box {
                                        if (draft.text.isEmpty()) BasicText(session.approvals.firstOrNull().let { if (it == null) stringResource(R.string.voice_message, agentName) else if (it.choices != null) stringResource(R.string.voice_your_answer) else stringResource(R.string.voice_answer_hint) }, style = style.copy(color = Palette.muted))
                                        inner()
                                    }
                                },
                            )
                            val empty = draft.text.isBlank() && session.attached.isEmpty()
                            if (empty && stoppable) BracketAction(stringResource(R.string.voice_stop), Palette.red) { stop() } else BracketAction(stringResource(R.string.voice_send), if (empty) Palette.muted else Palette.accent) { send() }
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp)) {
                            AttachButton(Modifier.align(Alignment.CenterStart))
                            if (!speech.listening && stoppable) BracketAction(stringResource(R.string.voice_stop), Palette.red, Modifier.align(Alignment.Center)) { stop() }
                            Chip(stringResource(R.string.voice_type), Palette.accent, Modifier.align(Alignment.CenterEnd)) { switchTyping() }
                        }
                    }
                }
            }
        }

        val ask = session.approvals.firstOrNull()
        val above = if (ready) with(LocalDensity.current) { bottomHeight.toDp() } else 0.dp
        AnimatedVisibility(ask != null, Modifier.align(Alignment.BottomCenter).padding(bottom = above).widthIn(max = 560.dp), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val a = ask ?: return@AnimatedVisibility
            val choices = a.choices
            if (choices != null) {
                Column(Modifier.padding(12.dp).card(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText(stringResource(R.string.voice_asks, agentName), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                    Box(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                        BasicText(a.label, style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
                    }
                    for (choice in choices) Row { Answer(choice, Palette.accent) { session.ask(choice) } }
                    Row { Answer(stringResource(R.string.voice_skip), Palette.muted) { session.reply(a.id, null) } }
                    BasicText(stringResource(if (typing) R.string.voice_or_type_answer else R.string.voice_or_say_answer), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                }
                return@AnimatedVisibility
            }
            Column(Modifier.padding(12.dp).card(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val showDetail = a.detail.isNotEmpty() && a.detail != a.label
                val what =
                    if (showDetail && a.act.verb == dev.omalauncher.voice.Act.Verb.Run && a.act.what.isNotEmpty() && a.detail.startsWith(a.act.what)) {
                        stringResource(R.string.voice_do_command)
                    } else {
                        a.said
                    }
                BasicText(stringResource(R.string.voice_wants, agentName, what), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
                if (showDetail) Box(Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState())) { CodeBlock(a.detail) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Answer(stringResource(R.string.voice_allow), Palette.green, filled = true) { session.answer(a.id, true) }
                    Answer(stringResource(R.string.voice_always), Palette.accent) { session.answer(a.id, true, always = true) }
                    Answer(stringResource(R.string.voice_deny), Palette.red) { session.answer(a.id, false) }
                }
                BasicText(stringResource(if (typing) R.string.voice_or_type else R.string.voice_or_say), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
            }
        }

        viewing?.let { path -> ImageViewer(path, viewed) { viewing = null } }
        if (tuning) {
            VoiceSettings(session, speaker) {
                tuning = false
                speaker.stop()
            }
        }
    }
}

@Composable
private fun VoiceStatus(
    session: VoiceSession,
    speech: Speech,
    speaker: Speaker,
    typing: Boolean,
    modifier: Modifier,
) {
    val busy = session.busy
    val now by produceState(System.currentTimeMillis(), busy) {
        while (busy) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsed = if (session.busy && session.since > 0) ((now - session.since) / 1000).let { "%d:%02d".format(it / 60, it % 60) } else ""
    val status =
        when {
            speech.listening && speech.preparing -> stringResource(R.string.voice_listening_preparing)
            speech.listening -> stringResource(if (session.busy) R.string.voice_listening_working else R.string.voice_listening)
            session.phase == Phase.Starting -> stringResource(R.string.voice_starting)
            session.approvals.isNotEmpty() -> stringResource(if (session.approvals.first().choices != null) R.string.voice_needs_answer else R.string.voice_needs_ok, elapsed)
            session.busy -> stringResource(R.string.voice_working, elapsed)
            typing -> ""
            speaker.speaking -> stringResource(R.string.voice_tap_over)
            else -> stringResource(R.string.voice_tap)
        }
    BasicText(status, modifier, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center), maxLines = 1, softWrap = false)
}

@Composable
private fun StepsStrip(
    session: VoiceSession,
    showSteps: Boolean,
    yellow: Color,
    onToggle: () -> Unit,
) {
    val steps = session.steps
    Column(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (showSteps) {
            for (s in steps.dropLast(1).takeLast(6)) BasicText("  " + s.trim(), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("● ", style = Mono.copy(color = yellow))
            BasicText(steps.lastOrNull()?.trim() ?: stringResource(R.string.voice_thinking), Modifier.weight(1f), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (steps.size > 1) BasicText(pluralStringResource(R.plurals.voice_steps, steps.size, steps.size), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
        }
    }
}

@Composable
private fun VoiceSettings(
    session: VoiceSession,
    speaker: Speaker,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    var returns by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        speaker.warmUp()
        returns++
        onPauseOrDispose {}
    }
    // The engine can't say what it has before it's up.
    val ready = speaker.ready
    val language = session.language
    val launcher = configuration.locales[0]
    val shown = language ?: launcher.language
    val supertonicOn = SupertonicModel.files.changes.let { SupertonicModel.files.used(context) }
    val bySupertonic = supertonicOn && speaker.supertonic(shown)
    val engineLanguages by produceState(emptyList<String>(), ready, returns, supertonicOn) { value = speaker.languages() }
    val languages =
        remember(engineLanguages) {
            (engineLanguages + AppLanguage.supported.map { Locale.forLanguageTag(it).language })
                .distinct()
                .sortedBy { AppLanguage.name(it).lowercase(launcher) }
        }
    val voices by key(shown) { produceState(emptyList<android.speech.tts.Voice>(), ready, returns) { value = speaker.voices(shown) } }
    val locale = speaker.locale
    val reads by key(locale) { produceState(true, ready, returns, supertonicOn) { value = speaker.reads(locale) } }

    fun sample() {
        val locale = speaker.locale
        val text = AppLanguage.stringIn(context, locale, R.string.voice_sample) ?: AppLanguage.name(locale.toLanguageTag())
        speaker.stop()
        speaker.speak(text)
    }

    fun use(
        language: String? = session.language,
        voice: String? = session.voice,
        rate: Float = session.rate,
    ) {
        session.useVoice(language, voice, rate)
        sample()
    }

    DialogFrame(onDismiss) {
        BasicText(stringResource(R.string.voice_voice), style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title))

        var pickLanguage by remember { mutableStateOf(false) }
        Setting(stringResource(R.string.voice_language)) {
            Box {
                Pick(if (language == null) stringResource(R.string.voice_language_launcher, AppLanguage.name(launcher.language)) else AppLanguage.name(language)) { pickLanguage = true }
                if (pickLanguage) {
                    ChoicePopup(
                        options = listOf<String?>(null) + languages,
                        selected = language,
                        position = BelowAnchorStart,
                        onDismiss = { pickLanguage = false },
                        onPick = { use(language = it, voice = null) },
                        label = { it?.let(AppLanguage::name) ?: resources.getString(R.string.voice_language_launcher, AppLanguage.name(launcher.language)) },
                    )
                }
            }
        }

        Recognition(speaker.locale)

        Setting(stringResource(R.string.voice_send_after)) {
            Row {
                for (ms in VoiceSession.SEND_AFTER) {
                    val label = if (ms == 0L) stringResource(R.string.voice_send_after_off) else stringResource(R.string.voice_seconds, (ms / 1000).toInt())
                    Chip(label, if (ms == session.sendAfter) Palette.accent else Palette.muted) { session.useSendAfter(ms) }
                }
            }
        }

        Reading(shown)

        if (bySupertonic) {
            SupertonicVoice(session.voice) { use(voice = it) }
        } else if (voices.isNotEmpty()) {
            var pickVoice by remember { mutableStateOf(false) }
            // The engine's names (de-de-x-deb-local) say nothing to most. A voice and its online twin
            // (de-de-x-deb-network) share the number.
            val labels =
                remember(voices) {
                    val numbers = HashMap<String, Int>()
                    val count = HashMap<String, Int>()
                    voices.associate { v ->
                        val region = v.locale.getDisplayCountry(launcher).ifEmpty { AppLanguage.name(v.locale.language) }
                        val twin = region + "|" + v.name.substringAfter("-x-", v.name).substringBeforeLast('-')
                        val n = numbers.getOrPut(twin) { (count[region] ?: 0).plus(1).also { count[region] = it } }
                        v.name to (if (v.isNetworkConnectionRequired) "$region $n · ${resources.getString(R.string.voice_online)}" else "$region $n")
                    }
                }
            val current = voices.firstOrNull { it.name == session.voice }
            // A stand-in like Google's "de-DE-language" is left out of the engine's list.
            val chosen by produceState<String?>(null, voices, current, session.language) {
                value = if (current != null) null else speaker.current()?.let { v -> labels[v.name] ?: v.locale.getDisplayCountry(launcher).ifEmpty { null } }
            }
            val default = chosen?.let { stringResource(R.string.voice_default_named, it) } ?: stringResource(R.string.voice_default)
            Setting(stringResource(R.string.voice_voice)) {
                Box {
                    Pick(current?.let { labels[it.name] } ?: default) { pickVoice = true }
                    if (pickVoice) {
                        ChoicePopup(
                            options = listOf<android.speech.tts.Voice?>(null) + voices,
                            selected = current,
                            position = BelowAnchorStart,
                            onDismiss = { pickVoice = false },
                            onPick = { use(voice = it?.name) },
                            label = { v -> v?.let { labels[it.name] } ?: default },
                            sublabel = { v -> v?.name.orEmpty() },
                        )
                    }
                }
            }
        }

        Setting(stringResource(R.string.voice_speed)) {
            Row {
                for (r in RATES) {
                    Chip("${r.toString().removeSuffix(".0")}×", if (r == session.rate) Palette.accent else Palette.muted) { use(rate = r) }
                }
            }
        }

        if (!reads) {
            BasicText(stringResource(R.string.voice_no_voice, AppLanguage.name(speaker.locale.language)), style = Mono.copy(color = Palette.red, fontSize = TextSize.Small))
        }
        BracketAction(stringResource(R.string.voice_tts_settings), Palette.accent) {
            val settings = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(settings) }.onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

@Composable
private fun Recognition(locale: Locale) {
    val context = LocalContext.current
    val model = ParakeetModel
    val size = model.files.size(context, model.files.size)
    OnDevice(
        name = stringResource(R.string.voice_recognition),
        files = model.files,
        phone = stringResource(R.string.voice_recognition_phone),
        own = stringResource(R.string.voice_recognition_parakeet),
        about = stringResource(R.string.voice_parakeet_about, size),
        delete = stringResource(R.string.voice_parakeet_delete, size),
        unknown = if (!model.speaks(locale)) stringResource(R.string.voice_parakeet_language, AppLanguage.name(locale.language)) else null,
    )
}

@Composable
private fun Reading(language: String) {
    val context = LocalContext.current
    val model = SupertonicModel
    val size = model.files.size(context, model.files.size)
    OnDevice(
        name = stringResource(R.string.voice_reading),
        files = model.files,
        phone = stringResource(R.string.voice_reading_phone),
        own = stringResource(R.string.voice_reading_supertonic),
        about = stringResource(R.string.voice_supertonic_about, size),
        delete = stringResource(R.string.voice_supertonic_delete, size),
        unknown = if (!model.speaks(AppLanguage.short(language))) stringResource(R.string.voice_supertonic_language, AppLanguage.name(language)) else null,
    )
}

@Composable
private fun OnDevice(
    name: String,
    files: ModelFiles,
    phone: String,
    own: String,
    about: String,
    delete: String,
    unknown: String?,
) {
    val context = LocalContext.current
    val downloaded = remember(files.changes) { files.downloaded(context) }
    val on = files.on(context)
    Setting(name) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (downloaded) {
                var picking by remember { mutableStateOf(false) }
                Box {
                    Pick(if (on) own else phone) { picking = true }
                    if (picking) {
                        ChoicePopup(
                            options = listOf(true, false),
                            selected = on,
                            position = BelowAnchorStart,
                            onDismiss = { picking = false },
                            onPick = { files.setOn(context, it) },
                            label = { if (it) own else phone },
                        )
                    }
                }
                if (on && unknown != null) Note(unknown, Palette.muted)
                BracketAction(delete, Palette.muted) { files.delete(context) }
            } else {
                BasicText(phone, Modifier.padding(vertical = 6.dp), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item))
                Note(about, Palette.muted)
                if (files.downloading) {
                    val fraction = (files.done.toFloat() / files.size).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(LauncherStyle.shape(2.dp)).background(Palette.muted.copy(alpha = 0.25f))) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Palette.accent))
                    }
                    Note(
                        if (files.checking) stringResource(R.string.voice_parakeet_checking) else stringResource(R.string.voice_parakeet_progress, files.size(context, files.done), files.size(context, files.size)),
                        Palette.muted,
                    )
                    BracketAction(stringResource(R.string.voice_parakeet_cancel), Palette.muted) { files.cancel() }
                } else {
                    files.error?.let { Note(stringResource(R.string.voice_parakeet_failed, it), Palette.red) }
                    val metered = remember { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true }
                    if (metered) Note(stringResource(R.string.voice_parakeet_mobile_data), Palette.named("yellow") ?: Palette.accent)
                    BracketAction(stringResource(R.string.voice_parakeet_download), Palette.accent) { files.download(context) }
                }
            }
        }
    }
}

@Composable
private fun SupertonicVoice(
    picked: String?,
    onPick: (String?) -> Unit,
) {
    val resources = LocalResources.current
    fun label(sid: Int) =
        if (sid < SupertonicModel.FEMALE) {
            resources.getString(R.string.voice_female, sid + 1)
        } else {
            resources.getString(R.string.voice_male, sid - SupertonicModel.FEMALE + 1)
        }
    val current = SupertonicModel.sid(picked)
    val default = stringResource(R.string.voice_default_named, label(0))
    var picking by remember { mutableStateOf(false) }
    Setting(stringResource(R.string.voice_voice)) {
        Box {
            Pick(current?.let(::label) ?: default) { picking = true }
            if (picking) {
                ChoicePopup(
                    options = listOf<Int?>(null) + (0 until SupertonicModel.VOICES),
                    selected = current,
                    position = BelowAnchorStart,
                    onDismiss = { picking = false },
                    onPick = { onPick(it?.let(SupertonicModel::voiceName)) },
                    label = { it?.let(::label) ?: default },
                )
            }
        }
    }
}

@Composable
private fun Note(
    text: String,
    color: Color,
) = BasicText(text, style = Mono.copy(color = color, fontSize = TextSize.Small))

/** 1 is the engine's normal speed. */
private val RATES = listOf(0.8f, 1f, 1.25f, 1.5f)

@Composable
private fun Setting(
    name: String,
    value: @Composable () -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    value()
}

@Composable
private fun Pick(
    text: String,
    onClick: () -> Unit,
) = BasicText(
    "$text ▾",
    Modifier.clip(LauncherStyle.shape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item),
)

private const val QUIET_STOP_MS = 30_000L

private val CAPTION = 28.dp

private val CONVERSATION = 592.dp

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

private const val HEARING = "hearing"

@Composable
private fun Hearing(
    text: String,
    onErase: () -> Unit,
) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
    val shape = LauncherStyle.shape(14.dp)
    val line = Palette.accent.copy(alpha = 0.7f)
    Row(
        Modifier
            .widthIn(max = 300.dp)
            .drawBehind {
                val outline = shape.createOutline(size, layoutDirection, this)
                val dash = 5.dp.toPx()
                drawOutline(outline, line, style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f))))
            }.padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text,
            Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
            style = Mono.copy(color = Palette.foreground.copy(alpha = 0.8f)),
        )
        Box(Modifier.size(40.dp).clip(LauncherStyle.shape(20.dp)).clickable(onClick = onErase), contentAlignment = Alignment.Center) {
            Image(Icons.Close, stringResource(R.string.voice_erase), Modifier.size(18.dp), colorFilter = ColorFilter.tint(Palette.muted))
        }
    }
}

@Composable
private fun Message(
    e: VoiceSession.Entry,
    bitmaps: MutableMap<String, ImageBitmap>,
    onErase: () -> Unit,
    onImage: (String) -> Unit,
) {
    when (e.who) {
        HEARING -> Hearing(e.text, onErase)
        "you" ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                SelectionContainer {
                    BasicText(
                        e.text,
                        Modifier.widthIn(max = 300.dp).clip(LauncherStyle.shape(14.dp)).background(Palette.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                        style = Mono.copy(color = Palette.foreground),
                    )
                }
            }
        "note" -> SelectionContainer { BasicText("· " + e.text, Modifier.fillMaxWidth(), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)) }
        "you-image" -> {
            val file = e.text.substringBefore('|')
            val bitmap = rememberBitmap(file, 600, bitmaps)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.widthIn(max = 220.dp).heightIn(max = 220.dp).clip(LauncherStyle.shape(14.dp)).background(Palette.surface).clickable { onImage(file) }) {
                    bitmap?.let { Image(it, null, Modifier.heightIn(max = 220.dp), contentScale = ContentScale.Fit) } ?: Spacer(Modifier.size(120.dp))
                }
            }
        }
        "image" -> {
            val file = e.text.substringBefore('|')
            val name = e.text.substringAfterLast('|').substringAfterLast('/')
            val bitmap = rememberBitmap(file, 600, bitmaps)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(LauncherStyle.shape(10.dp)).background(Palette.surface).clickable { onImage(file) }) {
                    bitmap?.let { Image(it, name, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Fit) }
                        ?: Spacer(Modifier.height(120.dp))
                }
                SelectionContainer { BasicText(name, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)) }
            }
        }
        else -> SelectionContainer { BasicText(e.text.ifBlank { "…" }, Modifier.fillMaxWidth(), style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item)) }
    }
}

@Composable
private fun Attached(
    a: VoiceSession.Attachment,
    bitmaps: MutableMap<String, ImageBitmap>,
    onOpen: (String) -> Unit,
    onRemove: () -> Unit,
) = Box(Modifier.height(ATTACHED)) {
    val shape = LauncherStyle.shape(10.dp)
    when (a) {
        is VoiceSession.Attachment.Picture -> {
            val bitmap = rememberBitmap(a.file.path, 200, bitmaps)
            Box(Modifier.size(ATTACHED).clip(shape).background(Palette.surface).clickable { onOpen(a.file.path) }) {
                bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
        is VoiceSession.Attachment.Pasted ->
            BasicText(
                a.text,
                Modifier.width(160.dp).fillMaxHeight().clip(shape).background(Palette.surface).padding(start = 8.dp, end = 22.dp, top = 6.dp, bottom = 6.dp),
                style = Mono.copy(color = Palette.foreground.copy(alpha = 0.8f), fontSize = TextSize.Small),
                overflow = TextOverflow.Ellipsis,
            )
    }
    Box(
        Modifier.align(Alignment.TopEnd).size(24.dp).clip(LauncherStyle.shape(12.dp)).clickable(onClick = onRemove).padding(3.dp).clip(LauncherStyle.shape(9.dp)).background(Palette.background.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center,
    ) { Image(Icons.Close, stringResource(R.string.voice_detach), Modifier.size(14.dp), colorFilter = ColorFilter.tint(Palette.foreground)) }
}

private val ATTACHED = 56.dp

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

private const val BLOB_POINTS = 96
private val blobAngle = FloatArray(BLOB_POINTS) { it * 2f * PI.toFloat() / BLOB_POINTS }
private val blobCos = FloatArray(BLOB_POINTS) { cos(blobAngle[it]) }
private val blobSin = FloatArray(BLOB_POINTS) { sin(blobAngle[it]) }

private fun Path.blob(c: Offset, r: Float, a: Float, k1: Int, p1: Float, k2: Int, p2: Float) {
    reset()
    for (i in 0 until BLOB_POINTS) {
        val t = blobAngle[i]
        val d = r * (1f + a * (0.6f * sin(k1 * t + p1) + 0.4f * sin(k2 * t - p2)))
        val x = c.x + d * blobCos[i]
        val y = c.y + d * blobSin[i]
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun Orb(
    session: VoiceSession,
    speech: Speech,
    speaker: Speaker,
    pressed: Boolean,
    modifier: Modifier,
) {
    val speaking = speaker.speaking
    val waiting = session.approvals.isNotEmpty()
    val accent = Palette.accent
    val color by animateColorAsState(if (speech.listening || waiting || speaking || session.busy) accent else Palette.muted, tween(300), label = "color")
    val speakingNow by rememberUpdatedState(speaking)
    val sizeNow = {
        when {
            speech.listening -> 0.84f + 0.16f * speech.level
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
        snapshotFlow { if (speech.listening) speech.level else 0f }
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
    val active = speech.listening || speaking || session.busy || waiting
    val fill by animateFloatAsState(if (active) 1f else 0f, tween(450), label = "fill")
    val wobble by animateFloatAsState(
        when {
            speech.listening -> 0.03f
            speaking -> 0.035f
            waiting || session.busy -> 0.02f
            else -> 0f
        },
        tween(600),
        label = "wobble",
    )
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium), label = "press")
    val loops = if (working || speaking || waiting || speech.listening) orbLoops() else null
    val shape = remember { Path() }
    val warm = remember(color) { hue(color, -32f) }
    val cool = remember(color) { hue(color, 32f) }
    val drawing =
        Modifier.drawWithCache {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val r = min(this.size.width, this.size.height) / 2 - 10.dp.toPx()
            // A radial gradient of radius ≤ 0 throws.
            if (r <= 0f) return@drawWithCache onDrawBehind {}
            val brushes = OrbBrushes(color, warm, cool, accent, c, r)
            onDrawBehind {
                val loud = level.value
                val turn = loops?.turn?.value ?: 0f
                val breath = loops?.breath?.value ?: 0f
                val ripple = loops?.ripple?.value ?: 0f
                val drift = loops?.drift?.value ?: 0f
                val fill = max(fill, 0.45f * press)
                val swell = if (waiting) breath else 0f
                val core = r * 0.72f * (1f + 0.035f * swell)
                val glow = 0.06f + fill * (0.14f + 0.10f * swell + 0.16f * loud + 0.14f * kick.value) + 0.10f * press
                drawCircle(brushes.glow, r, c, alpha = glow)
                if (speech.listening) {
                    for (k in 0..1) {
                        val p = (ripple + k * 0.5f) % 1f
                        val a = 6.75f * p * p * (1f - p) * (0.25f + 0.55f * loud)
                        drawCircle(color.copy(alpha = a), r - (r - core) * p, c, style = Stroke(1.5.dp.toPx()))
                    }
                }
                for (ring in pulses) {
                    val p = ring.value
                    drawCircle(color.copy(alpha = 0.6f * (1f - p) * (1f - p)), core + (r - core) * p, c, style = Stroke((2.5f - 1.5f * p).dp.toPx()))
                }
                val body = brushes.at(core)
                if (fill > 0f) {
                    val a = wobble + 0.04f * loud
                    shape.blob(c, core * (1f + 0.6f * a), a * 1.4f, 2, drift * 2f, 3, drift)
                    drawPath(shape, body.warmBlob, alpha = 0.55f * fill)
                    shape.blob(c, core * (1f + 0.4f * a), a * 1.4f, 3, -drift, 2, drift * 3f)
                    drawPath(shape, body.coolBlob, alpha = 0.55f * fill)
                    shape.blob(c, core, a, 3, drift * 2f, 5, drift)
                    drawPath(shape, body.surface, alpha = fill)
                    // A clip to a path isn't anti-aliased on every GPU.
                    drawPath(shape, body.spot, alpha = fill)
                    drawPath(shape, Color.White.copy(alpha = 0.14f), alpha = fill, style = Stroke(1.dp.toPx()))
                }
                if (fill < 1f) {
                    drawCircle(color.copy(alpha = 0.05f * (1f - fill)), core, c)
                    drawCircle(body.rim, core, c, alpha = 1f - fill, style = Stroke(1.5.dp.toPx()))
                }
                if (working) {
                    val ring = r * 0.9f
                    rotate(turn, c) {
                        drawArc(
                            brushes.sweep,
                            15f, 255f, false, Offset(c.x - ring, c.y - ring), Size(ring * 2, ring * 2),
                            style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
        }
    Spacer(modifier.graphicsLayer { (size.value * (1f - 0.07f * press) * (1f + 0.045f * kick.value)).let { scaleX = it; scaleY = it } }.then(drawing))
}

private class OrbBrushes(
    private val color: Color,
    private val warm: Color,
    private val cool: Color,
    accent: Color,
    private val c: Offset,
    r: Float,
) {
    val glow = Brush.radialGradient(0f to color.copy(alpha = 1f), 0.5f to lerp(color, cool, 0.5f).copy(alpha = 1f), 1f to Color.Transparent, center = c, radius = r)
    val sweep = Brush.sweepGradient(0f to accent.copy(alpha = 0f), 0.04f to accent.copy(alpha = 0f), 0.72f to accent, 0.75f to accent, center = c)
    private var core = Float.NaN
    lateinit var warmBlob: Brush
        private set
    lateinit var coolBlob: Brush
        private set
    lateinit var surface: Brush
        private set
    lateinit var spot: Brush
        private set
    lateinit var rim: Brush
        private set

    fun at(core: Float): OrbBrushes {
        if (core == this.core) return this
        this.core = core
        warmBlob = Brush.radialGradient(listOf(warm, warm.copy(alpha = 0f)), c, core * 1.15f)
        coolBlob = Brush.radialGradient(listOf(cool, cool.copy(alpha = 0f)), c, core * 1.15f)
        surface =
            Brush.linearGradient(
                listOf(lerp(warm, Color.White, 0.3f), color, lerp(cool, Color.Black, 0.25f)),
                Offset(c.x - core * 0.7f, c.y - core), Offset(c.x + core * 0.7f, c.y + core),
            )
        spot = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0f)), Offset(c.x - core * 0.3f, c.y - core * 0.45f), core * 0.9f)
        rim = Brush.linearGradient(listOf(lerp(color, Color.White, 0.25f), color.copy(alpha = 0.45f)), Offset(c.x, c.y - core), Offset(c.x, c.y + core))
        return this
    }
}

@Composable
private fun ImageViewer(
    path: String,
    last: MutableMap<String, ImageBitmap>,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState(last[path], path) {
        if (value != null) return@produceState
        value =
            withContext(Dispatchers.IO) { runCatching { decodeForScreen(File(path), context)?.asImageBitmap() }.getOrNull() }
                ?.also {
                    last.clear()
                    last[path] = it
                }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.background)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .pointerInput(Unit) {
                detectTransformGestures { _, move, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    pan = if (scale == 1f) Offset.Zero else pan + move
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let {
            Image(it, null, Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y }, contentScale = ContentScale.Fit)
        }
        BasicText(stringResource(R.string.voice_tap_close), Modifier.align(Alignment.BottomCenter).padding(16.dp), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), )
    }
}

@Composable
private fun rememberBitmap(
    path: String,
    maxSide: Int,
    cache: MutableMap<String, ImageBitmap>? = null,
): ImageBitmap? {
    val key = "$maxSide:$path"
    cache?.get(key)?.let { return it }
    val decoded by produceState<Pair<String, ImageBitmap?>?>(null, path) {
        value = path to
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }.getOrNull()
            }.also { if (it != null) cache?.put(key, it) }
    }
    return decoded?.takeIf { it.first == path }?.second
}

@Composable
private fun TopIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) = Box(
    Modifier.size(44.dp).clip(LauncherStyle.shape(22.dp)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
) { Image(icon, label, Modifier.size(24.dp), colorFilter = ColorFilter.tint(Palette.muted)) }

@Composable
private fun Chip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = BasicText(
    text,
    modifier.clip(LauncherStyle.shape(8.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f },
    style = Mono.copy(color = color, fontSize = TextSize.Small, textAlign = TextAlign.Center),
)

@Composable
private fun Missing(
    modifier: Modifier,
    text: String,
    action: String,
    instead: Pair<String, () -> Unit>? = null,
    onAction: () -> Unit,
) = Column(modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { VoiceIcon(Palette.muted) }
    BasicText(
        text,
        Modifier.widthIn(max = 420.dp),
        style = Mono.copy(color = Palette.foreground, textAlign = TextAlign.Center),
    )
    Row {
        BracketAction(action, Palette.accent, onClick = onAction)
        instead?.let { (label, go) -> BracketAction(label, Palette.muted, onClick = go) }
    }
}
