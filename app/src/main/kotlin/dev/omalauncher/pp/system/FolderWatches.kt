package dev.omalauncher.pp.system

import android.os.FileObserver
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Android's FileObserver keeps one observer per folder in a process: a second one takes the first one's events,
 * and stopping either ends the watch for both (#499).
 */
class FolderWatches(
    private val idOf: (File) -> Any?,
    private val observe: (File, (Int, String?) -> Unit) -> AutoCloseable,
) {
    private class Shared(
        val id: Any,
    ) {
        val listeners = CopyOnWriteArrayList<(Int, String?) -> Unit>()
        var observer: AutoCloseable? = null
    }

    private val shared = HashMap<Any, Shared>()

    inner class Watch internal constructor(
        private val id: Any,
        private val listener: (Int, String?) -> Unit,
    ) : AutoCloseable {
        fun covers(folder: File): Boolean = synchronized(shared) { shared[id]?.listeners?.contains(listener) == true } && idOf(folder) == id

        override fun close() {
            synchronized(shared) {
                val folder = shared[id] ?: return
                if (folder.listeners.remove(listener) && folder.listeners.isEmpty()) {
                    shared.remove(id)
                    folder.observer?.close()
                }
            }
        }
    }

    fun watch(
        folder: File,
        listener: (event: Int, name: String?) -> Unit,
    ): Watch? {
        synchronized(shared) {
            val id = idOf(folder) ?: return null
            val own = { event: Int, name: String? -> listener(event, name) }
            val at = shared.getOrPut(id) { Shared(id) }
            at.listeners += own
            if (at.observer == null) at.observer = observe(folder) { event, name -> dispatch(at, event, name) }
            return Watch(id, own)
        }
    }

    private fun dispatch(
        from: Shared,
        event: Int,
        name: String?,
    ) {
        if (event and GONE != 0) {
            synchronized(shared) {
                if (shared[from.id] === from) shared.remove(from.id)
                from.observer?.close()
            }
        }
        for (listener in from.listeners) listener(event, name)
    }

    companion object {
        private const val IN_IGNORED = 0x8000

        const val GONE = FileObserver.DELETE_SELF or IN_IGNORED

        private const val CHANGES =
            FileObserver.CLOSE_WRITE or FileObserver.MODIFY or FileObserver.MOVED_TO or FileObserver.MOVED_FROM or
                FileObserver.CREATE or FileObserver.DELETE or FileObserver.DELETE_SELF

        val ofApp = FolderWatches(::inode, ::observeFolder)

        private fun inode(folder: File): Any? =
            try {
                Os.stat(folder.path).let { if (OsConstants.S_ISDIR(it.st_mode)) it.st_dev to it.st_ino else null }
            } catch (e: ErrnoException) {
                null
            }

        private fun observeFolder(
            folder: File,
            onEvent: (Int, String?) -> Unit,
        ): AutoCloseable {
            val observer =
                object : FileObserver(folder, CHANGES) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) = onEvent(event, path)
                }
            observer.startWatching()
            return AutoCloseable { observer.stopWatching() }
        }
    }
}
