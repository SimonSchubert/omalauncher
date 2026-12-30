package dev.omalauncher.ui.files

import dev.omalauncher.storage.fileError
import dev.omalauncher.widgets.lang.sha256Hex
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.GuestFs
import dev.omalauncher.linux.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.omalauncher.ui.BracketAction
import dev.omalauncher.ui.DialogFrame
import dev.omalauncher.ui.FrameWidth
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.KeyGap
import dev.omalauncher.ui.KeyRowHeight
import dev.omalauncher.ui.LeftToRight
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.PanelFrame
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.panelInsets
import dev.omalauncher.ui.PanelIcon
import dev.omalauncher.ui.PanelSearchField
import dev.omalauncher.ui.PanelTitle
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.RepeatingKeyCap
import dev.omalauncher.ui.SectionLabel
import dev.omalauncher.ui.TextDialog
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.extraKeysWanted
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.holdsKeys

internal class EditorPrefs(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("editor", Context.MODE_PRIVATE)

    var wrap: Boolean
        get() = prefs.getBoolean("wrap", true)
        set(value) = prefs.edit { putBoolean("wrap", value) }

    val recent: List<String>
        get() = prefs.getString("recent", "").orEmpty().split('\n').filter { it.isNotEmpty() }

    fun opened(path: String) {
        if (isTransient(path)) return
        val list = (listOf(path) + recent.filter { it != path }).take(MAX_RECENT)
        prefs.edit { putString("recent", list.joinToString("\n")) }
    }

    private companion object {
        const val MAX_RECENT = 20
    }
}

@Composable
fun EditorScreen(
    runtime: Runtime,
    path: String,
    onFallback: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val fs = runtime.proot.guestFs
    val draft = remember(path) { EditorDraft.of(context, path) }
    val loaded by produceState<Result<Opened>?>(null, path) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = readEditorFile(fs.host(path))
                    Opened(file, (file as? EditorFile.Text)?.let { draft.restore(path, it) })
                }
            }
    }
    LaunchedEffect(path) { EditorPrefs(context).opened(path) }
    val opened = loaded?.getOrNull()
    when (val file = opened?.file) {
        null ->
            loaded?.exceptionOrNull()?.let { error ->
                LaunchedEffect(error) {
                    Toast.makeText(context, resources.getString(R.string.editor_cant_read, path.substringAfterLast('/'), resources.fileError(error)), Toast.LENGTH_LONG).show()
                    onExit()
                }
            }
        is EditorFile.Text -> EditorBody(runtime, fs, path, file, opened.unsaved, draft, onFallback, onExit)
        EditorFile.TooBig, EditorFile.Binary -> LaunchedEffect(file) { onFallback() }
    }
}

private class Opened(
    val file: EditorFile,
    val unsaved: Unsaved?,
)

