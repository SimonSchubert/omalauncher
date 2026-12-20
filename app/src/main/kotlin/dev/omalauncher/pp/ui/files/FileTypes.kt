package dev.omalauncher.pp.ui.files

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.Locale
import dev.omalauncher.pp.storage.extension
import dev.omalauncher.pp.storage.mimeOf

internal object FileClipboard {
    var paths by mutableStateOf<List<String>>(emptyList())
    var cut by mutableStateOf(false)
}

internal fun isImage(name: String) = mimeOf(name)?.startsWith("image/") == true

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
