package dev.omalauncher.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.omalauncher.widgets.PanelLayout
import dev.omalauncher.widgets.PanelLayouts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.widgets.HomeItem
import dev.omalauncher.widgets.WidgetItem
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.editWidgetCommand
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.activateKeys
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.keyStepped

@Composable
internal fun PagesScreen(
    runtime: Runtime,
    onDismiss: () -> Unit,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onShare: (WidgetSpec) -> Unit,
) {
    val engine = runtime.widgets
    val pages = engine.pages
    // One state for good: the handles' gestures outlive compositions.
    var order by remember { mutableStateOf(pages) }
    var dragged by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableStateMapOf<Int, Int>() }
    var removing by remember { mutableStateOf<Int?>(null) }
    var pickingPanelsFor by remember { mutableStateOf<Int?>(null) }
    val haptics = LocalHapticFeedback.current
    val gap = with(LocalDensity.current) { RowGap.roundToPx() }
    val handles = remember { mutableStateMapOf<Int, FocusRequester>() }
    var grabbed by remember { mutableStateOf<Int?>(null) }
    var follow by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(follow) {
        val i = follow ?: return@LaunchedEffect
        withFrameNanos {}
        engine.pages.getOrNull(i)?.let { handles[it]?.requestFocus() }
        follow = null
    }
    OverlayPanel(stringResource(R.string.pages_title), onDismiss, contentWidth = ReadingWidth) {
        BasicText(
            stringResource(R.string.pages_intro),
            style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
        )
        Spacer(Modifier.height(12.dp))
    // Android can reopen settings on its own after the process died, without home, which starts the engine.
        if (!engine.loaded) {
            LaunchedEffect(Unit) { runtime.start() }
            BasicText(stringResource(R.string.pages_loading), style = Mono.copy(color = Palette.muted))
            return@OverlayPanel
        }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RowGap)) {
            for (page in if (dragged == null) pages else order) {
                key(page) {
                    val handleFocus = remember { FocusRequester() }
                    DisposableEffect(page) {
                        handles[page] = handleFocus
                        onDispose { if (handles[page] === handleFocus) handles.remove(page) }
                    }
                    val lifted = dragged == page || grabbed != null && grabbed == pages.indexOf(page)
                    PageRow(
                        page = page,
                        items = engine.itemsOn(page),
                        owner = engine.layout.owner(engine.itemsOn(page)) as? WidgetItem,
                        panelSpec = engine.layout.panels(page),
                        savedPanelLayouts = engine.savedPanelLayouts.items,
                        pickingPanels = pickingPanelsFor == page,
                        onTogglePanels = { pickingPanelsFor = if (pickingPanelsFor == page) null else page },
                        onPickPanels = { next ->
                            engine.layout.setPanels(page, next)
                            pickingPanelsFor = null
                        },
                        lifted = lifted,
                        onAgent = onAgent,
                        onShare = onShare,
                        onRemove = { removing = page },
                        modifier =
                                Modifier
                                    .zIndex(if (lifted) 1f else 0f)
                                    .graphicsLayer { translationY = if (lifted) offset else 0f }
                                    .onSizeChanged { heights[page] = it.height },
                        handle =
                            Modifier
                                .focusRequester(handleFocus)
                                .onFocusChanged { if (!it.isFocused && follow == null && grabbed == engine.pages.indexOf(page)) grabbed = null }
                                .onKeyEvent { e ->
                                    val pick = e.key in activateKeys
                                    if (!pick && !(e.key == Key.Escape && grabbed != null)) return@onKeyEvent false
                                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                                        val i = engine.pages.indexOf(page)
                                        grabbed = if (pick && grabbed != i) i else null
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    true
                                }.keyStepped(vertical = true) { by, _ ->
                                    val now = engine.pages
                                    val i = now.indexOf(page)
                                    if (grabbed != i) return@keyStepped false
                                    if (follow != null) return@keyStepped true
                                    val to = i + by
                                    if (i < 0 || to !in now.indices) return@keyStepped false
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    engine.arrangePages(now.toMutableList().apply { add(to, removeAt(i)) })
                                    grabbed = to
                                    follow = to
                                    true
                                }.pointerInput(page) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            order = engine.pages
                                            dragged = page
                                            offset = 0f
                                        },
                                        onVerticalDrag = { change, dy ->
                                            change.consume()
                                            offset += dy
                                            val i = order.indexOf(page)
                                            if (i < 0) return@detectVerticalDragGestures
                                            val next = order.getOrNull(i + 1)
                                            val prev = order.getOrNull(i - 1)
                                            val nextHeight = next?.let { heights[it] } ?: 0
                                            val prevHeight = prev?.let { heights[it] } ?: 0
                                            if (next != null && offset > nextHeight / 2f) {
                                                order = order.toMutableList().apply { add(i + 1, removeAt(i)) }
                                                offset -= nextHeight + gap
                                            } else if (prev != null && offset < -prevHeight / 2f) {
                                                order = order.toMutableList().apply { add(i - 1, removeAt(i)) }
                                                offset += prevHeight + gap
                                            }
                                        },
                                        onDragEnd = {
                                            dragged = null
                                            offset = 0f
                                            // Read now, not as composed: the drag outlives the composition it started in.
                                            if (order != engine.pages) engine.arrangePages(order)
                                        },
                                        onDragCancel = {
                                            dragged = null
                                            offset = 0f
                                        },
                                    )
                                },
                    )
                }
            }
        }
    }
    removing?.let { page ->
        val items = engine.itemsOn(page)
        val owner = engine.layout.owner(items) as? WidgetItem
        ConfirmDialog(
            if (owner != null) stringResource(R.string.pages_remove_named, owner.spec.name) else stringResource(R.string.pages_remove_page),
            if (owner != null) {
                stringResource(R.string.pages_remove_face_message)
            } else {
                stringResource(R.string.pages_remove_tiles_message, pageContents(items))
            },
            stringResource(R.string.pages_remove),
            onDismiss = { removing = null },
        ) {
            removing = null
            engine.removePage(page)
        }
    }
}