@OptIn(ExperimentalFoundationApi::class, FlowPreview::class)
@Composable
private fun EditorBody(
    runtime: Runtime,
    fs: GuestFs,
    path: String,
    file: EditorFile.Text,
    unsaved: Unsaved?,
    draft: EditorDraft,
    onFallback: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val prefs = remember { EditorPrefs(context) }
    val name = path.substringAfterLast('/')

    val state = remember { TextFieldState(unsaved?.text ?: file.text) }
    val saving = remember { EditorSave() }
    var saved by remember { mutableStateOf(file.text) }
    var version by remember { mutableStateOf(unsaved?.version ?: file.version) }
    var original by remember { mutableStateOf(file.original) }
    val dirty by remember { derivedStateOf { !state.text.contentEquals(saved) } }
    val indent = remember { indentUnit(file.text) }
    val canUnwrap = remember { fitsUnwrapped(state.text.toString()) }
    var wrap by remember { mutableStateOf(prefs.wrap || !canUnwrap) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scroll = rememberScrollState()
    val editorFocus = remember { FocusRequester() }

    var query by remember { mutableStateOf<String?>(null) }
    var match by remember { mutableStateOf<TextRange?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var changedOutside by remember { mutableStateOf<ChangedOutside?>(null) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun exit() {
        draft.close()
        onExit()
    }

    suspend fun write(
        text: String,
        overwrite: Boolean,
        then: () -> Unit,
    ): Boolean {
        val opened = version
        val content = withLineEndingsOf(original, text)
        val bytes = content.toByteArray()
        val written =
            withContext(Dispatchers.IO) {
                runCatching {
                    // Written in place, so links, permissions and hard links stay as they were.
                    val host = fs.host(path)
                    if (!overwrite && changedSince(host, opened)) return@runCatching false
                    host.parentFile?.mkdirs()
                    host.writeBytes(bytes)
                    true
                }
            }
        written.onFailure { toast(resources.getString(R.string.editor_cant_save, name, resources.fileError(it))) }
        when (written.getOrNull()) {
            true -> {
                version = sha256Hex(bytes)
                original = content
                saved = text
            }
            false -> changedOutside = ChangedOutside(then)
            null -> {}
        }
        return written.getOrNull() == true
    }

    fun save(
        overwrite: Boolean = false,
        then: () -> Unit = {},
    ) {
        scope.launch {
            if (saving.save({ state.text }) { text -> write(text, overwrite, then) }) then()
        }
    }

    fun reload() {
        scope.launch {
            val read = withContext(Dispatchers.IO) { runCatching { readEditorFile(fs.host(path)) } }
            read.onFailure { toast(resources.getString(R.string.editor_cant_read, name, resources.fileError(it))) }
            when (val now = read.getOrNull()) {
                is EditorFile.Text -> {
                    original = now.original
                    version = now.version
                    saved = now.text
                    match = null
                    state.edit {
                        val cursor = selection.min.coerceAtMost(now.text.length)
                        replace(0, length, now.text)
                        selection = TextRange(cursor)
                    }
                }
                EditorFile.TooBig, EditorFile.Binary -> {
                    draft.close()
                    onFallback()
                }
                null -> {}
            }
        }
    }

    fun close() {
        if (dirty) confirmClose = true else exit()
    }

    fun keepDraft() {
        runCatching { if (dirty) draft.keep(Unsaved(state.text.toString(), version)) else draft.clear() }
            .onFailure { Log.w("Editor", "can't keep the unsaved text", it) }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { Triple(state.text, saved, version) }.debounce(DRAFT_DELAY_MS).collect { withContext(Dispatchers.IO) { keepDraft() } }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keepDraft() }

    fun reveal(offset: Int) {
        val l = layout ?: return
        if (offset > l.layoutInput.text.length) return
        val top = l.getLineTop(l.getLineForOffset(offset))
        if (top >= scroll.value && l.getLineBottom(l.getLineForOffset(offset)) <= scroll.value + scroll.viewportSize) return
        scope.launch { scroll.animateScrollTo((top - scroll.viewportSize / 3f).toInt().coerceIn(0, scroll.maxValue)) }
    }

    fun find(backward: Boolean = false) {
        val q = query ?: return
        val from = if (backward) match?.start ?: state.selection.min else match?.end ?: state.selection.max
        val hit = findMatch(state.text, q, from, backward)
        if (hit == null) {
            match = null
            if (q.isNotEmpty()) toast(resources.getString(R.string.editor_not_found))
            return
        }
        match = TextRange(hit, hit + q.length).also { state.edit { selection = it } }
        reveal(hit)
    }

    fun closeFind() {
        query = null
        match = null
        editorFocus.requestFocus()
    }

    BackHandler {
        if (query != null) closeFind() else close()
    }

    Column(Modifier.fillMaxSize().background(Palette.background).panelInsets().holdsKeys(start = editorFocus)) {
        val q = query
        PanelFrame(
            onClose = { if (q != null) closeFind() else close() },
            modifier = Modifier.weight(1f),
            title = {
                if (q != null) {
                    PanelSearchField(
                        value = q,
                        onValueChange = {
                            query = it
                            match = match?.let { m -> TextRange(m.start) }
                            find()
                        },
                        hint = stringResource(R.string.editor_find_hint),
                        onSearch = { find() },
                        autoCorrect = false,
                    )
                } else {
                    PanelTitle(if (dirty) stringResource(R.string.editor_title_unsaved, name) else name)
                }
            },
            actions = {
                if (q != null) {
                    PanelIcon(Icons.Chevron, stringResource(R.string.editor_previous_match)) { find(backward = true) }
                    PanelIcon(Icons.Chevron, stringResource(R.string.editor_next_match), rotation = 180f) { find() }
                } else {
                    if (dirty) BracketAction(stringResource(R.string.editor_save), Palette.accent) { save() }
                    PanelIcon(Icons.Search, stringResource(R.string.editor_find)) { query = "" }
                    Box {
                        PanelIcon(Icons.More, stringResource(R.string.files_more)) { menuOpen = true }
                        if (menuOpen) {
                            MenuPopup(
                                listOfNotNull(
                                    (stringResource(if (wrap) R.string.editor_no_wrap else R.string.editor_wrap) to {
                                        wrap = !wrap
                                        prefs.wrap = wrap
                                    }).takeIf { canUnwrap },
                                    stringResource(R.string.editor_show_in_files) to { runtime.openFiles(fs.parent(path)) },
                                    stringResource(R.string.editor_open_in_micro) to {
                                        fun openInMicro() {
                                            runtime.terminal("micro ${shellQuote(path)}", name)
                                            exit()
                                        }
                                        if (dirty) save(then = ::openInMicro) else openInMicro()
                                    },
                                ),
                                onDismiss = { menuOpen = false },
                            )
                        }
                    }
                }
            },
        ) {
            LeftToRight {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Gutter(state, { layout }, scroll, Modifier.fillMaxHeight())
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val viewport = maxWidth
                    val hScroll = rememberScrollState()
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .then(if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(hScroll))
                            .drawBehind {
                                val m = match ?: return@drawBehind
                                val l = layout ?: return@drawBehind
                                if (m.max > l.layoutInput.text.length) return@drawBehind
                                translate(top = -scroll.value.toFloat()) {
                                    drawPath(l.getPathForRange(m.min, m.max), Palette.accent.copy(alpha = 0.35f))
                                }
                            },
                    ) {
                        val prose = isProse(name)
                        BasicTextField(
                            state = state,
                            modifier =
                                Modifier
                                    .fillMaxHeight()
                                    .then(if (wrap) Modifier.fillMaxWidth() else Modifier.widthIn(min = viewport))
                                    .focusRequester(editorFocus),
                            // Arabic prose still reads right to left with TextAlign.Left.
                            textStyle = Mono.copy(fontSize = TextSize.Large, textAlign = TextAlign.Left),
                            keyboardOptions =
                                KeyboardOptions(
                                    capitalization = if (prose) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                                    autoCorrectEnabled = prose,
                                ),
                            lineLimits = TextFieldLineLimits.MultiLine(),
                            onTextLayout = { result -> layout = result() },
                            cursorBrush = SolidColor(Palette.accent),
                            scrollState = scroll,
                        )
                    }
                }
            }
            }
        }
        if (extraKeysWanted()) {
            EditorKeys(state, { layout }, indent, Modifier.padding(top = PanelGap)) { reveal(state.selection.end) }
        }
    }

    if (confirmClose) {
        val saveFocus = remember { FocusRequester() }
        DialogFrame(onDismiss = { confirmClose = false }, start = saveFocus) {
            BasicText(stringResource(R.string.editor_save_confirm, name), style = Mono.copy(fontSize = TextSize.Title))
            BasicText(stringResource(R.string.editor_save_confirm_message), style = Mono.copy(color = Palette.muted))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BracketAction(stringResource(R.string.editor_discard), Palette.red) {
                    confirmClose = false
                    exit()
                }
                Box(Modifier.focusRequester(saveFocus)) {
                    BracketAction(stringResource(R.string.editor_save), Palette.accent) {
                        confirmClose = false
                        save(then = ::exit)
                    }
                }
            }
        }
    }

    changedOutside?.let { changed ->
        ChangedOutsideDialog(
            name,
            onDismiss = { changedOutside = null },
            onOverwrite = {
                changedOutside = null
                save(overwrite = true, then = changed.afterSaving)
            },
            onReload = {
                changedOutside = null
                reload()
            },
        )
    }
}

