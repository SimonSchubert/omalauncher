package dev.omalauncher.linux

import dev.omalauncher.storage.FileFailure
import dev.omalauncher.storage.FileFault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
        GuestFs(::hostOf, { canonicalGuestPath(it, listOf("/tmp" to tmp.canonicalFile, "" to root.canonicalFile)) }) { real -> visible.any { real.startsWith(it) } }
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

    private fun hardLinked(
        path: String,
        text: String,
    ): File {
        val real = file("/var/lib/proot/l2s/.l2s.a0001.0002", text)
        link("/var/lib/proot/l2s/.l2s.a0001", real.path)
        link(path, File(root, "var/lib/proot/l2s/.l2s.a0001").path)
        return real
    }

    @Test fun aHardLinkedFileIsReadAndWrittenInPlace() {
        val real = hardLinked("/root/notes.txt", "notes")
        link("/root/alias.txt", "notes.txt")
        assertEquals("notes", read("/root/notes.txt"))
        assertEquals("notes", read("/root/alias.txt"))
        fs.host("/root/notes.txt").writeText("edited")
        assertEquals("edited", real.readText())
        assertTrue(Files.isSymbolicLink(File(root, "root/notes.txt").toPath()))
    }

    @Test fun aHardLinkIsFollowedByAnotherNameOfTheAppsFolder() {
        file("/var/lib/proot/l2s/.l2s.b0001", "notes")
        val alias = File(dir.root, "data").also { Files.createSymbolicLink(it.toPath(), root.toPath()) }
        link("/root/notes.txt", File(alias, "var/lib/proot/l2s/.l2s.b0001").path)
        assertEquals("notes", read("/root/notes.txt"))
    }

    @Test fun aHardLinkedFileIsListedWithItsSize() {
        hardLinked("/root/notes.txt", "notes")
        assertEquals(5L, fs.list("/root", showHidden = false).single().size)
    }

    @Test fun aLinkNamedLikeAHardLinkDoesNotLeaveTheGuest() {
        File(own, ".l2s.x").writeText("secret")
        link("/root/a", File(own, ".l2s.x").path)
        link("/root/b", File(root, "../widget-state/.l2s.x").path)
        assertEquals(null, read("/root/a"))
        assertEquals(null, read("/root/b"))
    }

    @Test fun anotherLinkToAnAndroidPathStaysInsideTheGuest() {
        file("/etc/hosts", "hosts")
        link("/root/c", File(root, "etc/hosts").path)
        assertEquals(null, read("/root/c"))
    }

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

    @Test fun aRefusedChangeSaysWhy() {
        file("/root/a.txt", "a")
        file("/root/b.txt", "b")
        fs.mkdir("/root", "dir")

        fun fault(block: () -> Unit) = assertThrows(FileFailure::class.java) { block() }.let { it.fault to it.name }
        assertEquals(FileFault.Exists to "a.txt", fault { fs.createFile("/root", "a.txt") })
        assertEquals(FileFault.Exists to "b.txt", fault { fs.rename("/root/a.txt", "b.txt") })
        assertEquals(FileFault.InvalidName to "", fault { fs.mkdir("/root", "a/b") })
        assertEquals(FileFault.CantCreate to "dir", fault { fs.mkdir("/root", "dir") })
        assertEquals(FileFault.IntoItself to "", fault { fs.paste(listOf("/root/dir"), "/root/dir", move = true) })
    }

    @Test fun aFolderLinkedToItselfIsNoFolder() {
        link("/root/Downloads", "/root/Downloads")
        assertFalse(fs.isDir("/root/Downloads"))
    }

    @Test fun aCopiedHardLinkIsAFileOfItsOwn() {
        val real = hardLinked("/root/repo/notes.txt", "notes")
        file("/root/other/keep.txt", "keep")
        fs.paste(listOf("/root/repo"), "/root/other", move = false)
        val copy = File(root, "root/other/repo/notes.txt")
        assertFalse(Files.isSymbolicLink(copy.toPath()))
        copy.writeText("edited")
        assertEquals("notes", real.readText())
        assertEquals("keep", read("/root/other/keep.txt"))
    }

    @Test fun onlyHardLinksCountAsTheirContent() {
        val real = hardLinked("/root/notes.txt", "notes")
        link("/root/alias.txt", "notes.txt")
        val alias = File(root, "root/alias.txt")
        assertEquals(real.canonicalFile, fs.contentOf(File(root, "root/notes.txt")).canonicalFile)
        assertEquals(alias, fs.contentOf(alias))
    }
}