private val RowGap = 8.dp

@Composable
private fun pageContents(items: List<HomeItem>): String {
    val widgets = items.filterIsInstance<WidgetItem>().map { it.spec.name }
    val apps = items.size - widgets.size
    val appCount = if (apps > 0) pluralStringResource(R.plurals.pages_apps, apps, apps) else null
    return (widgets + listOfNotNull(appCount)).joinToString(", ").ifEmpty { stringResource(R.string.pages_empty) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageRow(
    page: Int,
    items: List<HomeItem>,
    owner: WidgetItem?,
    panelSpec: String?,
    savedPanelLayouts: List<PanelLayout>,
    pickingPanels: Boolean,
    onTogglePanels: () -> Unit,
    onPickPanels: (String?) -> Unit,
    lifted: Boolean,
    onAgent: (title: String, command: (bin: String) -> String) -> Unit,
    onShare: (WidgetSpec) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
    handle: Modifier,
) {
    Row(
        modifier
            .height(IntrinsicSize.Min)
            .frame(if (lifted) 2.dp else 1.dp, if (lifted) Palette.accent else Palette.border, Palette.background, radius = 12.dp)
            .padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(handle.width(56.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            BasicText("≡", style = Mono.copy(color = if (lifted) Palette.accent else Palette.muted, fontSize = 34.sp))
        }
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val spec = owner?.spec
            Row(verticalAlignment = Alignment.Top) {
                BasicText(spec?.name ?: pageContents(items), Modifier.weight(1f), style = Mono.copy(fontSize = TextSize.Item), maxLines = 2, overflow = TextOverflow.Ellipsis)
                BasicText(
                    when {
                        spec?.error != null -> stringResource(R.string.pages_doesnt_compile)
                        spec != null -> stringResource(R.string.pages_face)
                        panelSpec != null -> PanelLayouts.name(panelSpec, savedPanelLayouts) ?: stringResource(R.string.pages_layout_panels)
                        page == 1 -> stringResource(R.string.pages_home)
                        else -> ""
                    },
                    style = Mono.copy(color = if (spec?.error != null) Palette.red else Palette.muted, fontSize = TextSize.Small),
                )
            }
            FlowRow(Modifier.offset(x = (-8).dp)) {
                if (spec != null) {
                    BracketAction(stringResource(R.string.pages_edit), Palette.accent) { onAgent("Edit ${spec.name}") { editWidgetCommand(it, spec) } }
                    BracketAction(stringResource(R.string.pages_share), Palette.accent) { onShare(spec) }
                } else {
                    BracketAction(stringResource(R.string.pages_layout_panels), Palette.accent, onClick = onTogglePanels)
                }
                BracketAction(stringResource(R.string.pages_remove), Palette.red, onClick = onRemove)
            }
            if (spec == null && pickingPanels) {
                Spacer(Modifier.height(6.dp))
                PanelLayoutPicker(
                    selected = panelSpec,
                    saved = savedPanelLayouts,
                    onPick = onPickPanels,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PanelLayoutPicker(
    selected: String?,
    saved: List<PanelLayout>,
    onPick: (String?) -> Unit,
) {
    val all = remember(saved.toList()) { PanelLayouts.all + saved }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val gridSelected = selected == null
        Column(
            Modifier
                .frame(if (gridSelected) 2.dp else 1.dp, if (gridSelected) Palette.accent else Palette.border, Palette.surface, radius = 8.dp)
                .clickable { onPick(null) }
                .padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Canvas(Modifier.size(36.dp, 54.dp)) {
                val stroke = Stroke(1.dp.toPx())
                for (c in 0 until 3) {
                    for (r in 0 until 4) {
                        drawRect(
                            Palette.muted,
                            topLeft = Offset(c * size.width / 3f + 2f, r * size.height / 4f + 2f),
                            size = androidx.compose.ui.geometry.Size(size.width / 3f - 4f, size.height / 4f - 4f),
                            style = stroke,
                        )
                    }
                }
            }
            BasicText(stringResource(R.string.pages_layout_grid), style = Mono.copy(fontSize = TextSize.Small, color = if (gridSelected) Palette.accent else Palette.foreground))
        }
        for (layout in all) {
            val picked = selected == layout.id
            val preview = remember(layout.id, layout.tree) { PanelLayouts.panels(layout.tree, 6, 9) }
            Column(
                Modifier
                    .frame(if (picked) 2.dp else 1.dp, if (picked) Palette.accent else Palette.border, Palette.surface, radius = 8.dp)
                    .clickable { onPick(layout.id) }
                    .padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Canvas(Modifier.size(36.dp, 54.dp)) {
                    val stroke = Stroke(1.2.dp.toPx())
                    val color = if (picked) Palette.accent else Palette.foreground
                    for (p in preview) {
                        val path =
                            Path().apply {
                                p.outline.forEachIndexed { idx, pt ->
                                    val x = pt.x.toFloat() * size.width
                                    val y = pt.y.toFloat() * size.height
                                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                close()
                            }
                        drawPath(path, color, style = stroke)
                    }
                }
                BasicText(layout.name, style = Mono.copy(fontSize = TextSize.Small, color = if (picked) Palette.accent else Palette.foreground))
            }
        }
    }
}
