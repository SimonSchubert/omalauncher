package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorsTest {
    private val dk = "dk.mirror.archlinuxarm.org"
    private val de = "de.mirror.archlinuxarm.org"
    private val tw = "tw.mirror.archlinuxarm.org"
    private val mi = "mi.us.mirror.archlinuxarm.org"

    @Test fun freshMirrorsComeFirstFastestFirst() {
        val ranked =
            Mirrors.rank(
                listOf(
                    Mirrors.Probe(de, 900, 2_000),
                    Mirrors.Probe(dk, 40, 1_000),
                    Mirrors.Probe(tw, 300, 2_000),
                    Mirrors.Probe(mi, null, null),
                ),
            )
        assertEquals(listOf(tw, de, dk), ranked.take(3))
        assertEquals(Mirrors.GEO, ranked.last())
        assertTrue(ranked.indexOf(mi) > ranked.indexOf(dk))
        assertEquals((Mirrors.HOSTS + Mirrors.GEO).sorted(), ranked.sorted())
    }

    @Test fun withoutDatesSpeedDecides() {
        val ranked = Mirrors.rank(listOf(Mirrors.Probe(de, 200, null), Mirrors.Probe(dk, 50, null)))
        assertEquals(listOf(dk, de), ranked.take(2))
    }

    @Test fun nothingReachableKeepsEveryMirror() {
        val ranked = Mirrors.rank(Mirrors.HOSTS.map { Mirrors.Probe(it, null, null) })
        assertEquals((Mirrors.HOSTS + Mirrors.GEO).sorted(), ranked.sorted())
    }

    @Test fun ownsOnlyListsItWrote() {
        assertTrue(Mirrors.isOurs(Mirrors.mirrorlist(Mirrors.UNRANKED)))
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

    private val de3 = "de3.mirror.archlinuxarm.org"
}
