package dev.omalauncher.ui.files

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
import dev.omalauncher.storage.extension
import dev.omalauncher.storage.mimeOf

internal object FileClipboard {
    var paths by mutableStateOf<List<String>>(emptyList())
    var cut by mutableStateOf(false)
}

internal val TEXT_EXTENSIONS =
    setOf(
        "txt", "md", "conf", "cfg", "ini", "toml", "yml", "yaml", "json", "jsonc", "xml", "sh", "bash", "zsh", "fish",
        "py", "js", "ts", "kt", "kts", "java", "c", "h", "cpp", "rs", "go", "lua", "rb", "pl", "css", "html", "desktop",
        "log", "csv", "service", "rules", "list", "gitignore", "patch", "diff", "vim", "el", "owl",
    )

internal fun isImage(name: String) = mimeOf(name)?.startsWith("image/") == true

internal fun isText(
    name: String,
    file: File,
): Boolean {
    val ext = extension(name)
    if (ext in TEXT_EXTENSIONS || mimeOf(name)?.startsWith("text/") == true) return true
    if (ext.isNotEmpty() && !name.startsWith('.')) return false
    if (file.length() > 1 shl 20) return false
    return runCatching { file.inputStream().use { s -> ByteArray(4096).let { b -> val n = s.read(b); n <= 0 || (0 until n).none { b[it] == 0.toByte() } } } }
        .getOrDefault(false)
}

internal class FileDates(
    context: Context,
) {
    private val thisYear = DateFormat.format("yyyy", System.currentTimeMillis()).toString()

    // The order a language writes a date in: "Nov 16" in English, "11月16日" in Japanese.
    private val sameYear = DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMd")
    private val otherYear = DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMd")
    private val time = DateFormat.getTimeFormat(context)

    fun format(millis: Long): String {
        val pattern = if (DateFormat.format("yyyy", millis).toString() == thisYear) sameYear else otherYear
        return "${DateFormat.format(pattern, millis)}, ${time.format(millis)}"
    }
}
