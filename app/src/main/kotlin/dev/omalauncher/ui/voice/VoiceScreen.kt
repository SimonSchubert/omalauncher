package dev.omalauncher.ui.voice

import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max as maxDp
import androidx.compose.ui.unit.min as minDp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.ScreenAgent
import dev.omalauncher.linux.JobState
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.BelowAnchorStart
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ChoicePopup
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.JobLog
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.pick
import dev.omalauncher.voice.OwnRecognizer
import dev.omalauncher.voice.Speaker
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.VoiceSession
import dev.omalauncher.voice.VoiceSession.Phase
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceScreen(
    host: Runtime,
    opens: Int,
    shown: Boolean,
) {
    val context = LocalContext.current
    val session = host.voice
    val speaker = host.speaker
    val speech = remember { Speech(context.applicationContext) { speaker.locale } }
    LifecycleResumeEffect(Unit) {
        OwnRecognizer.keep(context, speaker.locale)
        onPauseOrDispose { OwnRecognizer.letGo() }
    }
    val haptics = LocalHapticFeedback.current
    var viewing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var tuning by remember { mutableStateOf(false) }
    var showSteps by remember { mutableStateOf(false) }
    val draft = rememberSaveable(saver = DraftSaver) { TextFieldState() }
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
    LaunchedEffect(shown, viewing) { if (!shown || viewing != null) speech.cancel() }
    LaunchedEffect(session.voiceAgents.map { it.bin }) { session.wake() }

    val talk = rememberTalk(session, speech, continuous = true, blocked = !shown || !canHear || typing || tuning || picking || viewing != null, speaking = speaker.speaking)

    LaunchedEffect(opens) {
        if (opens == 0) return@LaunchedEffect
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
            val words = speech.cancelKeepingWords()
            if (words.isNotEmpty()) {
                draft.edit {
                    if (length > 0) append(" ")
                    append(words)
                    placeCursorAtEnd()
                }
            }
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
    val linux by host.bootstrap.state.collectAsState()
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
                        autoSize = TextAutoSize.StepBased(minFontSize = TextSize.Small, maxFontSize = TextSize.Title),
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
                                    host.agents.states[agent.bin] is JobState.Working -> installingNow
                                    else -> install
                                }
                            },
                        )
                    }
                }
                if (ready && ScreenAgent.declared(context) && !ScreenAgent.on) {
                    Chip("○ " + stringResource(R.string.voice_screen), Palette.accent) { runCatching { context.startActivity(ScreenAgent.settings()) } }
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
                    Box {
                        TopIcon(Icons.Gear, stringResource(R.string.voice_voice)) {
                            // Listening while samples play would hear them.
                            speech.cancel()
                            tuning = true
                        }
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
                Missing(Modifier.weight(1f).fillMaxWidth(), stringResource(R.string.voice_no_agent), stringResource(R.string.voice_agents)) { host.pickAgents() }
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
                    if (session.busy && session.approvals.isEmpty()) StepsStrip(session, agentName, showSteps, yellow) { showSteps = !showSteps }
                    val trouble = session.notice ?: speech.error
                    val silent = if (!typing) speaker.problem?.let { stringResource(it) } else null
                    (trouble ?: silent)?.let { BasicText(it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), style = Mono.copy(color = if (trouble != null) Palette.red else Palette.muted, fontSize = TextSize.Small)) }
                    val agent = session.agent
                    if (agent != null && session.notice != null && session.needsLogin) {
                        BracketAction(stringResource(R.string.voice_log_in), Palette.accent, Modifier.padding(start = 8.dp)) {
                            speech.cancel()
                            session.loggingIn()
                            host.logIn(agent)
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
                        talk.end()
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
                                            pickPicture.pick(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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
                                val talkLabel = stringResource(R.string.permissions_mic)
                                Box(Modifier.size(44.dp).clip(LauncherStyle.shape(22.dp)).clickable { switchTyping() }.semantics { contentDescription = talkLabel }, contentAlignment = Alignment.Center) { MicIcon(Palette.accent) }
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
                            if (speech.listening || stoppable) BracketAction(stringResource(R.string.voice_stop), Palette.red, Modifier.align(Alignment.Center)) { stop() }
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
            ApprovalCard(session, a, agentName)
        }

        viewing?.let { path -> ImageViewer(path, viewed) { viewing = null } }
        if (tuning) {
            VoiceSettings(host) {
                tuning = false
                speaker.stop()
            }
        }
    }
}

@Composable
internal fun VoiceStatus(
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
    agentName: String,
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
        if (session.messageWaits) BasicText(stringResource(R.string.voice_message_waits, agentName), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
    }
}

private val CAPTION = 28.dp

private val CONVERSATION = 592.dp

@Composable
private fun TopIcon(
    icon: androidx.compose.ui.graphics.painter.Painter,
    label: String,
    onClick: () -> Unit,
) = Box(
    Modifier.size(44.dp).clip(LauncherStyle.shape(22.dp)).clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
) { Image(icon, label, Modifier.size(24.dp), colorFilter = ColorFilter.tint(Palette.muted)) }

@Composable
internal fun Chip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = BasicText(
    text,
    modifier.clip(LauncherStyle.shape(8.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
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
