package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MirrorsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val dk = "dk.mirror.archlinuxarm.org"
    private val de = "de.mirror.archlinuxarm.org"
    private val de3 = "de3.mirror.archlinuxarm.org"
    private val de4 = "de4.mirror.archlinuxarm.org"
    private val tw = "tw.mirror.archlinuxarm.org"
    private val tw2 = "tw2.mirror.archlinuxarm.org"
    private val us = listOf("ca.us", "fl.us", "mi.us", "va.us").map { "$it.mirror.archlinuxarm.org" }
    private val everyHost = (Mirrors.HOSTS + Mirrors.GEO).sorted()

    @Test fun ownCountryThenRegionThenTheRest() {
        val german = Mirrors.ordered("DE")
        assertEquals(listOf(de, de3, de4), german.take(3))
        assertEquals(setOf(dk, "fr.mirror.archlinuxarm.org", "gr.mirror.archlinuxarm.org", "hu.mirror.archlinuxarm.org"), german.subList(3, 7).toSet())
        assertEquals(Mirrors.GEO, german.last())
        assertEquals(everyHost, german.sorted())

        assertEquals(us, Mirrors.ordered("us").take(4))
        assertEquals(us, Mirrors.ordered("br").take(4))
        assertEquals(listOf(tw, tw2), Mirrors.ordered("jp").take(2))
        assertEquals(listOf(tw, tw2), Mirrors.ordered("au").take(2))
    }

    @Test fun countriesWithoutAMirrorUseTheirRegion() {
        assertEquals(dk, Mirrors.ordered("ru").first())
        assertEquals(dk, Mirrors.ordered("ng").first())
    }

    @Test fun unknownCountryKeepsTheListedOrder() {
        assertEquals(Mirrors.HOSTS + Mirrors.GEO, Mirrors.ordered(""))
        assertEquals(Mirrors.HOSTS + Mirrors.GEO, Mirrors.ordered("xyz"))
    }

    @Test fun aFailedMirrorNamedByPacmanGoesLast() {
        val order = Mirrors.ordered("de")
        val output = listOf("error: failed retrieving file 'core.db' from $de3 : Could not resolve host: $de3", "error: failed to synchronize all databases (download library error)")
        val next = Mirrors.rotated(order, output)
        assertEquals(de, next.first())
        assertEquals(de3, next.last())
        assertEquals(everyHost, next.sorted())
    }

    @Test fun withoutANamedMirrorTheFirstGoesLast() {
        val order = Mirrors.ordered("de")
        var next = order
        val seen = mutableListOf<String>()
        repeat(order.size) {
            seen += next.first()
            next = Mirrors.rotated(next, listOf("error: failed to retrieve some files"))
        }
        assertEquals(everyHost, seen.sorted())
        assertEquals(order, next)
    }

    @Test fun rotatingAReleasedListDropsTheRetiredMirrorAndAddsTheNewOnes() {
        val released = listOf(de, "fl.us.mirror.archlinuxarm.org", "eu.mirror.archlinuxarm.org", dk, Mirrors.GEO)
        val next = Mirrors.rotated(released, emptyList())
        assertEquals("fl.us.mirror.archlinuxarm.org", next.first())
        assertEquals(de, next.last())
        assertEquals(everyHost, next.sorted())
    }

    @Test fun rotateRewritesOnlyListsItWrote() {
        val root = tmp.root
        val file = File(root, Mirrors.PATH).apply { parentFile!!.mkdirs() }
        file.writeText(Mirrors.mirrorlist(Mirrors.ordered("de")))
        assertTrue(Mirrors.rotate(root, emptyList()))
        assertEquals(de, file.readLines().last().removePrefix("Server = http://").substringBefore("/"))

        val mine = "Server = http://example.org/\$arch/\$repo\n"
        file.writeText(mine)
        assertFalse(Mirrors.rotate(root, emptyList()))
        assertEquals(mine, file.readText())

        file.delete()
        assertFalse(Mirrors.rotate(root, emptyList()))
    }

    @Test fun ownsOnlyListsItWrote() {
        assertTrue(Mirrors.isOurs(Mirrors.mirrorlist(Mirrors.ordered("de"))))
        val released =
            listOf(de, "fl.us.mirror.archlinuxarm.org", "eu.mirror.archlinuxarm.org", dk, Mirrors.GEO)
                .joinToString("") { "Server = http://$it/\$arch/\$repo\n" }
        assertTrue(Mirrors.isOurs(released))
        assertFalse(Mirrors.isOurs("Server = http://example.org/\$arch/\$repo\n"))
        assertFalse(Mirrors.isOurs("# mine\nServer = http://$de/\$arch/\$repo\n"))
        assertFalse(Mirrors.isOurs("Server = https://$de3/\$arch/\$repo\n"))
        assertFalse(Mirrors.isOurs(""))
    }

    @Test fun recognisesPacmanGivingUpOnDownloads() {
        assertTrue(Mirrors.downloadFailed(listOf("error: failed to synchronize all databases (unexpected error)")))
        assertTrue(Mirrors.downloadFailed(listOf("error: failed to retrieve some files")))
        assertFalse(Mirrors.downloadFailed(listOf("error: target not found: nope")))
    }

    @Test fun clearsSyncDatabasesButKeepsTheFolder() {
        val sync = File(tmp.root, Mirrors.SYNC).apply { mkdirs() }
        File(sync, "extra.db").writeText("db")
        File(sync, "extra.db.sig").writeText("")
        Mirrors.clearSyncDatabases(tmp.root)
        assertTrue(sync.isDirectory)
        assertEquals(emptyList<String>(), sync.list()!!.toList())

        Mirrors.clearSyncDatabases(File(tmp.root, "missing"))
    }

    @Test fun aMirrorlistThatCannotBeWrittenStaysAsItWas() {
        val file = File(tmp.root, Mirrors.PATH).apply { parentFile!!.mkdirs() }
        val text = Mirrors.mirrorlist(Mirrors.ordered("de"))
        file.writeText(text)
        File(file.parentFile, ".${file.name}.tmp").mkdirs()
        assertFalse(Mirrors.rotate(tmp.root, emptyList()))
        assertEquals(text, file.readText())
    }
}
