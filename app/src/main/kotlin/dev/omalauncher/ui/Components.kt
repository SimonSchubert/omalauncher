package dev.omalauncher.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.omalauncher.linux.JobState
import dev.omalauncher.system.copyText
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.theme.Palette

@Composable
fun OverlayPanel(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    contentWidth: Dp = Dp.Unspecified,
    onBack: (() -> Unit)? = LocalPanelBack.current,
    scrollsUnderBars: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val close = remember { FocusRequester() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.overlay)
            .focusProperties { canFocus = false }
            .clickable(onClick = onDismiss)
            .panelInsets(),
    ) {
        PanelFrame(
            onClose = onDismiss.takeIf { onBack == null },
            modifier = Modifier.pointerInput(Unit) { detectTapGestures { } }.holdsKeys(start = close),
            closeFocus = close,
            scrollsUnderBars = scrollsUnderBars,
            title = { BackTitle(title, onBack) },
            actions = {
                actions()
                if (onBack != null) {
                    Symbol(
                        Glyph.Close,
                        Color.Transparent,
                        Modifier.layout { m, c -> m.measure(c).let { p -> layout(0, p.height) {} } }.padding(8.dp),
                        TextSize.Title,
                    )
                }
            },
            contentWidth = contentWidth,
            content = content,
        )
    }
}

@Composable
fun PanelFrame(
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
    closeFocus: FocusRequester? = null,
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    contentWidth: Dp = Dp.Unspecified,
    scrollsUnderBars: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val wrap = LauncherStyle.panelsWrapScreen
    val underBars = wrap && scrollsUnderBars
    val barsBelowKeyboard = WindowInsets.navigationBars.exclude(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    val scrollEnd = PaddingValues(bottom = barsBelowKeyboard.asPaddingValues().calculateBottomPadding() + PanelPadding)
    Column(
        modifier
            .fillMaxSize()
            .panelOutline(if (underBars) WindowInsets.safeDrawing.exclude(barsBelowKeyboard) else WindowInsets.safeDrawing)
            .padding(start = PanelPadding, end = PanelPadding, top = if (wrap) 0.dp else PanelPadding, bottom = if (underBars) 0.dp else PanelPadding),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { title() }
            actions()
            if (onClose != null) {
                val focus = closeFocus?.let { Modifier.focusRequester(it) } ?: Modifier
                val label = stringResource(R.string.home_news_close)
                Symbol(Glyph.Close, Palette.red, focus.clickable(onClick = onClose).semantics { contentDescription = label }.padding(8.dp), TextSize.Title)
            }
        }
        Spacer(Modifier.height(8.dp))
        CompositionLocalProvider(LocalPanelScrollEnd provides if (underBars) scrollEnd else PaddingValues()) {
            if (contentWidth == Dp.Unspecified) {
                content()
            } else {
                Column(Modifier.weight(1f).widthIn(max = contentWidth).fillMaxWidth().align(Alignment.CenterHorizontally), content = content)
            }
        }
    }
}

val LocalPanelScrollEnd = compositionLocalOf { PaddingValues() }

@Composable
fun PanelTitle(text: String) = BasicText(text, style = Mono.copy(color = Palette.accent, fontSize = TextSize.Title), maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun PanelSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onSearch: () -> Unit = {},
    autoCorrect: Boolean? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = Mono.copy(fontSize = TextSize.Title),
        cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = autoCorrect),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        modifier = Modifier.laysOutTextBeforeKeys().fillMaxWidth().focusRequester(focus).leavesUpDown(),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) BasicText(hint, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Title))
                inner()
            }
        },
    )
}

val LocalPanelBack = compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun BackTitle(
    text: String,
    onBack: (() -> Unit)?,
) {
    if (onBack == null) return PanelTitle(text)
    Row(Modifier.clickable(onClick = onBack).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // The font subset has no left chevron; the right one turned around is the same shape.
        Symbol(Glyph.ChevronRight, Palette.accent, Modifier.padding(end = 6.dp).rotate(180f), TextSize.Title)
        PanelTitle(text)
    }
}

@Composable
fun PanelIcon(
    icon: Painter,
    description: String,
    rotation: Float = 0f,
    onClick: () -> Unit,
) {
    Box(Modifier.clip(CircleShape).clickable(onClick = onClick).padding(6.dp)) {
        Image(icon, description, Modifier.size(20.dp).rotate(rotation), colorFilter = ColorFilter.tint(Palette.muted))
    }
}

@Composable
fun ClearTextButton(
    color: Color = Palette.muted,
    onClear: () -> Unit,
) {
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = measurable.measure(constraints.copy(minHeight = 0))
                layout(p.width, 0) { p.placeRelative(0, -p.height / 2) }
            }.clip(CircleShape)
            .clickable(onClick = onClear)
            .padding(6.dp),
    ) {
        Image(Icons.Close, stringResource(R.string.home_clear_text), Modifier.size(20.dp), colorFilter = ColorFilter.tint(color))
    }
}