private class ChangedOutside(
    val afterSaving: () -> Unit,
)

private const val DRAFT_DELAY_MS = 500L

@Composable
private fun ChangedOutsideDialog(
    name: String,
    onDismiss: () -> Unit,
    onOverwrite: () -> Unit,
    onReload: () -> Unit,
) {
    val reloadFocus = remember { FocusRequester() }
    DialogFrame(onDismiss = onDismiss, start = reloadFocus) {
        BasicText(stringResource(R.string.editor_changed, name), style = Mono.copy(fontSize = TextSize.Title))
        BasicText(stringResource(R.string.editor_changed_message), style = Mono.copy(color = Palette.muted))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            BracketAction(stringResource(R.string.editor_overwrite), Palette.red, onClick = onOverwrite)
            Box(Modifier.focusRequester(reloadFocus)) {
                BracketAction(stringResource(R.string.editor_reload), Palette.accent, onClick = onReload)
            }
        }
    }
}

@Composable
private fun Gutter(
    state: TextFieldState,
    layout: () -> TextLayoutResult?,
    scroll: ScrollState,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = GutterNumbers)
    val density = LocalDensity.current
    val style = Mono.copy(color = Palette.muted, fontSize = TextSize.Large)
    val starts by produceState(IntArray(0), state) {
        snapshotFlow { state.text }.conflate().map { lineStarts(it) }.flowOn(Dispatchers.Default).collect { value = it }
    }
    val digits = starts.size.toString().length
    val width = remember(digits, style, density) { with(density) { measurer.measure("0".repeat(digits), style).size.width.toDp() } + 8.dp }
    Canvas(modifier.width(width).reachLeft(GutterReach).clipToBounds()) {
        val l = layout() ?: return@Canvas
        val cursor = state.selection.start
        // The layout trails an edit by a frame; draw only lines it already has.
        val length = l.layoutInput.text.length
        val top = scroll.value.toFloat()
        val first = l.getLineStart(l.getLineForVerticalPosition(top))
        var i = starts.binarySearch(first).let { if (it >= 0) it else -it - 2 }.coerceAtLeast(0)
        val current = starts.binarySearch(cursor).let { if (it >= 0) it else -it - 2 }
        while (i < starts.size && starts[i] <= length) {
            val y = l.getLineTop(l.getLineForOffset(starts[i])) - top
            if (y > size.height) break
            val number = measurer.measure((i + 1).toString(), if (i == current) style.copy(color = Palette.accent) else style)
            drawText(number, topLeft = Offset(size.width - number.size.width - 8.dp.toPx(), y))
            i++
        }
    }
}

