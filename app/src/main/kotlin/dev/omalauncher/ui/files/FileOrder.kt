package dev.omalauncher.ui.files

import android.content.Context
import androidx.core.content.edit
import dev.omalauncher.linux.GuestEntry
import dev.omalauncher.storage.extension

internal enum class FileSort(
    val key: String,
    val startsDescending: Boolean,
) {
    NAME("name", false),
    KIND("kind", false),
    MODIFIED("modified", true),
    SIZE("size", true),
}

internal data class FileOrder(
    val sort: FileSort = FileSort.NAME,
    val descending: Boolean = sort.startsDescending,
) {
    fun picked(next: FileSort) = if (next == sort) copy(descending = !descending) else FileOrder(next)

    fun sorted(entries: List<GuestEntry>): List<GuestEntry> {
        val ascending =
            when (sort) {
                FileSort.NAME -> byName
                FileSort.KIND -> compareBy { if (it.isDir) "" else extension(it.name) }
                FileSort.MODIFIED -> compareBy { it.modified }
                FileSort.SIZE -> compareBy { if (it.isDir) 0 else it.size }
            }
        return entries.sortedWith(
            compareBy<GuestEntry> { !it.isDir }
                .thenBy { sort == FileSort.MODIFIED && it.modified <= 0 }
                .then(if (descending) ascending.reversed() else ascending)
                .then(byName),
        )
    }

    private companion object {
        val byName = compareBy<GuestEntry> { it.name.lowercase() }
    }
}

internal class FilesPrefs(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("files", Context.MODE_PRIVATE)

    var order: FileOrder
        get() {
            val sort = FileSort.entries.firstOrNull { it.key == prefs.getString("sort", null) } ?: return FileOrder()
            return FileOrder(sort, prefs.getBoolean("descending", sort.startsDescending))
        }
        set(value) =
            prefs.edit {
                putString("sort", value.sort.key)
                putBoolean("descending", value.descending)
            }
}
