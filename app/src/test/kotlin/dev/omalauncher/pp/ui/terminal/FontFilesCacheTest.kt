package dev.omalauncher.pp.ui.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FontFilesCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private val file get() = File(tmp.root, "cache/terminal-fonts")
    private val cache get() = FontFilesCache { file }

    private val files =
        listOf(
            "/usr/share/fonts/TTF/JetBrainsMonoNerdFont-Regular.ttf",
            "/usr/share/fonts/TTF/JetBrainsMonoNerdFont-Bold.ttf",
            "",
            "/usr/share/fonts/TTF/JetBrainsMonoNerdFont-BoldItalic.ttf",
            "/usr/share/fonts/noto/NotoSansSymbols2-Regular.ttf",
        )

    @Test fun readsWhatItWrote() {
        cache.write("JetBrainsMono Nerd Font", "1 2 3", files)
        assertEquals(files, cache.read("JetBrainsMono Nerd Font", "1 2 3"))
    }

    @Test fun keepsEmptyStylesAtTheEnd() {
        val noFallbacks = listOf("/a.ttf", "", "", "")
        cache.write("Mono", "1", noFallbacks)
        assertEquals(noFallbacks, cache.read("Mono", "1"))
    }

    @Test fun writersAtOnceLeaveOneWholeFile() {
        val cache = cache
        val families = (1..8).map { "Family $it" }
        val writers = families.map { family -> Thread { repeat(200) { cache.write(family, "1", files.map { f -> f.replace("JetBrains", family) }) } } }
        writers.forEach(Thread::start)
        writers.forEach(Thread::join)
        val whole = families.filter { family -> cache.read(family, "1") == files.map { f -> f.replace("JetBrains", family) } }
        assertEquals(1, whole.size)
    }

    @Test fun anotherFamilyOrStampMisses() {
        cache.write("JetBrainsMono Nerd Font", "1 2 3", files)
        assertNull(cache.read("Hack", "1 2 3"))
        assertNull(cache.read("JetBrainsMono Nerd Font", "1 2 4"))
    }

    @Test fun aMissingOrCorruptCacheMisses() {
        assertNull(cache.read("Mono", "1"))
        file.parentFile!!.mkdirs()
        for (corrupt in listOf("", "garbage", "omalauncher-terminal-fonts 1\nMono\n1\n/a.ttf\n", "\u0000\u0001ÿ")) {
            file.writeText(corrupt)
            assertNull(cache.read("Mono", "1"))
        }
        file.delete()
        file.mkdirs()
        assertNull(cache.read("Mono", "1"))
    }

    @Test fun writesNothingItCouldNotReadBack() {
        cache.write("Mono", "1", listOf("/a.ttf"))
        cache.write("Mo\nno", "1", files)
        assertNull(cache.read("Mono", "1"))
        assertNull(cache.read("Mo\nno", "1"))
    }

    @Test fun aNewWriteReplacesTheOld() {
        cache.write("Mono", "1", files)
        cache.write("Mono", "2", files.reversed())
        assertNull(cache.read("Mono", "1"))
        assertEquals(files.reversed(), cache.read("Mono", "2"))
    }
}
