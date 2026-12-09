package dev.omalauncher.ui.home

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.omalauncher.AddWidgetActivity
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.OverlayPanel
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.card
import dev.omalauncher.ui.settings.SettingsPage
import dev.omalauncher.ui.tile
import dev.omalauncher.widgets.StackEntry
import dev.omalauncher.widgets.WidgetStack
import dev.omalauncher.widgets.fixDependenciesCommand
import dev.omalauncher.widgets.lang.OwlKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

private val OWL_WIDGET_NAME = Regex("""^\s*widget\s+"([^"]+)"""", RegexOption.MULTILINE)

private const val LOOP_BASE = 1000
private const val DOT_HIDE_MS = 2000L
private const val EDGE_TAP_MAX_MS = 200L
private val EDGE_STRIP_WIDTH = 40.dp

@Composable
internal fun WidgetStackTile(
    stack: WidgetStack,
    runtime: Runtime,
    state: LauncherState,
    turned: Boolean,
    linuxState: LinuxPhase,
    focused: Boolean,
    modifier: Modifier,
) {
    val engine = runtime.widgets
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val outline =
        Modifier.drawWithContent {
            drawContent()
            if (focused) {
                val w = LauncherStyle.focusWidth.toPx()
                drawRect(LauncherStyle.focusBorder, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w))
            }
        }
    if (stack.items.isEmpty()) {
        Box(
            modifier
                .tile(focused)
                .clickable {
                    state.managingStackPickOwl = false
                    state.managingStack = stack.key
                }
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                stringResource(R.string.home_stack_empty),
                style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center),
            )
        }
        return
    }

    val count = stack.items.size
    val loop = count > 1
    val totalPages = if (loop) count * LOOP_BASE * 2 else count
    val initialPage = if (loop) count * LOOP_BASE + (stack.active % count) else 0
    val pager =
        rememberPagerState(initialPage = initialPage) { totalPages }
    val scrollable = remember(stack.key) { mutableStateMapOf<Int, Boolean>() }
    val hostViews = remember(stack.key) { mutableStateMapOf<Int, View>() }
    var dotsVisible by remember(stack.key) { mutableStateOf(false) }
    var dotPulse by remember(stack.key) { mutableStateOf(0) }

    LaunchedEffect(stack.active, count) {
        if (count <= 0) return@LaunchedEffect
        val shownIdx = pager.currentPage % count
        if (shownIdx != stack.active) {
            val target = if (loop) pager.currentPage - shownIdx + stack.active else stack.active
            pager.scrollToPage(target.coerceIn(0, totalPages - 1))
        }
    }

    LaunchedEffect(pager, count) {
        snapshotFlow { pager.currentPage % count }.collect { idx ->
            if (idx != stack.active) {
                engine.widgetStacks.setActive(stack.key, idx)
                dotsVisible = true
                dotPulse++
            }
        }
    }

    LaunchedEffect(dotPulse) {
        if (!dotsVisible) return@LaunchedEffect
        delay(DOT_HIDE_MS)
        dotsVisible = false
    }

    val activeIdx = pager.currentPage % count
    val activeScrollable = scrollable[activeIdx] == true
    val dotAlpha by animateFloatAsState(if (dotsVisible && count > 1) 1f else 0f, animationSpec = tween(300))

    Box(modifier.then(outline)) {
        VerticalPager(
            state = pager,
            beyondViewportPageCount = 1,
            userScrollEnabled = loop && !activeScrollable,
            modifier = Modifier.fillMaxSize(),
        ) { pageIdx ->
            val idx = pageIdx % count
            val entry = stack.items[idx]
            when (entry) {
                is StackEntry.Android ->
                    EmbeddedAppWidget(
                        id = entry.id,
                        provider = entry.provider,
                        label = entry.label,
                        catalog = runtime.appWidgets,
                        focused = false,
                        modifier = Modifier.fillMaxSize(),
                        onBind = { newId, label -> engine.widgetStacks.bindPending(stack.key, idx, newId, label) },
                        onScrollableChanged = { scrollable[idx] = it },
                        onHostView = { v -> if (v == null) hostViews.remove(idx) else hostViews[idx] = v },
                    )
                is StackEntry.Owl -> {
                    val spec = engine.specs.firstOrNull { it.file.name == entry.file }
                    if (spec != null) {
                        WidgetTile(
                            spec = spec,
                            instance = engine.instance(spec),
                            cells = engine.layout.cell(stack.key)?.let { it.w to it.h }?.let { (w, h) -> if (turned) h to w else w to h },
                            focused = false,
                            modifier = Modifier.fillMaxSize(),
                            onTap = { engine.tap(spec) },
                            needs = engine.missing[spec.file.name].orEmpty(),
                            install = engine.installs[spec.file.name],
                            onInstall = { engine.installDependencies(spec) },
                            waitsForLinux = if (engine.waitsForLinux(spec)) linuxState else null,
                            onInstallLinux = { state.show(SettingsPage.Linux) },
                            onFix = { log -> state.withAgent(runtime, "Fix ${spec.name}") { fixDependenciesCommand(it, spec, log) } },
                        )
                    } else {
                        Box(Modifier.fillMaxSize().tile(false).padding(8.dp), contentAlignment = Alignment.Center) {
                            BasicText(entry.file, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small, textAlign = TextAlign.Center))
                        }
                    }
                }
            }
        }

        if (loop && activeScrollable) {
            fun step(delta: Int) {
                dotsVisible = true
                dotPulse++
                val next = (pager.currentPage + delta).coerceIn(0, totalPages - 1)
                scope.launch { pager.animateScrollToPage(next) }
            }
            EdgeSwipeStrip(
                alignment = Alignment.CenterStart,
                isRight = false,
                hostView = { hostViews[activeIdx] },
                onStep = ::step,
                modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(EDGE_STRIP_WIDTH),
            )
            EdgeSwipeStrip(
                alignment = Alignment.CenterEnd,
                isRight = true,
                hostView = { hostViews[activeIdx] },
                onStep = ::step,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(EDGE_STRIP_WIDTH),
            )
        }

        if (count > 1 && dotAlpha > 0.01f) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
                    .alpha(dotAlpha)
                    .clip(LauncherStyle.shape(8.dp))
                    .background(Palette.background.copy(alpha = 0.72f))
                    .padding(horizontal = 3.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (i in 0 until count) {
                    val active = i == activeIdx
                    Box(
                        Modifier
                            .size(if (active) 6.dp else 4.dp)
                            .clip(CircleShape)
                            .background(if (active) Palette.accent else Palette.muted.copy(alpha = 0.6f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun EdgeSwipeStrip(
    alignment: Alignment,
    isRight: Boolean,
    hostView: () -> View?,
    onStep: (Int) -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier.pointerInput(alignment) {
            val threshold = 24.dp.toPx()
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downTime = SystemClock.uptimeMillis()
                val startPos = down.position
                var dx = 0f
                var dy = 0f
                var moved = false
                var swiped = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    if (change.changedToUp()) {
                        val elapsed = SystemClock.uptimeMillis() - downTime
                        if (swiped) {
                            change.consume()
                        } else if (!moved && elapsed < EDGE_TAP_MAX_MS) {
                            change.consume()
                            val target = hostView()
                            if (target != null && target.width > 0) {
                                val x = if (isRight) target.width - size.width + startPos.x else startPos.x
                                val y = startPos.y
                                val now = SystemClock.uptimeMillis()
                                val evDown = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
                                val evUp = MotionEvent.obtain(now, now + 10L, MotionEvent.ACTION_UP, x, y, 0)
                                target.dispatchTouchEvent(evDown)
                                target.dispatchTouchEvent(evUp)
                                evDown.recycle()
                                evUp.recycle()
                            }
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
                        onStep(if (dy < 0f) 1 else -1)
                    } else if (swiped) {
                        change.consume()
                    } else if (abs(dx) > slop && abs(dx) > abs(dy) * 1.5f) {
                        break
                    }
                }
            }
        },
    )
}

@Composable
internal fun WidgetStackEditor(
    runtime: Runtime,
    state: LauncherState,
    stackKey: String,
    initialPickOwl: Boolean = false,
    onDismiss: () -> Unit,
) {
    val engine = runtime.widgets
    val context = LocalContext.current
    val activity = LocalActivity.current
    val stack = engine.widgetStacks.items.firstOrNull { it.key == stackKey }
    if (stack == null) {
        onDismiss()
        return
    }
    var pickingOwl by remember(stackKey, initialPickOwl) { mutableStateOf(initialPickOwl) }

    OverlayPanel(stringResource(R.string.home_widget_stack), onDismiss, contentWidth = ReadingWidth) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BracketAction(stringResource(R.string.home_stack_add), Palette.accent) {
                state.pickingWidget =
                    WidgetPick(
                        onPick = { info ->
                            AddWidgetActivity.bind(context, info.provider) { bound ->
                                if (bound != null) {
                                    engine.widgetStacks.addEntry(
                                        stack.key,
                                        StackEntry.Android(bound.first, bound.second.provider, runtime.appWidgets.label(bound.second)),
                                    )
                                }
                            }
                        },
                    )
            }
            BracketAction(stringResource(R.string.home_stack_add_owl), Palette.accent) {
                pickingOwl = !pickingOwl
            }
        }
        Spacer(Modifier.height(10.dp))
        if (pickingOwl) {
            val inStack = stack.items.filterIsInstance<StackEntry.Owl>().mapTo(HashSet()) { it.file }
            val installed =
                engine.specs
                    .filter { !it.isFace && it.kind == OwlKind.Widget && it.file.name !in inStack }
                    .map { Triple(it.name, it.file.name, null as File?) }
            val installedNames = engine.specs.mapTo(HashSet()) { it.file.name }
            val examples =
                remember(installedNames, inStack) {
                    val exDir = File(LauncherData.widgetsDir(context), "examples")
                    exDir.listFiles { f -> f.isFile && f.extension == "owl" && f.name !in installedNames && f.name !in inStack }
                        .orEmpty()
                        .sortedBy { it.name }
                        .mapNotNull { file ->
                            val text = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                            if (OwlKind.of(text) != OwlKind.Widget) return@mapNotNull null
                            val name = OWL_WIDGET_NAME.find(text)?.groupValues?.get(1) ?: file.nameWithoutExtension
                            Triple(name, file.name, file)
                        }
                }
            val owlChoices = installed + examples
            LazyColumn(Modifier.fillMaxWidth().height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(owlChoices) { _, (label, fileName, exampleSource) ->
                    Row(
                        Modifier.card {
                            if (exampleSource != null) {
                                val target = File(LauncherData.widgetsDir(context), fileName)
                                if (!target.exists()) runCatching { exampleSource.copyTo(target, overwrite = false) }
                            }
                            engine.widgetStacks.addEntry(stack.key, StackEntry.Owl(fileName))
                            pickingOwl = false
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(label, style = Mono.copy(fontSize = TextSize.Item), modifier = Modifier.weight(1f))
                        BasicText(fileName, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(stack.items) { index, entry ->
                val title =
                    when (entry) {
                        is StackEntry.Android -> entry.label
                        is StackEntry.Owl -> engine.specs.firstOrNull { it.file.name == entry.file }?.name ?: entry.file
                    }
                val subtitle =
                    when (entry) {
                        is StackEntry.Android ->
                            if (entry.id < 0) stringResource(R.string.home_widget_tap_to_bind) else entry.provider.packageName
                        is StackEntry.Owl -> entry.file
                    }
                Row(
                    Modifier.card {
                        if (entry is StackEntry.Android && entry.id < 0) {
                            AddWidgetActivity.bind(context, entry.provider) { bound ->
                                if (bound != null) engine.widgetStacks.bindPending(stack.key, index, bound.first, runtime.appWidgets.label(bound.second))
                            }
                        } else {
                            engine.widgetStacks.setActive(stack.key, index)
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(
                            title,
                            style = Mono.copy(color = if (index == stack.active) Palette.accent else Palette.foreground, fontSize = TextSize.Item),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(subtitle, style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (entry is StackEntry.Android && entry.id >= 0 && activity != null) {
                        val info = remember(entry.id) { runtime.appWidgets.info(entry.id) }
                        if (info != null && runtime.appWidgets.reconfigurable(info)) {
                            BracketAction(stringResource(R.string.home_widget_settings), Palette.foreground) {
                                runtime.appWidgets.configure(activity, entry.id, requestCode = 0)
                            }
                        }
                    }
                    if (index > 0) {
                        BracketAction("▲", Palette.foreground) { engine.widgetStacks.moveEntry(stack.key, index, index - 1) }
                    }
                    if (index < stack.items.lastIndex) {
                        BracketAction("▼", Palette.foreground) { engine.widgetStacks.moveEntry(stack.key, index, index + 1) }
                    }
                    BracketAction("×", Palette.red) { engine.widgetStacks.removeEntry(stack.key, index) }
                }
            }
        }
    }
}
