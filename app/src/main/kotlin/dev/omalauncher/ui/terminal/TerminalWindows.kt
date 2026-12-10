package dev.omalauncher.ui.terminal

import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import dev.omalauncher.linux.Agent
import dev.omalauncher.linux.Proot
import dev.omalauncher.terminal.TerminalSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Android may make an activity again while it's in Recents: a window outlives that. */
@MainThread
class TerminalWindows(
    private val proot: Proot,
    private val scope: CoroutineScope,
    private val fontFiles: FontFilesCache,
) {
    class Window internal constructor(
        val id: String,
        val command: String?,
        val name: String,
        val agent: Agent?,
        val ownSize: Double?,
    ) {
        var session: TerminalSession? = null
            internal set

        var ended = false
            internal set

        var onEnd: (() -> Unit)? = null
    }

    private val open = HashMap<String, Window>()

    /** Ids are per process, as WindowManager's handles: a Recents card from before a restart finds no window. */
    private val process = System.currentTimeMillis().toString(36)
    private var next = 0

    fun add(
        command: String?,
        name: String,
        agent: Agent?,
        ownSize: Double?,
    ): Window = Window("$process-${next++}", command, name, agent, ownSize).also { open[it.id] = it }

    operator fun get(id: String?): Window? = open[id]

    fun withoutCard(
        command: String?,
        name: String,
        shown: Set<String>,
    ): Window? = open.values.firstOrNull { it.command == command && it.name == name && it.session != null && it.id !in shown }

    fun window(name: String): Window? = open.values.firstOrNull { it.name == name }

    fun start(
        window: Window,
        cols: Int,
        rows: Int,
        cellWidth: Int,
        cellHeight: Int,
    ): TerminalSession =
        TerminalSession
            .guest(proot, window.command, cols, rows, cellWidth, cellHeight, onExit = { main.post { end(window) } })
            .also { window.session = it }

    private val main = Handler(Looper.getMainLooper())

    /** Hangs its terminal up, as closing foot's window does. */
    fun close(window: Window) {
        open.remove(window.id)
        window.session?.close()
    }

    private fun end(window: Window) {
        if (window.ended) return
        window.ended = true
        open.remove(window.id)
        window.onEnd?.invoke() ?: window.session?.close()
    }

    private val faces = FacesByFamily(scope, Dispatchers.IO, ::loadFaces)

    suspend fun faces(family: String): TerminalFaces = faces.get(family)

    @WorkerThread
    private fun loadFaces(family: String): FacesByFamily.Loaded<TerminalFaces> {
        val stamp = TerminalFaces.stamp(proot)
        val cached = fontFiles.read(family, stamp)?.takeIf { files -> files.all { it.isEmpty() || proot.hostFile(it).isFile } }
        if (cached != null) {
            val faces = TerminalFaces.build(proot, family, cached)
            if (faces !== TerminalFaces.Fallback) {
                scope.launch(Dispatchers.IO) {
                    delay(FONT_REFRESH_DELAY_MS)
                    val files = TerminalFaces.ask(proot, family) ?: return@launch
                    val after = TerminalFaces.stamp(proot)
                    if (files != cached || after != stamp) fontFiles.write(family, after, files)
                }
                return FacesByFamily.Loaded(faces, answered = true)
            }
        }
        val files = TerminalFaces.ask(proot, family) ?: return FacesByFamily.Loaded(TerminalFaces.Fallback, answered = false)
        val faces = TerminalFaces.build(proot, family, files)
        if (faces !== TerminalFaces.Fallback) fontFiles.write(family, TerminalFaces.stamp(proot), files)
        return FacesByFamily.Loaded(faces, answered = true)
    }

    companion object {
        /** `omarchy://terminal/<id>`; foot windows' is "window". */
        const val HOST = "terminal"

        private const val FONT_REFRESH_DELAY_MS = 5_000L
    }
}