@Composable
fun RefreshButton(
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    Box(Modifier.clip(CircleShape).clickable(enabled = !loading, onClick = onRefresh).padding(6.dp)) {
        val turn =
            if (loading) {
                val angle by rememberInfiniteTransition(label = "refresh")
                    .animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "turn")
                Modifier.graphicsLayer { rotationZ = angle }
            } else {
                Modifier
            }
        Image(Icons.Refresh, stringResource(if (loading) R.string.home_refreshing else R.string.home_refresh), Modifier.size(20.dp).then(turn), colorFilter = ColorFilter.tint(if (loading) Palette.accent else Palette.muted))
    }
}

val PanelPadding = 12.dp

fun Modifier.bleed(gutter: Dp) =
    layout { measurable, constraints ->
        val extra = gutter.roundToPx() * 2
        val placeable = measurable.measure(constraints.copy(minWidth = constraints.minWidth + extra, maxWidth = constraints.maxWidth + extra))
        layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
    }

fun Modifier.card(
    padding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
): Modifier =
    fillMaxWidth()
        .clip(LauncherStyle.shape(12.dp))
        .background(Palette.surface)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(padding)

/**
 * Compose can't lay out a line wider than about 16M px, which a 1 MB widget's one-line data string can be: lines are
 * cut at [MAX_CODE_LINE].
 */
@Composable
fun CodeBlock(text: String) =
    LeftToRight {
        BasicText(remember(text) { text.cutToFit() }, Modifier.fillMaxWidth().background(Palette.surface).horizontalScroll(rememberScrollState()).keyScrolled().padding(6.dp), style = MonoLtr.copy(fontSize = TextSize.Small))
    }

private const val MAX_CODE_LINE = 10_000

private const val MAX_CODE_LINES = 20_000

internal fun String.cutToFit(): String =
    if (lineSequence().none { it.length > MAX_CODE_LINE } && lineSequence().drop(MAX_CODE_LINES).none()) {
        this
    } else {
        lineSequence().joinToString("\n", limit = MAX_CODE_LINES, truncated = "…") { if (it.length > MAX_CODE_LINE) it.take(MAX_CODE_LINE) + "…" else it }
    }

val BelowAnchorStart: PopupPositionProvider = BelowAnchor(end = false)

val BelowAnchorEnd: PopupPositionProvider = BelowAnchor(end = true)

private class BelowAnchor(
    private val end: Boolean,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ) = IntOffset(
        (if (end == (layoutDirection == LayoutDirection.Ltr)) anchorBounds.right - popupContentSize.width else anchorBounds.left)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        (anchorBounds.bottom + 8).coerceAtMost((windowSize.height - popupContentSize.height).coerceAtLeast(0)),
    )
}

@Composable
fun <T> ChoicePopup(
    options: List<T>,
    selected: T?,
    position: PopupPositionProvider,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
    label: (T) -> String,
    minWidth: Dp = 180.dp,
    sublabel: ((T) -> String?)? = null,
    icon: ((T) -> ImageBitmap?)? = null,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        // A popup or dialog is a window of its own, and without supportsRtl Android lays every window out left to right.
        LauncherDirection {
            val selectedFocus = remember { FocusRequester() }
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = minWidth)
                    .frame(2.dp, Palette.accent, Palette.background)
                    .holdsKeys(start = selectedFocus.takeIf { selected in options })
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
            ) {
                for (option in options) {
                    val current = option == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .then(if (current) Modifier.focusRequester(selectedFocus) else Modifier)
                            .clickable {
                                onDismiss()
                                onPick(option)
                            }.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(if (current) "● " else "  ", style = Mono.copy(color = Palette.accent))
                        if (icon != null) {
                            Box(Modifier.padding(end = 10.dp).size(24.dp)) {
                                icon(option)?.let {
                                    Image(it, null, Modifier.size(24.dp), colorFilter = if (LauncherStyle.monochromeIcons) ColorFilter.tint(Palette.accent) else null)
                                }
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            BasicText(label(option), style = Mono.copy(color = if (current) Palette.accent else Palette.foreground))
                            sublabel?.invoke(option)?.let { BasicText(it, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small)) }
                        }
                    }
                }
                footer()
            }
        }
    }
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) = BasicText(text, modifier.padding(top = 12.dp, bottom = 4.dp), style = Mono.copy(color = Palette.muted))

@Composable
fun Symbol(
    glyph: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextSize.Body,
) {
    val turned = glyph == Glyph.ChevronRight && LocalLayoutDirection.current == LayoutDirection.Rtl
    val shown = if (turned) modifier.scale(scaleX = -1f, scaleY = 1f) else modifier
    val pixel = Glyph.PIXEL[glyph]
    if (LauncherStyle.pixelIcons && pixel != null) return PixelMark(pixel, color, shown, fontSize)
    BasicText(glyph, shown, style = Mono.copy(color = color, fontSize = fontSize, fontFamily = NerdSymbols))
}

