package dev.omalauncher.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import androidx.compose.foundation.gestures.detectTapGestures
import dev.omalauncher.ui.EdgeGap
import dev.omalauncher.ui.HomeGap
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.tile

enum class PromptRequest { Type, Release }

val PromptBarHeight = 48.dp

@Composable
internal fun PromptBar(
    runtime: Runtime,
    state: LauncherState,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val text = state.query
    var focused by remember { mutableStateOf(false) }
    val panelShown by remember(state) { derivedStateOf { state.drawer.value > 0.01f } }
    fun drawer() = if (panelShown) runtime.widgets.drawerPanel()?.let { runtime.widgets.panelInstance(it)?.second } else null

    fun submit() {
        if (drawer()?.submit(text) == true) state.query = ""
    }

    fun drawerKey(key: String) = drawer()?.key(key) == true

    LaunchedEffect(state.promptRequest) {
        when (state.promptRequest) {
            PromptRequest.Type -> {
                focus.requestFocus()
                keyboard?.show()
            }
            PromptRequest.Release -> {
                focusManager.clearFocus()
                keyboard?.hide()
            }
            null -> {}
        }
        state.promptRequest = null
    }
    LaunchedEffect(panelShown) {
        // Focusing the field can raise the soft keyboard.
        if (panelShown) {
            focus.requestFocus()
            if (runtime.widgets.drawerPanel()?.let { runtime.widgets.panelInstance(it) }?.second?.program?.keyboard != false) keyboard?.show() else keyboard?.hide()
        } else if (!panelShown && focused) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }
    var frame by remember { mutableIntStateOf(0) }
    val gap = with(LocalDensity.current) { HomeGap.roundToPx() }
    val edge = with(LocalDensity.current) { EdgeGap.roundToPx() }
    LaunchedEffect(frame, panelShown, gap, edge) { if (frame > 0 && !panelShown) state.barHeight = frame + gap + edge }
    Column(
        modifier
            .fillMaxWidth()
            // Compose's focus search passes over home's tiles from the bar: the pages span the whole screen, under the bar too.
            .focusProperties { if (!panelShown && !(LauncherStyle.recentApps && recentApps(runtime, 1).isNotEmpty())) up = state.homeEntry }
            .pointerInput(Unit) {
                detectTapGestures {
                    focus.requestFocus()
                    keyboard?.show()
                }
            }.padding(start = EdgeGap, top = HomeGap, end = EdgeGap, bottom = EdgeGap),
    ) {
        Box(Modifier.onSizeChanged { frame = it.height }) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = PromptBarHeight)
                    .tile(focused)
                    .padding(start = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { state.query = it },
                    maxLines = 5,
                    textStyle = Mono.copy(fontSize = TextSize.Item, color = Palette.foreground),
                    cursorBrush = SolidColor(Palette.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier =
                        Modifier
                            .weight(1f)
                            .focusRequester(focus)
                            .onFocusChanged {
                                focused = it.isFocused
                                if (it.isFocused && !panelShown) state.open()
                            }
                            // The soft keyboard would otherwise keep Esc to itself.
                            .onInterceptKeyBeforeSoftKeyboard { e ->
                                if (e.key != Key.Escape || !panelShown) return@onInterceptKeyBeforeSoftKeyboard false
                                if (e.type == KeyEventType.KeyUp) {
                                    focusManager.clearFocus()
                                    state.close()
                                }
                                true
                            }
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                val oneLine = '\n' !in text
                                when {
                                    e.key == Key.Enter && !e.isShiftPressed -> submit()
                                    text.isEmpty() && panelShown && (e.key == Key.Tab || e.key == Key.DirectionUp) ->
                                        focusManager.moveFocus(if (e.key == Key.Tab && e.isShiftPressed) FocusDirection.Previous else FocusDirection.Up)
                                    text.isEmpty() && e.key == Key.DirectionRight -> focusManager.moveFocus(FocusDirection.Right)
                                    e.key == Key.Tab -> return@onPreviewKeyEvent drawerKey(if (e.isShiftPressed) "shift-tab" else "tab")
                                    e.key == Key.DirectionUp && oneLine -> return@onPreviewKeyEvent drawerKey("up")
                                    e.key == Key.DirectionDown && oneLine -> return@onPreviewKeyEvent drawerKey("down")
                                    else -> return@onPreviewKeyEvent false
                                }
                                true
                            },
                    decorationBox = { inner ->
                        Box(Modifier.padding(vertical = 12.dp)) {
                        if (text.isEmpty()) {
                            BasicText(stringResource(R.string.prompt_hint_apps), style = Mono.copy(color = Palette.muted, fontSize = TextSize.Item), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                        }
                    },
                )
                val enter = drawer()?.enterHint().orEmpty()
                if (text.isNotBlank() && enter.isNotEmpty()) {
                    Box(
                        Modifier.clickable(onClick = ::submit).padding(horizontal = 10.dp, vertical = 12.dp),
                    ) { BasicText(enter, style = Mono.copy(color = Palette.accent)) }
                }
            }
        }
    }
}
