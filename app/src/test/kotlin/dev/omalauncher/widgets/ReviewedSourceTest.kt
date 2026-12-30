package dev.omalauncher.widgets

import dev.omalauncher.R
import dev.omalauncher.widgets.lang.sha256Hex
import dev.omalauncher.widgets.market.CatalogEntry
import dev.omalauncher.widgets.market.FacePage
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewedSourceTest {
    private val files = mapOf("faces/ann/day/face.owl" to "face \"day\" { }", "faces/ann/day/face.2.owl" to "face \"night\" { }")

    private val entry =
        files.entries.toList().let { (first, second) ->
            CatalogEntry(
                id = "ann/day",
                name = "day",
                author = "ann",
                version = "1.0",
                description = "",
                license = "MIT",
                path = first.key,
                sha256 = sha(first.value),
                size = null,
                requires = emptyMap(),
                commands = emptyList(),
                preview = null,
                pages = listOf(FacePage(second.key, sha(second.value))),
            )
        }

    private fun sha(text: String) = sha256Hex(text.toByteArray())

    @Test fun everyPageIsShown() =
        assertEquals(
            StoreSource.Loaded(listOf(SourceFile("face.owl", "face \"day\" { }"), SourceFile("face.2.owl", "face \"night\" { }"))),
            reviewedSource(entry) { files.getValue(it).toByteArray() },
        )

    @Test fun aFileThatIsntTheReviewedOneIsntShown() =
        assertEquals(StoreSource.Failed(StoreMessage(R.string.store_download_mismatch)), reviewedSource(entry) { "other".toByteArray() })

    @Test fun aFailedDownloadNamesTheFile() =
        assertEquals(StoreSource.Failed(StoreMessage(R.string.store_share_unreadable, "face.owl")), reviewedSource(entry) { throw IOException("offline") })
}
