package dev.omalauncher.ui.home

import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.omalauncher.widgets.Folder
import dev.omalauncher.widgets.HomeItem
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.holdsKeys

internal fun Modifier.verticalSwipeOrTap(
    key: Any,
    swipeEnabled: Boolean,
    onTap: () -> Unit,
    onSwipe: () -> Unit,
): Modifier =
    if (!swipeEnabled) {
        pointerInput(key) { detectTapGestures(onTap = { onTap() }) }
    } else {
        pointerInput(key) {
            val threshold = 24.dp.toPx()
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var dx = 0f
                var dy = 0f
                var moved = false
                var swiped = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    if (change.changedToUp()) {
                        if (swiped) {
                            change.consume()
                        } else if (!moved) {
                            change.consume()
                            onTap()
                        }
                        break
                    }
                    val delta = change.positionChange()
                    dx += delta.x
                    dy += delta.y
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (!swiped && abs(dy) >= threshold && abs(dy) > 0.67f * abs(dx)) {
                        swiped = true
                        change.consume()
                        onSwipe()
                    } else if (swiped) {
                        change.consume()
                    } else if (abs(dx) > slop && abs(dx) > abs(dy) * 1.5f) {
                        break
                    }
                }
            }
        }
    }

@Composable
internal fun Modifier.coverIndicator(show: Boolean): Modifier {
    if (!show) return this
    val fill = Palette.accent
    val ring = Palette.background
    return drawWithContent {
        drawContent()
        val r = size.width * 0.11f
        val c1 = Offset(size.width * 0.84f, size.height * 0.84f)
        val c2 = Offset(size.width * 0.66f, size.height * 0.88f)
        drawCircle(ring, r * 1.35f, c2)
        drawCircle(fill.copy(alpha = 0.7f), r * 0.85f, c2)
        drawCircle(ring, r * 1.35f, c1)
        drawCircle(fill, r, c1)
    }
}

@Composable
fun FolderTile(
    folder: Folder,
    icons: List<ImageBitmap?>,
    labels: List<String>,
    focused: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
    onSwipe: () -> Unit = onTap,
    dot: Boolean = false,
) {
    val primaryLabel = labels.firstOrNull().orEmpty()
    val spoken =
        if (folder.cover) {
            stringResource(R.string.home_cover_named, folder.name ?: primaryLabel)
        } else {
            folder.name?.let { stringResource(R.string.home_folder_named, it) } ?: stringResource(R.string.home_folder)
        }
    BoxWithConstraints(
        modifier
            .tileFrame(focused)
            .clearAndSetSemantics { contentDescription = spoken }
            .verticalSwipeOrTap(folder.key to folder.cover, swipeEnabled = folder.cover, onTap = onTap, onSwipe = onSwipe)
            .padding(4.dp),
    ) {
        val showLabel = showsLabel()
        if (folder.cover) {
            val iconSize = tileIconSize(showLabel)
            val mono = LauncherStyle.monochromeIcons
            val bare = LauncherStyle.bareAppIcons
            val bmp = icons.firstOrNull()
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.notificationDot(dot).coverIndicator(true)) {
                    when {
                        bare && (mono || bmp == null) ->
                            IconBadge(iconSize) {
                                if (bmp != null) {
                                    Image(bmp, spoken, Modifier.size(iconSize * 0.75f), colorFilter = ColorFilter.tint(Palette.accent))
                                } else {
                                    BasicText(initials(primaryLabel), style = Mono.copy(color = Palette.accent, fontSize = (iconSize.value * 0.35f).sp))
                                }
                            }
                        bmp != null ->
                            Image(bmp, spoken, Modifier.size(iconSize), colorFilter = if (mono) ColorFilter.tint(Palette.accent) else null)
                        else ->
                            Box(Modifier.size(iconSize), contentAlignment = Alignment.Center) {
                                BasicText(initials(primaryLabel), style = Mono.copy(color = Palette.accent, fontSize = (iconSize.value * 0.45f).sp))
                            }
                    }
                }
                if (showLabel) TileLabel(folder.name ?: primaryLabel)
            }
            return@BoxWithConstraints
        }
        val badge = tileIconSize(showLabel, full = true)
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            val mini = badge * 0.47f
            Column(Modifier.notificationDot(dot), verticalArrangement = Arrangement.spacedBy(badge * 0.06f)) {
                for (row in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(badge * 0.06f)) {
                        for (col in 0 until 2) {
                            val i = row * 2 + col
                            Box(Modifier.size(mini), contentAlignment = Alignment.Center) {
                                labels.getOrNull(i)?.let { AppGlyph(it, icons.getOrNull(i), mini) }
                            }
                        }
                    }
                }
            }
            if (showLabel) TileLabel(folder.name.orEmpty())
        }
    }
}

@Composable
private fun AppGlyph(
    label: String,
    icon: ImageBitmap?,
    size: Dp,
) {
    if (icon != null) {
        Image(icon, label, Modifier.size(size), colorFilter = if (LauncherStyle.monochromeIcons) ColorFilter.tint(Palette.accent) else null)
    } else {
        BasicText(initials(label), style = Mono.copy(color = Palette.accent, fontSize = (size.value * 0.45f).sp))
    }
}

