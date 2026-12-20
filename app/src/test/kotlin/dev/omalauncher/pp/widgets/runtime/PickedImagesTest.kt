package dev.omalauncher.pp.widgets.runtime

import dev.omalauncher.pp.widgets.lang.Lst
import dev.omalauncher.pp.widgets.lang.Null
import dev.omalauncher.pp.widgets.lang.Obj
import dev.omalauncher.pp.widgets.lang.Str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PickedImagesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aPickedPhotoIsFoundByItsValueOnly() {
        val dir = File(tmp.root, "photos.owl")
        val store = PickedImages(dir)
        val src = store.add("webp") { it.write(byteArrayOf(1, 2, 3)) }!!
        assertTrue(src, Regex("picked:[0-9a-f]{16}\\.webp").matches(src))
        assertEquals(3L, store.file(src)!!.length())
        assertNull(store.file(src.removePrefix("picked:")))
        assertNull(store.file("picked:../photos.owl.json"))
        assertNull(store.file("picked:0123456789abcdef.webp"))
        assertNull(store.add("webp") {})
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test fun onlyOldPhotosNoPersistedValueNamesGo() {
        var now = 0L
        val store = PickedImages(tmp.root) { now }
        val kept = store.add("gif") { it.write(1) }!!
        val dropped = store.add("webp") { it.write(1) }!!
        val fresh = store.add("webp") { it.write(1) }!!
        tmp.root.listFiles()!!.forEach { it.setLastModified(1_000_000L) }
        store.file(fresh)!!.setLastModified(1_000_000L + PickedImages.UNKEPT_MS)
        now = 1_000_000L + PickedImages.UNKEPT_MS + 1
        store.sweep(PickedImages.mentioned(listOf(Null, Obj(mapOf("panels" to Lst(listOf(Null, Str(kept))))), Str("hello"))))
        assertNotNull(store.file(kept))
        assertNull(store.file(dropped))
        assertNotNull(store.file(fresh))
        assertFalse(PickedImages.mentioned(listOf(Str("~/pics/a.png"))).isNotEmpty())
    }
}
