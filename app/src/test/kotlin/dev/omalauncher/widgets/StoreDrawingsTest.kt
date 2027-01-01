package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.WNode
import dev.omalauncher.widgets.lang.sha256Hex
import dev.omalauncher.widgets.market.CatalogEntry
import dev.omalauncher.widgets.market.FacePage
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StoreDrawingsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val source = "widget \"disk\" {\n meta { owl: 21 }\n size: 3x2\n source df = cmd(\"df -h\") every 60s\n Text { text: df }\n}"

    private val data = "{\"dp\": [200, 100], \"values\": {\"df\": \"12G free\"}}"

    private val fetched = ArrayList<String>()

    private val files = HashMap(mapOf("w/widget.owl" to source, "w/preview.json" to data))

    private fun drawings() =
        StoreDrawings(tmp.root, 65) { path ->
            fetched += path
            files.getValue(path).toByteArray()
        }

    private fun entry(
        text: String = source,
        json: String? = data,
        owl: Int = 21,
    ) = CatalogEntry(
        id = "simon/disk",
        name = "disk",
        author = "simon",
        version = "1",
        description = "",
        license = "MIT",
        path = "w/widget.owl",
        sha256 = sha256Hex(text.toByteArray()),
        size = 3 to 2,
        requires = emptyMap(),
        commands = emptyList(),
        preview = "w/preview.png",
        owl = owl,
        previewData = json?.let { FacePage("w/preview.json", sha256Hex(it.toByteArray())) },
    )

    @Test fun anEntryWithoutDataOrForANewerLauncherKeepsItsPicture() =
        runBlocking {
            val d = drawings()
            assertNull(d.picture(entry(json = null), "look"))
            assertNull(d.picture(entry(owl = 100_000), "look"))
            assertTrue(d.waiting.isEmpty())
            assertEquals(emptyList<String>(), fetched)
        }

    @Test fun theSavedPictureIsNamedAfterWhatItShows() {
        val d = drawings()
        val file = d.fileOf(entry(), "dark")
        assertEquals(file, d.fileOf(entry(), "dark"))
        assertTrue(file.name.startsWith("simon_disk."))
        assertNotEquals(file, d.fileOf(entry(), "light"))
        assertNotEquals(file, d.fileOf(entry(text = "$source "), "dark"))
        assertNotEquals(file, d.fileOf(entry(json = "$data "), "dark"))
        assertNotEquals(file, StoreDrawings(tmp.root, 66) { ByteArray(0) }.fileOf(entry(), "dark"))
    }

    @Test fun aSavedPictureIsUsedWithoutDrawing() =
        runBlocking {
            val d = drawings()
            val file = d.fileOf(entry(), "look").apply { writeText("png") }
            assertEquals(file, d.picture(entry(), "look"))
            assertTrue(d.waiting.isEmpty())
        }

    @Test fun oneThatFailedToDrawIsNotAskedForAgain() =
        runBlocking {
            val d = drawings()
            val asked = async { d.picture(entry(), "look") }
            while (d.waiting.isEmpty()) yield()
            d.finish(d.waiting.single(), null)
            assertNull(asked.await())
            assertTrue(d.waiting.isEmpty())
            assertNull(d.picture(entry(), "look"))
            assertTrue(d.waiting.isEmpty())
        }

    @Test fun twoAskingForTheSamePictureGetItFromOneDrawing() =
        runBlocking {
            val d = drawings()
            val first = async { d.picture(entry(), "look") }
            val second = async { d.picture(entry(), "look") }
            while (d.waiting.size < 2) yield()
            val (drawn, other) = d.waiting.toList()
            assertEquals(false, d.drawnMeanwhile(drawn))
            drawn.out.writeText("png")
            assertTrue(d.drawnMeanwhile(drawn))
            assertTrue(d.drawnMeanwhile(other))
            assertEquals(drawn.out, first.await())
            assertEquals(drawn.out, second.await())
            assertTrue(d.waiting.isEmpty())
        }

    @Test fun loadsTheReviewedWidgetWithItsRecordedValues() {
        val loaded = drawings().load(entry())!!
        assertEquals(200.0, loaded.widthDp, 0.0)
        assertEquals(100.0, loaded.heightDp, 0.0)
        assertEquals(3 to 2, loaded.spec.size)
        val text = (loaded.instance.program.root.single() as WNode.Element).props.getValue("text").invoke(loaded.instance.root)
        assertEquals(Str("12G free"), text)
        assertEquals(listOf("w/widget.owl", "w/preview.json"), fetched)
    }

    @Test fun whatDoesNotMatchTheCatalogIsNotDrawn() {
        files["w/preview.json"] = data.replace("12G", "13G")
        assertNull(drawings().load(entry()))
        files["w/preview.json"] = data
        files["w/widget.owl"] = "$source\n"
        assertNull(drawings().load(entry()))
    }

    @Test fun aTerminalWidgetIsNotDrawn() {
        val terminal = "widget \"t\" {\n meta { owl: 21 }\n Terminal { }\n}"
        files["w/widget.owl"] = terminal
        assertNull(drawings().load(entry(text = terminal)))
    }

    @Test fun brokenDataIsNotDrawn() {
        val broken = "{\"values\": {}}"
        files["w/preview.json"] = broken
        assertNull(drawings().load(entry(json = broken)))
    }
}
