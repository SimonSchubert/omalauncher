package dev.omalauncher.pp.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FolderWatchesTest {
    private val ids = mutableMapOf<File, Any>()

    private val slots = mutableMapOf<Any, (Int, String?) -> Unit>()

    private var started = 0

    private val watches =
        FolderWatches({ ids[it] }) { folder, onEvent ->
            val id = ids.getValue(folder)
            started++
            slots[id] = onEvent
            AutoCloseable { slots.remove(id) }
        }

    private val folder = File("/style").also { ids[it] = 1 }

    private fun change(
        name: String?,
        event: Int = 8,
        id: Any = 1,
    ) = slots[id]?.invoke(event, name)

    @Test
    fun everyWatcherOfAFolderHearsAChange() {
        val heard = mutableListOf<String>()
        watches.watch(folder) { _, name -> heard += "a:$name" }
        watches.watch(folder) { _, name -> heard += "b:$name" }
        change("style.toml")
        assertEquals(listOf("a:style.toml", "b:style.toml"), heard)
        assertEquals(1, started)
    }

    @Test
    fun aWatcherThatStopsLeavesTheOthersListening() {
        val heard = mutableListOf<String>()
        watches.watch(folder) { _, _ -> heard += "a" }
        val second = watches.watch(folder) { _, _ -> heard += "b" }!!
        second.close()
        second.close()
        change("style.toml")
        assertEquals(listOf("a"), heard)
    }

    @Test
    fun theLastWatcherToStopEndsTheWatch() {
        val watch = watches.watch(folder) { _, _ -> }!!
        assertTrue(watch.covers(folder))
        watch.close()
        assertTrue(slots.isEmpty())
        assertFalse(watch.covers(folder))
    }

    @Test
    fun theSameListenerTwiceIsTwoWatchers() {
        var heard = 0
        val listener = { _: Int, _: String? -> heard++; Unit }
        val first = watches.watch(folder, listener)!!
        watches.watch(folder, listener)
        first.close()
        change("style.toml")
        assertEquals(1, heard)
    }

    @Test
    fun twoPathsToOneFolderShareItsWatch() {
        val alias = File("/alias").also { ids[it] = 1 }
        var heard = 0
        watches.watch(folder) { _, _ -> heard++ }
        watches.watch(alias) { _, _ -> heard++ }
        change("style.toml")
        assertEquals(2, heard)
    }

    @Test
    fun aFolderDeletedAndMadeAgainIsWatchedAgainEvenWithTheSameInode() {
        val heard = mutableListOf<String?>()
        val old = watches.watch(folder) { _, name -> heard += name }!!
        change(null, FolderWatches.GONE)
        assertEquals(listOf<String?>(null), heard)
        assertFalse(old.covers(folder))
        val new = watches.watch(folder) { _, name -> heard += name }!!
        old.close()
        change("style.toml")
        assertEquals(listOf(null, "style.toml"), heard)
        assertTrue(new.covers(folder))
    }

    @Test
    fun aFolderPutInAnothersPlaceIsNotCovered() {
        val watch = watches.watch(folder) { _, _ -> }!!
        ids[folder] = 2
        assertFalse(watch.covers(folder))
    }

    @Test
    fun aMissingFolderHasNoWatch() = assertNull(watches.watch(File("/missing")) { _, _ -> })
}
