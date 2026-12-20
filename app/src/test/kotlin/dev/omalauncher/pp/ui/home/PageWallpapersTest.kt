package dev.omalauncher.pp.ui.home

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageWallpapersTest {
    private data class Running(val file: String, val stamp: Int)

    private class Fake {
        val started = ArrayList<String>()
        val stopped = ArrayList<Running>()
        val stamps = HashMap<String, Int>()

        val wallpapers =
            PageWallpapers<Running>(
                start = { file, current ->
                    val stamp = stamps[file] ?: 0
                    if (current != null && current.stamp == stamp) {
                        null
                    } else {
                        started += file
                        Running(file, stamp)
                    }
                },
                stop = { stopped += it },
            )
    }

    @Test fun oneInstancePerFile() {
        val fake = Fake()
        runBlocking {
            fake.wallpapers.keep(setOf("x.owl"))
            fake.wallpapers.keep(setOf("x.owl"))
        }
        assertEquals(listOf("x.owl"), fake.started)
        assertTrue(fake.wallpapers.has("x.owl"))
        assertTrue(fake.stopped.isEmpty())
    }

    @Test fun keepStopsWhatLeaves() {
        val fake = Fake()
        runBlocking {
            fake.wallpapers.keep(setOf("x.owl"))
            fake.wallpapers.keep(setOf("y.owl"))
        }
        assertEquals(listOf(Running("x.owl", 0)), fake.stopped)
        assertFalse(fake.wallpapers.has("x.owl"))
        assertTrue(fake.wallpapers.has("y.owl"))
        assertEquals(Running("y.owl", 0), fake.wallpapers.get("y.owl"))
    }

    @Test fun editRestarts() {
        val fake = Fake()
        runBlocking {
            fake.wallpapers.keep(setOf("x.owl"))
            fake.stamps["x.owl"] = 1
            fake.wallpapers.keep(setOf("x.owl"))
        }
        assertEquals(listOf(Running("x.owl", 0)), fake.stopped)
        assertEquals(Running("x.owl", 1), fake.wallpapers.get("x.owl"))
    }

    @Test fun unchangedKeepsTheRunningOne() {
        val fake = Fake()
        runBlocking { fake.wallpapers.keep(setOf("x.owl")) }
        val first = fake.wallpapers.get("x.owl")
        runBlocking { fake.wallpapers.keep(setOf("x.owl")) }
        assertTrue(first === fake.wallpapers.get("x.owl"))
        assertTrue(fake.stopped.isEmpty())
    }

    @Test fun failingToStartLeavesNothing() {
        val stopped = ArrayList<String>()
        val wallpapers = PageWallpapers<String>(start = { _, _ -> null }, stop = { stopped += it })
        runBlocking { wallpapers.keep(setOf("broken.owl")) }
        assertFalse(wallpapers.has("broken.owl"))
        assertTrue(stopped.isEmpty())
    }

    @Test fun stopAllStopsEverything() {
        val fake = Fake()
        runBlocking { fake.wallpapers.keep(setOf("x.owl", "y.owl")) }
        fake.wallpapers.stopAll()
        assertEquals(setOf(Running("x.owl", 0), Running("y.owl", 0)), fake.stopped.toSet())
        assertFalse(fake.wallpapers.has("x.owl"))
        assertFalse(fake.wallpapers.has("y.owl"))
    }
}
