package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class GuestFsTest {
    @get:Rule val dir = TemporaryFolder()

    private val root by lazy { dir.newFolder("arch") }

    private val tmp by lazy { dir.newFolder("tmp") }

    private val own by lazy { dir.newFolder("widget-state").also { File(it, "x.owl.json").writeText("{\"token\":\"t\"}") } }

    private fun hostOf(path: String) = if (path == "/tmp" || path.startsWith("/tmp/")) File(tmp, path.removePrefix("/tmp")) else File(root, path.removePrefix("/"))

    private val fs by lazy {
        own
        val visible = listOf(root, tmp).map { it.canonicalFile }
        GuestFs(::hostOf) { real -> visible.any { real.startsWith(it) } }
    }

    private fun file(
        path: String,
        text: String,
    ) = File(root, path.removePrefix("/")).also {
        it.parentFile!!.mkdirs()
        it.writeText(text)
    }

    private fun link(
        path: String,
        target: String,
    ) {
        val at = File(root, path.removePrefix("/"))
        at.parentFile!!.mkdirs()
        Files.createSymbolicLink(at.toPath(), File(target).toPath())
    }

    private fun read(path: String) = runCatching { fs.host(path).readText() }.getOrNull()

    @Test fun readsWhatTheGuestSees() {
        file("/usr/share/backgrounds/a.png", "png")
        file("/root/notes.txt", "notes")
        file("/usr/share/zoneinfo/Europe/Berlin", "tz")
        link("/etc/localtime", "/usr/share/zoneinfo/Europe/Berlin")
        link("/root/pics", "../usr/share/backgrounds")
        File(tmp, "out.json").writeText("{}")
        assertEquals("png", read("/usr/share/backgrounds/a.png"))
        assertEquals("notes", read("/root/notes.txt"))
        assertEquals("tz", read("/etc/localtime"))
        assertEquals("png", read("/root/pics/a.png"))
        assertEquals("{}", read("/tmp/out.json"))
        assertEquals("notes", read("/root/../root/./notes.txt"))
    }

    @Test fun neverLeavesTheGuest() {
        assertEquals(null, read("/../widget-state/x.owl.json"))
        assertEquals(null, read("/../../../widget-state/x.owl.json"))
        link("/root/esc", "../../../widget-state")
        assertEquals(null, read("/root/esc/x.owl.json"))
        link("/root/abs", own.path)
        assertEquals(null, read("/root/abs/x.owl.json"))
        val leaky = GuestFs({ File(own, "x.owl.json") }) { real -> real.startsWith(root.canonicalFile) }
        assertTrue(runCatching { leaky.host("/x") }.exceptionOrNull() is IOException)
    }

    @Test fun loopsFail() {
        link("/a", "/b")
        link("/b", "/a")
        assertTrue(runCatching { fs.host("/a/x") }.exceptionOrNull() is IOException)
        val a = fs.list("/", showHidden = true).single { it.name == "a" }
        assertTrue(a.isLink)
        assertFalse(a.isDir)
    }

    @Test fun linksThemselvesStayUsable() {
        link("/root/abs", own.path)
        fs.delete("/root/abs")
        assertFalse(Files.exists(File(root, "root/abs").toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertTrue(File(own, "x.owl.json").isFile)
    }
}
