package dev.omalauncher.ui.store

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.widgets.lang.OwlKind

internal data class EntryRef(
    val kind: OwlKind,
    val id: String,
)

internal class StoreNav {
    var open by mutableStateOf<EntryRef?>(null)
        private set
    var author by mutableStateOf<String?>(null)
        private set
    private var authorOpenedFrom: EntryRef? = null

    fun openEntry(entry: EntryRef) {
        open = entry
    }

    fun openAuthor(
        name: String,
        from: EntryRef,
        wide: Boolean,
    ) {
        if (author != name) {
            author = name
            authorOpenedFrom = from
        }
        open = from.takeIf { wide }
    }

    fun canGoBack(wide: Boolean) = author != null || (open != null && !wide)

    fun back(wide: Boolean) {
        if (author != null && (wide || open == null)) {
            author = null
            open = authorOpenedFrom
        } else {
            open = null
        }
    }
}
