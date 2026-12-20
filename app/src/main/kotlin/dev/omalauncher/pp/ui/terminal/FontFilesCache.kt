package dev.omalauncher.pp.ui.terminal

import androidx.annotation.WorkerThread
import java.io.File

@WorkerThread
class FontFilesCache(
    location: () -> File,
) {
    private val file by lazy(location)

    fun read(
        family: String,
        stamp: String,
    ): List<String>? {
        val lines = runCatching { file.readLines() }.getOrNull() ?: return null
        if (lines.size < HEADER + 4 || lines[0] != FORMAT || lines[1] != family || lines[2] != stamp) return null
        return lines.drop(HEADER)
    }

    @Synchronized
    fun write(
        family: String,
        stamp: String,
        files: List<String>,
    ) {
        if (files.size < 4 || (listOf(family, stamp) + files).any { '\n' in it || '\r' in it }) return
        runCatching {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            part.writeText((listOf(FORMAT, family, stamp) + files).joinToString("\n", postfix = "\n"))
            if (!part.renameTo(file)) part.delete()
        }
    }

    private companion object {
        const val FORMAT = "omalauncher-terminal-fonts 1"
        const val HEADER = 3
    }
}