private val GutterReach = 4.dp

private const val GutterNumbers = 160

private fun Modifier.reachLeft(by: Dp) =
    layout { measurable, constraints ->
        val reach = by.roundToPx()
        val placeable = measurable.measure(constraints)
        layout((placeable.width - reach).coerceAtLeast(0), placeable.height) { placeable.place(-reach, 0) }
    }

private class EditorKey(
    val label: String,
    val icon: Painter? = null,
    val rotation: Float = 0f,
    val repeats: Boolean = false,
    val action: () -> Unit,
)

/** They never take the focus, so the keyboard stays up. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorKeys(
    state: TextFieldState,
    layout: () -> TextLayoutResult?,
    indent: String,
    modifier: Modifier,
    onMoved: () -> Unit,
) {
    fun moveTo(offset: Int) {
        state.edit { selection = TextRange(offset.coerceIn(0, length)) }
        onMoved()
    }

    fun vertical(down: Boolean) {
        val l = layout() ?: return
        val at = state.selection.end
        if (at > l.layoutInput.text.length) return
        val line = l.getLineForOffset(at)
        val target = line + if (down) 1 else -1
        when {
            target < 0 -> moveTo(0)
            target >= l.lineCount -> moveTo(state.text.length)
            else -> {
                val x = l.getHorizontalPosition(at, usePrimaryDirection = true)
                val y = (l.getLineTop(target) + l.getLineBottom(target)) / 2
                moveTo(l.getOffsetForPosition(Offset(x, y)))
            }
        }
    }

    val keys =
        listOf(
            EditorKey("tab") {
                val sel = state.selection
                state.edit {
                    replace(sel.min, sel.max, indent)
                    selection = TextRange(sel.min + indent.length)
                }
                onMoved()
            },
            EditorKey("home") {
                val text = state.text
                val at = state.selection.end
                val start = text.lastIndexOf('\n', at - 1) + 1
                var content = start
                while (content < text.length && (text[content] == ' ' || text[content] == '\t')) content++
                moveTo(if (at == content) start else content)
            },
            EditorKey(stringResource(R.string.editor_key_left), Icons.Chevron, -90f, repeats = true) {
                val sel = state.selection
                if (!sel.collapsed) moveTo(sel.min) else moveTo(sel.start - if (sel.start >= 2 && state.text[sel.start - 1].isLowSurrogate()) 2 else 1)
            },
            EditorKey(stringResource(R.string.editor_key_up), Icons.Chevron, 0f, repeats = true) { vertical(down = false) },
            EditorKey(stringResource(R.string.editor_key_down), Icons.Chevron, 180f, repeats = true) { vertical(down = true) },
            EditorKey(stringResource(R.string.editor_key_right), Icons.Chevron, 90f, repeats = true) {
                val sel = state.selection
                if (!sel.collapsed) moveTo(sel.max) else moveTo(sel.end + if (sel.end < state.text.length && state.text[sel.end].isHighSurrogate()) 2 else 1)
            },
            EditorKey("end") {
                val text = state.text
                val at = state.selection.end
                moveTo(text.indexOf('\n', at).let { if (it < 0) text.length else it })
            },
            EditorKey(stringResource(R.string.editor_key_undo), Icons.Undo, repeats = true) {
                state.undoState.undo()
                onMoved()
            },
            EditorKey(stringResource(R.string.editor_key_redo), Icons.Redo, repeats = true) {
                state.undoState.redo()
                onMoved()
            },
        )
    Row(
        modifier
            .fillMaxWidth()
            .frame(FrameWidth, Palette.border, Palette.background, radius = 12.dp)
            .padding(KeyGap)
            .height(KeyRowHeight),
    ) {
        for (key in keys) RepeatingKeyCap(key.label, key.icon, key.rotation, key.repeats, Modifier.weight(1f).fillMaxHeight().padding(KeyGap), key.action)
    }
}

@Composable
fun EditorHome(
    runtime: Runtime,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val fs = runtime.proot.guestFs
    val recent by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { EditorPrefs(context).recent.filter { runCatching { fs.host(it).isFile }.getOrDefault(false) } }
    }
    var newFile by remember { mutableStateOf(false) }

    fun open(path: String) {
        runtime.edit(path)
        onExit()
    }

    BackHandler(onBack = onExit)
    val close = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(Palette.background).panelInsets()) {
        PanelFrame(
            onClose = onExit,
            modifier = Modifier.holdsKeys(start = close),
            closeFocus = close,
            title = { PanelTitle(stringResource(R.string.editor_home_title)) },
            actions = {
                BracketAction(stringResource(R.string.editor_new), Palette.accent) { newFile = true }
                BracketAction(stringResource(R.string.editor_browse), Palette.muted) {
                    runtime.openFiles()
                    onExit()
                }
            },
            contentWidth = ReadingWidth,
        ) {
            SectionLabel(stringResource(R.string.editor_recent))
            if (recent.isEmpty()) {
                BasicText(stringResource(R.string.editor_recent_empty), Modifier.padding(vertical = 8.dp), style = Mono.copy(color = Palette.muted))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent) { path ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .frame(0.dp, Palette.accent, Palette.surface, radius = 12.dp)
                            .clickable { open(path) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(Icons.TextFile, null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(Palette.muted))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            BasicText(path.substringAfterLast('/'), style = Mono.copy(fontSize = TextSize.Item), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            BasicText(
                                fs.parent(path)?.replaceFirst(Regex("^/root(?=/|$)"), "~").orEmpty(),
                                style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                                maxLines = 1,
                                overflow = TextOverflow.MiddleEllipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (newFile) {
        TextDialog(
            stringResource(R.string.files_new_file),
            "/root/",
            stringResource(R.string.files_create),
            hint = stringResource(R.string.editor_new_file_hint),
            onDismiss = { newFile = false },
        ) { path ->
            newFile = false
            if (path.endsWith('/')) return@TextDialog
            open(fs.normalize(if (path.startsWith('/')) path else "/root/$path"))
        }
    }
}