@Composable
private fun PixelMark(
    pixel: String,
    color: Color,
    modifier: Modifier,
    fontSize: TextUnit,
) {
    val side = with(LocalDensity.current) { fontSize.toDp() } * 1.2f
    Image(rememberPixelPainter(pixel), null, modifier.size(side), colorFilter = ColorFilter.tint(color))
}

@Composable
fun Mark(
    text: String,
    pixel: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextSize.Body,
) {
    if (LauncherStyle.pixelIcons) return PixelMark(pixel, color, modifier, fontSize)
    BasicText(text, modifier, style = Mono.copy(color = color, fontSize = fontSize))
}

@Composable
fun BracketAction(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp)) {
        BasicText("[ $label ]", style = Mono.copy(color = color))
    }
}

@Composable
fun ActionsRow(
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(content, { Row(verticalAlignment = Alignment.CenterVertically, content = actions) }),
        modifier = modifier,
    ) { (contentPart, actionsPart), constraints ->
        val width = constraints.maxWidth
        val buttons = actionsPart.first().measure(Constraints(maxWidth = width))
        val text = contentPart.first()
        if (width - buttons.width >= text.minIntrinsicWidth(Constraints.Infinity)) {
            val placed = text.measure(Constraints.fixedWidth(width - buttons.width))
            val height = maxOf(placed.height, buttons.height)
            layout(width, height) {
                placed.placeRelative(0, (height - placed.height) / 2)
                buttons.placeRelative(width - buttons.width, (height - buttons.height) / 2)
            }
        } else {
            val placed = text.measure(Constraints.fixedWidth(width))
            layout(width, placed.height + buttons.height) {
                placed.placeRelative(0, 0)
                buttons.placeRelative(width - buttons.width, placed.height)
            }
        }
    }
}

/** pacman's and mise's errors, mise's ✗, a shell's "not found". */
private val ERROR_LINE = Regex("""(?i)\berror\b|✗|\bfailed\b|not found|no space left|permission denied""")

@Composable
fun JobLog(
    state: JobState,
) {
    val log =
        when (state) {
            is JobState.Working -> state.log
            is JobState.Failed -> listOf(stringResource(R.string.home_job_failed)) + state.log
            JobState.Idle -> return
        }
    if (log.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Spacer(Modifier.height(6.dp))
    val style = Mono.copy(color = if (state is JobState.Failed) Palette.red else Palette.muted, fontSize = TextSize.Small)
    val toggle = stringResource(if (expanded) R.string.home_job_less else R.string.home_job_whole_log)
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = toggle) { expanded = !expanded }) {
        if (expanded) {
            val muted = style.copy(color = Palette.muted)
            log.forEachIndexed { i, line ->
                val failure = state is JobState.Failed && (i == 0 || ERROR_LINE.containsMatchIn(line))
                BasicText(line, style = if (failure) style else muted)
            }
        } else {
            for (line in log.takeLast(4)) BasicText(line, style = style, maxLines = if (state is JobState.Failed) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (!expanded && (log.size > 4 || state is JobState.Failed)) BracketAction(toggle, Palette.accent) { expanded = true }
    if (expanded) {
        val context = LocalContext.current
        Row {
            BracketAction(stringResource(R.string.home_job_copy), Palette.accent) {
                context.copyText("log", log.joinToString("\n"))
            }
            BracketAction(toggle, Palette.muted) { expanded = false }
        }
    }
}

@Composable
fun MenuItems(
    items: List<Pair<String, () -> Unit>>,
    onDismiss: () -> Unit,
    minWidth: Dp,
    itemPadding: Dp,
    top: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .width(IntrinsicSize.Max)
            .widthIn(min = minWidth)
            .frame(2.dp, Palette.accent, Palette.background)
            .padding(vertical = 6.dp),
    ) {
        top()
        for ((label, action) in items) {
            BasicText(
                label,
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        action()
                    }.padding(horizontal = 18.dp, vertical = itemPadding),
                style = Mono.copy(fontSize = TextSize.Item),
            )
        }
    }
}

fun Modifier.panelInsets(): Modifier = if (LauncherStyle.panelsWrapScreen) this else safeDrawingPadding().padding(PanelGap)

@Composable
private fun Modifier.panelOutline(keepClearOf: WindowInsets): Modifier {
    if (!LauncherStyle.panelsWrapScreen) return frame(LauncherStyle.panelBorderWidth, Palette.accent, Palette.background, radius = 20.dp)
    val screen = LocalScreenShape.current
    return background(Palette.background, screen).screenBorder(LauncherStyle.panelBorderWidth, Palette.accent, screen).windowInsetsPadding(keepClearOf)
}
