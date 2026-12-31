package dev.omalauncher.widgets.market

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

sealed interface StoreLink {
    val url: String

    data class Entry(
        val entry: EntryRef,
    ) : StoreLink {
        override val url get() = "$PAGE?$ENTRY=${entry.folder}"
    }

    data class Author(
        val name: String,
    ) : StoreLink {
        override val url get() = "$PAGE?$AUTHOR=$name"
    }

    companion object {
        const val PATH = "/omarchy-widgets/s"
        private const val PAGE = "https://${Share.HOST}$PATH/"
        private const val ENTRY = "entry"
        private const val AUTHOR = "author"

        fun of(url: String): StoreLink? {
            val uri =
                try {
                    URI(url)
                } catch (e: URISyntaxException) {
                    return null
                }
            if (uri.scheme != "https" || uri.host != Share.HOST || uri.path.orEmpty().trimEnd('/') != PATH) return null
            for (part in uri.rawQuery.orEmpty().split('&')) {
                val value = runCatching { URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrNull() ?: continue
                when (part.substringBefore('=')) {
                    ENTRY -> return EntryRef.of(value)?.let(::Entry)
                    AUTHOR -> return value.takeIf { it.matches(Catalog.AUTHOR) }?.let(::Author)
                }
            }
            return null
        }
    }
}