internal class FolderGeometry(
    width: Int,
    height: Int,
    cellW: Float,
    cellH: Float,
    gap: Int,
    count: Int,
    density: Density,
) {
    val cols = ceil(sqrt(count.toFloat())).toInt().coerceIn(2, 4)
    private val rows = ((count + cols - 1) / cols).coerceAtLeast(1)
    private val pad = with(density) { 16.dp.roundToPx() }
    private val margin = with(density) { 16.dp.roundToPx() }
    private val head = with(density) { 40.dp.roundToPx() }
    private val scale =
        minOf(
            1f,
            (width - 2 * margin - 2 * pad) / (cols * cellW),
            (height - 2 * margin - 2 * pad - head) / (rows * cellH),
        )
    private val w = cellW * scale
    private val h = cellH * scale
    private val gap = gap

    val panel: IntRect =
        run {
            val pw = (cols * w).roundToInt() + 2 * pad
            val ph = (rows * h).roundToInt() + 2 * pad + head
            val left = (width - pw) / 2
            val top = (height - ph) / 2
            IntRect(left, top, left + pw, top + ph)
        }

    val header: IntRect get() = IntRect(panel.left, panel.top, panel.right, panel.top + pad + head)

    fun app(i: Int): IntRect {
        val left = panel.left + pad + (i % cols) * w
        val top = panel.top + pad + head + (i / cols) * h
        return IntRect((left + gap / 2f).roundToInt(), (top + gap / 2f).roundToInt(), (left + w - gap / 2f).roundToInt(), (top + h - gap / 2f).roundToInt())
    }
}

@Composable
internal fun FolderPanel(
    folder: Folder,
    geometry: FolderGeometry,
    render: @Composable (HomeItem, Modifier, Boolean) -> Unit,
    carried: String? = null,
    selected: String? = null,
    actions: @Composable (HomeItem) -> Unit = {},
    onBar: (IntRect?) -> Unit = {},
    naming: Boolean = false,
    onName: (String) -> Unit = {},
    onNamed: () -> Unit = {},
) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().zIndex(4f).background(Palette.overlay.copy(alpha = 0.6f)).holdsKeys()) {
        val p = geometry.panel
        Box(
            Modifier
                .offset { IntOffset(p.left, p.top) }
                .size(with(density) { p.width.toDp() }, with(density) { p.height.toDp() })
                .frame(2.dp, Palette.accent, Palette.background, radius = 20.dp),
        )
        val hd = geometry.header
        Box(
            Modifier
                .offset { IntOffset(hd.left, hd.top) }
                .size(with(density) { hd.width.toDp() }, with(density) { hd.height.toDp() })
                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val style = Mono.copy(color = Palette.foreground, fontSize = TextSize.Item, textAlign = TextAlign.Center)
            if (naming) {
                var text by remember(folder.key) { mutableStateOf(folder.name.orEmpty().let { TextFieldValue(it, TextRange(it.length)) }) }
                val focus = remember { FocusRequester() }
                var focused by remember { mutableStateOf(false) }
                val focusManager = LocalFocusManager.current
                LaunchedEffect(Unit) { focus.requestFocus() }
                DisposableEffect(Unit) { onDispose(onNamed) }
                BasicTextField(
                    value = text,
                    onValueChange = {
                        if (it.text != text.text) onName(it.text)
                        text = it
                    },
                    singleLine = true,
                    textStyle = style,
                    cursorBrush = SolidColor(Palette.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                            .onFocusChanged {
                                if (focused && !it.isFocused) onNamed()
                                focused = it.isFocused
                            },
                )
            } else {
                BasicText(
                    folder.name ?: stringResource(R.string.home_folder_tap_to_name),
                    style = if (folder.name == null) style.copy(color = Palette.muted) else style,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        folder.apps.forEachIndexed { i, app ->
            if (app.key == carried) return@forEachIndexed
            val r = geometry.app(i)
            key(app.key) {
                val at = animateIntOffsetAsState(IntOffset(r.left, r.top))
                render(
                    app,
                    Modifier
                        .offset { at.value }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() }),
                    app.key == selected,
                )
            }
        }
        val sel = folder.apps.indexOfFirst { it.key == selected }
        if (sel >= 0) {
            val r = geometry.app(sel)
            val barGap = with(density) { 8.dp.roundToPx() }
            fun at(size: IntSize) =
                IntOffset(
                    r.left.coerceAtMost(p.right - size.width).coerceAtLeast(0),
                    (p.top - size.height - barGap).takeIf { it >= 0 } ?: (p.bottom + barGap),
                )
            DisposableEffect(Unit) { onDispose { onBar(null) } }
            Box(
                Modifier
                    .zIndex(1f)
                    .layout { measurable, constraints ->
                        val bar = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(bar.width, bar.height) { bar.place(at(IntSize(bar.width, bar.height))) }
                    }
                    .onSizeChanged { onBar(IntRect(at(it), it)) },
            ) { actions(folder.apps[sel]) }
        }
    }
}
