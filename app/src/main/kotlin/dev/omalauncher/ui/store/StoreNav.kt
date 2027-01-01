package dev.omalauncher.ui.store

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.widgets.lang.OwlKind
import dev.omalauncher.widgets.market.EntryRef
import dev.omalauncher.widgets.market.StoreLink

internal class StoreNav(
    link: StoreLink? = null,
) {
    var open by mutableStateOf((link as? StoreLink.Entry)?.entry)
        private set
    var author by mutableStateOf((link as? StoreLink.Author)?.name)
        private set
    var theme by mutableStateOf<String?>(null)
        private set
    private var authorOpenedFrom: EntryRef? = null

    fun openEntry(entry: EntryRef) {
        open = entry
        theme = null
    }

    fun openTheme(key: String) {
        theme = key
        open = null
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
        theme = null
    }

    fun canGoBack(wide: Boolean) = author != null || ((open != null || theme != null) && !wide)

    fun closeMissing(
        kind: OwlKind,
        ids: Set<String>,
    ): String? {
        val missing = open?.takeIf { it.kind == kind && it.id !in ids } ?: return null
        open = null
        return missing.id
    }

    fun leaveAuthor() {
        author = null
        open = authorOpenedFrom
        theme = null
    }

    fun back(wide: Boolean) {
        if (author != null && (wide || (open == null && theme == null))) {
            leaveAuthor()
        } else {
            open = null
            theme = null
        }
    }
}
