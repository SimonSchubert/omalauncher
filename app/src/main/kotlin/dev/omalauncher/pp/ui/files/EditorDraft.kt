package dev.omalauncher.pp.ui.files

import dev.omalauncher.pp.widgets.lang.sha256Hex
import android.content.Context
import dev.omalauncher.pp.upgrade.writeAtomically
import java.io.File

internal data class Unsaved(
    val text: String,
    val version: String,
)

internal class EditorDraft(
    private val file: File,
) {
    private var closed = false

    @Synchronized
    fun keep(unsaved: Unsaved) {
        if (closed) return
        writeAtomically(file, "${unsaved.version}\n${unsaved.text}".toByteArray())
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    @Synchronized
    fun close() {
        closed = true
        file.delete()
    }

    @Synchronized
    fun restore(
        path: String,
        onDisk: EditorFile.Text,
    ): Unsaved? {
        if (!file.exists()) return null
        val (version, text) = file.readText().split('\n', limit = 2).takeIf { it.size == 2 } ?: return null
        val belongsToAnEarlierFile = isTransient(path) && version != onDisk.version
        if (text == onDisk.text || belongsToAnEarlierFile) {
            file.delete()
            return null
        }
        return Unsaved(text, version)
    }

    companion object {
        fun of(
            context: Context,
            path: String,
        ) = EditorDraft(context.noBackupFilesDir.resolve("editor-drafts").resolve(sha256Hex(path.toByteArray())))
    }
}

internal fun changedSince(
    file: File,
    version: String,
): Boolean {
    if (!file.exists()) return false
    if (file.length() > EDITOR_MAX_BYTES) return true
    return sha256Hex(file.readBytes()) != version
}
