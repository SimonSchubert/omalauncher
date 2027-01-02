package dev.omalauncher.ui.files

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import dev.omalauncher.storage.PhoneFolders
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.GuestEntry
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.storage.GuestDocumentsProvider
import dev.omalauncher.storage.fileError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import dev.omalauncher.ui.ConfirmDialog
import dev.omalauncher.ui.Icons
import dev.omalauncher.ui.ImageViewer
import dev.omalauncher.ui.Mono
import dev.omalauncher.theme.Palette
import dev.omalauncher.ui.PanelFrame
import dev.omalauncher.ui.panelInsets
import dev.omalauncher.ui.PanelIcon
import dev.omalauncher.ui.PanelSearchField
import dev.omalauncher.ui.PanelTitle
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextDialog
import dev.omalauncher.ui.holdsKeys
import dev.omalauncher.ui.passesKeys
import dev.omalauncher.ui.settings.rememberAddPhoneFolder
import dev.omalauncher.ui.takesPassedKeys
import dev.omalauncher.storage.PhoneStorage
import dev.omalauncher.storage.mimeOf

@Composable
fun FilesScreen(
    runtime: Runtime,
    startPath: String,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val fs = remember(runtime) { FilesFs(runtime.proot.guestFs, runtime.phoneFolders) }
    val addFolder = rememberAddPhoneFolder(runtime.phoneFolders)
    val scope = rememberCoroutineScope()

    val phoneFolders by produceState(emptyList<PhoneFolders.Folder>(), runtime.phoneFolders.changes) {
        value = withContext(Dispatchers.IO) { runCatching { runtime.phoneFolders.folders() }.getOrDefault(emptyList()) }
    }
    var asked by remember(startPath) { mutableStateOf(fs.normalize(startPath)) }
    var allFiles by remember { mutableStateOf(PhoneStorage.hasAllFiles()) }
    // Without all files access, /sdcard's view of a granted folder has only what Linux saved there.
    val path = (if (allFiles) null else FilesFs.viaGrant(asked, phoneFolders.mapNotNull { f -> f.storagePath?.let { it to f.name } })) ?: asked
    val history = remember(startPath) { mutableStateListOf<String>() }
    var showHidden by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateListOf<String>() }
    var reload by remember { mutableIntStateOf(0) }
    var viewing by remember { mutableStateOf<File?>(null) }
    var dialog by remember { mutableStateOf<FileDialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<Job?>(null) }
    val dates = remember(context, LocalConfiguration.current) { FileDates(context) }
    val atPhoneFolders = path == FilesFs.PHONE + "/"

    val entries by produceState<List<GuestEntry>?>(null, path, showHidden, reload, runtime.phoneFolders.changes) {
        value = withContext(Dispatchers.IO) { runCatching { fs.list(path, showHidden) }.getOrDefault(emptyList()) }
    }
    LifecycleStartEffect(Unit) {
        allFiles = PhoneStorage.hasAllFiles()
        reload++
        onStopOrDispose {}
    }
    val shown = remember(entries, query) { entries?.filter { e -> query.isNullOrBlank() || query!!.lowercase() in e.name.lowercase() } }
    val listState = rememberLazyListState()
    LaunchedEffect(path) { listState.scrollToItem(0) }
    var landing by remember { mutableStateOf<String?>(null) }
    var scrollTo by remember { mutableStateOf<String?>(null) }
    val land = remember { FocusRequester() }
    val rows = remember { FocusRequester() }
    LaunchedEffect(shown) {
        val i = shown?.indexOfFirst { it.path == scrollTo } ?: -1
        if (i < 0) return@LaunchedEffect
        scrollTo = null
        listState.scrollToItem(i)
    }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun landIn(
        to: String,
        from: String,
    ) {
        val dir = to.trimEnd('/') + "/"
        landing = if (from.startsWith(dir)) dir + from.removePrefix(dir).substringBefore('/') else null
        scrollTo = landing
    }

    fun navigate(to: String) {
        landIn(to, path)
        history += path
        asked = to
        query = null
        selected.clear()
    }

    var naming by remember { mutableStateOf(false) }

    fun operate(block: () -> Unit) {
        scope.launch {
            val error = withContext(Dispatchers.IO) { runCatching(block).exceptionOrNull() }
            if (error != null) toast(resources.fileError(error))
            selected.clear()
            reload++
        }
    }

    fun <T> nameIt(
        block: () -> T,
        done: (T) -> Unit = {},
    ) {
        if (naming) return
        naming = true
        val asked = dialog
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(block) }
            naming = false
            result.onFailure { toast(resources.fileError(it)) }
            result.onSuccess {
                if (dialog === asked) dialog = null
                selected.clear()
                done(it)
            }
            reload++
        }
    }

    fun openUri(
        uri: Uri,
        name: String,
        share: Boolean,
        mime: String = mimeOf(name) ?: "*/*",
        write: Boolean = false,
    ) {
        val intent =
            if (share) {
                Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            } else {
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (write) intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try {
            context.startActivity(Intent.createChooser(intent, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast(resources.getString(R.string.files_no_app, name))
        }
    }

    fun openWithAndroid(file: File, share: Boolean = false) {
        // A file outside the folders in file_paths.xml (a link out of them) has no uri.
        val uri =
            try {
                FileProvider.getUriForFile(context, context.packageName + ".files", file)
            } catch (e: IllegalArgumentException) {
                return toast(resources.getString(R.string.files_cant_hand_over, file.name))
            }
        openUri(uri, file.name, share)
    }

    fun edit(entry: GuestEntry) = runtime.edit(entry.path)

    /** Null for a link out of Linux, like one into /proc, which Linux sees and Files doesn't. */
    suspend fun hostFile(entry: GuestEntry): File? =
        try {
            withContext(Dispatchers.IO) { fs.host(entry.path).also { if (!it.exists()) throw IOException(resources.getString(R.string.files_leads_to_nothing)) } }
        } catch (e: IOException) {
            toast(resources.getString(R.string.files_cant_open, entry.name, resources.fileError(e)))
            null
        }

    fun handOver(entry: GuestEntry, share: Boolean) {
        scope.launch {
            if (!fs.isPhone(entry.path)) return@launch hostFile(entry)?.let { openWithAndroid(it, share) } ?: Unit
            val uri = withContext(Dispatchers.IO) { runCatching { fs.uri(entry.path) }.getOrNull() }
            if (uri == null) toast(resources.getString(R.string.files_cant_hand_over, entry.name)) else openUri(uri, entry.name, share)
        }
    }

    fun handOverDirectory(entry: GuestEntry) {
        scope.launch {
            val uri =
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (fs.isPhone(entry.path)) {
                            fs.uri(entry.path) ?: throw IOException(entry.name)
                        } else {
                            if (!fs.host(entry.path).isDirectory) throw IOException(entry.name)
                            GuestDocumentsProvider.uriFor(context, fs.resolve(entry.path))
                        }
                    }.getOrNull()
                }
            if (uri == null) {
                toast(resources.getString(R.string.files_cant_hand_over, entry.name))
            } else {
                openUri(
                    uri,
                    entry.name,
                    share = false,
                    mime = DocumentsContract.Document.MIME_TYPE_DIR,
                    write = fs.isPhone(entry.path),
                )
            }
        }
    }

    fun open(entry: GuestEntry) {
        if (fs.isPhone(entry.path)) return if (entry.isDir) navigate(fs.resolve(entry.path)) else handOver(entry, share = false)
        if (opening?.isActive == true) return
        opening =
            scope.launch {
                if (entry.isDir) return@launch navigate(withContext(Dispatchers.IO) { runCatching { fs.resolve(entry.path) }.getOrDefault(entry.path) })
                val file = hostFile(entry) ?: return@launch
                when {
                    isImage(entry.name) -> viewing = file
                    withContext(Dispatchers.IO) { isText(entry.name, file) } -> edit(entry)
                    else -> openWithAndroid(file)
                }
            }
    }

    BackHandler {
        when {
            viewing != null -> viewing = null
            selected.isNotEmpty() -> selected.clear()
            query != null -> query = null
            history.isNotEmpty() -> {
                landIn(history.last(), path)
                asked = history.removeAt(history.lastIndex)
                selected.clear()
            }
            else -> onExit()
        }
    }

    Box(Modifier.fillMaxSize().background(Palette.background).panelInsets()) {
        val q = query
        val close = remember { FocusRequester() }
        PanelFrame(
            modifier = Modifier.holdsKeys(start = close),
            closeFocus = close,
            onClose = {
                when {
                    selected.isNotEmpty() -> selected.clear()
                    q != null -> query = null
                    else -> onExit()
                }
            },
            title = {
                when {
                    selected.isNotEmpty() -> PanelTitle(stringResource(R.string.files_selected, selected.size))
                    q != null -> PanelSearchField(q, { query = it }, stringResource(R.string.files_filter_hint))
                    else ->
                        PanelTitle(
                            when (path) {
                                "/" -> "/"
                                "/root" -> stringResource(R.string.files_home)
                                FilesFs.PHONE + "/" -> stringResource(R.string.files_place_phone_folders)
                                else -> path.substringAfterLast('/')
                            },
                        )
                }
            },
            actions = {
                if (selected.isEmpty() && q == null) {
                    PanelIcon(Icons.Search, stringResource(R.string.files_search)) { query = "" }
                    Box {
                        PanelIcon(Icons.More, stringResource(R.string.files_more)) { menuOpen = true }
                        if (menuOpen) {
                            MenuPopup(
                                listOfNotNull(
                                    (stringResource(R.string.files_new_file) to { dialog = FileDialog.NewFile }).takeIf { !atPhoneFolders },
                                    (stringResource(R.string.files_new_folder) to { dialog = FileDialog.NewFolder }).takeIf { !atPhoneFolders },
                                    (stringResource(R.string.files_add_phone_folder) to addFolder).takeIf { fs.isPhone(path) },
                                    stringResource(if (showHidden) R.string.files_hide_hidden else R.string.files_show_hidden) to { showHidden = !showHidden },
                                    (stringResource(R.string.files_open_terminal) to { runtime.terminal("cd ${shellQuote(path)} && exec bash", "Terminal") }).takeIf { !fs.isPhone(path) },
                                ),
                                onDismiss = { menuOpen = false },
                            )
                        }
                    }
                }
            },
            contentWidth = ReadingWidth,
        ) {
            Breadcrumbs(path, onNavigate = ::navigate)
            Places(path, phoneFolders.map { it.name }, exists = fs::isDir, onNavigate = ::navigate)
            Spacer(Modifier.height(4.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    shown == null -> {}
                    shown.isEmpty() ->
                        BasicText(
                            stringResource(
                                when {
                                    !query.isNullOrBlank() -> R.string.files_no_matches
                                    atPhoneFolders -> R.string.files_no_phone_folders
                                    else -> R.string.files_empty_folder
                                },
                            ),
                            Modifier.align(Alignment.Center),
                            style = Mono.copy(color = Palette.muted),
                        )
                    else -> {
                        val rowKeys = remember(shown) { uniqueKeys(shown.map { it.path }) }
                        val landAt = shown.indexOfFirst { it.path == landing }.coerceAtLeast(0)
                        LazyColumn(Modifier.focusRequester(rows).focusGroup(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(shown, key = { i, _ -> rowKeys[i] }) { i, entry ->
                                FileRow(
                                    modifier = (if (i == landAt) Modifier.focusRequester(land).takesPassedKeys() else Modifier).passesKeys(land, rows),
                                    entry = entry,
                                    dates = dates,
                                    selected = entry.path in selected,
                                    onClick = {
                                        if (selected.isEmpty()) {
                                            open(entry)
                                        } else if (!selected.remove(entry.path)) {
                                            selected += entry.path
                                        }
                                    },
                                    onLongClick = { if (entry.path !in selected && !atPhoneFolders) selected += entry.path },
                                )
                            }
                        }
                    }
                }
            }

            val clip = FileClipboard.paths
            val paste = remember { FocusRequester() }
            if (selected.isNotEmpty()) {
                val single = entries?.firstOrNull { it.path == selected.singleOrNull() }
                val singleIsText by produceState(false, single?.path) {
                    value = single?.takeIf { !it.isDir && !fs.isPhone(it.path) }?.let { s -> withContext(Dispatchers.IO) { runCatching { isText(s.name, fs.host(s.path)) }.getOrDefault(false) } } == true
                }
                SelectionBar(
                    Modifier.passesKeys(paste, land, rows),
                    onSelectAll = {
                        selected.clear()
                        selected += shown.orEmpty().map { it.path }
                    },
                    onCopy = {
                        FileClipboard.paths = selected.toList()
                        FileClipboard.cut = false
                        selected.clear()
                    },
                    onCut = {
                        FileClipboard.paths = selected.toList()
                        FileClipboard.cut = true
                        selected.clear()
                    },
                    onDelete = { dialog = FileDialog.Delete(selected.toList()) },
                    onRename = single?.let { { dialog = FileDialog.Rename(it) } },
                    onShare = single?.takeIf { !it.isDir }?.let { { handOver(it, share = true) } },
                    onOpenWith = single?.takeIf { !it.isDir }?.let { { handOver(it, share = false) } },
                    onOpenInApp = single?.takeIf { it.isDir }?.let { { handOverDirectory(it) } },
                    onEdit = single?.takeIf { singleIsText }?.let { { edit(it) } },
                )
            } else if (clip.isNotEmpty()) {
                PasteBar(
                    Modifier.passesKeys(land, rows),
                    paste,
                    count = clip.size,
                    cut = FileClipboard.cut,
                    onCancel = { FileClipboard.paths = emptyList() },
                    onPaste = {
                        val cut = FileClipboard.cut
                        FileClipboard.paths = emptyList()
                        operate { fs.paste(clip, path, move = cut) }
                    },
                )
            }
        }
    }

    viewing?.let { file -> ImageViewer(file, onClose = { viewing = null }) }

    when (val d = dialog) {
        null -> {}
        FileDialog.NewFile ->
            TextDialog(stringResource(R.string.files_new_file), "", stringResource(R.string.files_create), onDismiss = { dialog = null }) { name ->
                nameIt({ fs.createFile(path, name) }) { made -> if (!fs.isPhone(made)) runtime.edit(made) }
            }
        FileDialog.NewFolder ->
            TextDialog(stringResource(R.string.files_new_folder), "", stringResource(R.string.files_create), onDismiss = { dialog = null }) { name ->
                nameIt({ fs.mkdir(path, name) })
            }
        is FileDialog.Rename ->
            TextDialog(stringResource(R.string.files_rename), d.entry.name, stringResource(R.string.files_rename), onDismiss = { dialog = null }) { name ->
                nameIt({ fs.rename(d.entry.path, name) })
            }
        is FileDialog.Delete -> {
            val title =
                if (d.paths.size == 1) {
                    stringResource(R.string.files_delete_one, d.paths[0].substringAfterLast('/'))
                } else {
                    pluralStringResource(R.plurals.files_delete_items, d.paths.size, d.paths.size)
                }
            ConfirmDialog(title, stringResource(R.string.files_delete_message), stringResource(R.string.files_delete), onDismiss = { dialog = null }) {
                dialog = null
                operate { d.paths.forEach(fs::delete) }
            }
        }
    }
}

private sealed interface FileDialog {
    data object NewFile : FileDialog

    data object NewFolder : FileDialog

    data class Rename(
        val entry: GuestEntry,
    ) : FileDialog

    data class Delete(
        val paths: List<String>,
    ) : FileDialog
}
