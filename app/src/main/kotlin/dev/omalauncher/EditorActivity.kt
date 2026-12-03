package dev.omalauncher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.compose.ui.graphics.toArgb
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.files.EditorHome
import dev.omalauncher.ui.files.EditorScreen
import java.io.File

/** `omarchy-edit` waits on its reply FIFO until the file closes, which is what makes `git commit` wait for the message. */
class EditorActivity : InstantActivity() {
    private val waiting = mutableListOf<String>()

    override fun create(savedInstanceState: Bundle?) {
        val path = intent.data?.path?.takeIf { it.startsWith('/') }
        intent.getStringExtra(EXTRA_DONE)?.let(waiting::add)
        val widgetFile = if (intent.data?.scheme == "widget") {
            val file = path?.removePrefix("/") ?: return close()
            if (file.contains('/') || !file.endsWith(".owl")) return close()
            File(runtime.widgets.dir, file).takeIf { it.isFile && it.canonicalFile.parentFile == runtime.widgets.dir.canonicalFile }
                ?: return close()
        } else null
        if (widgetFile == null && !runtime.bootstrap.wanted) return close()
        val name = path?.substringAfterLast('/') ?: getString(R.string.editor_title)
        setTaskDescription(ActivityManager.TaskDescription(name, null, Palette.background.toArgb()))
        setInstantContent {
            if (path == null) {
                EditorHome(runtime, onExit = ::close)
            } else {
                EditorScreen(runtime, path, onFallback = { if (widgetFile == null) fallBack(path) else close() }, onExit = ::close, widgetFile = widgetFile)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_DONE)?.let(waiting::add)
    }

    override fun onDestroy() {
        if (isFinishing) answer("ok")
        super.onDestroy()
    }

    private fun close() {
        answer("ok")
        closeInstantly()
    }

    private fun fallBack(path: String) {
        if (waiting.isNotEmpty()) {
            answer("micro")
        } else {
            runtime.terminal("micro ${shellQuote(path)}", path.substringAfterLast('/'))
        }
        closeInstantly()
    }

    /** An `omarchy-edit` interrupted with Ctrl+C left no reader: a non-blocking open of its FIFO fails. */
    private fun answer(reply: String) {
        for (fifo in waiting) {
            try {
                val fd = Os.open(fifo, OsConstants.O_WRONLY or OsConstants.O_NONBLOCK, 0)
                try {
                    Os.write(fd, "$reply\n".toByteArray(), 0, reply.length + 1)
                } finally {
                    Os.close(fd)
                }
            } catch (e: ErrnoException) {
            }
        }
        waiting.clear()
    }

    companion object {
        private const val EXTRA_DONE = "done"

        fun widgetIntent(context: Context, name: String): Intent =
            Intent(context, EditorActivity::class.java)
                .setData(Uri.Builder().scheme("widget").appendPath(name).build())

        fun intent(
            context: Context,
            path: String?,
            done: String? = null,
        ): Intent =
            Intent(context, EditorActivity::class.java)
                // With documentLaunchMode, the data names the document: one task per file.
                .setData(Uri.Builder().scheme("guest").path(path.orEmpty()).build())
                .putExtra(EXTRA_DONE, done)
    }
}
