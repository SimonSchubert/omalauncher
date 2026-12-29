package dev.omalauncher.backup

import dev.omalauncher.linux.LinuxAppList
import dev.omalauncher.upgrade.Managed
import dev.omalauncher.upgrade.ManagedFiles
import dev.omalauncher.upgrade.Policy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class BackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakePrefs(
        vararg files: Pair<String, Map<String, Any>>,
    ) : PrefsAccess {
        val files = files.associate { (name, values) -> name to values.toMutableMap() }.toMutableMap()
        var fails = 0

        override fun read(name: String): Map<String, Any> = files[name].orEmpty().toMap()

        override fun change(
            name: String,
            remove: Set<String>,
            put: Map<String, Any>,
        ) {
            if (fails > 0) {
                fails--
                throw IOException("full")
            }
            val file = files.getOrPut(name) { HashMap() }
            file -= remove
            file += put
        }
    }

    private lateinit var old: File
    private lateinit var new: File

    private val oldPrefs =
        FakePrefs(
            "launcher" to mapOf("language" to "de", "setup_done" to true, "gpu_wanted" to true),
            "shortcuts" to mapOf("items" to """{"v":1,"data":[{"key":"a"},{"key":"b"}]}"""),
            "widget_grid" to mapOf("layout" to "grid", "portrait_rows_1080x2400" to 9),
            "announcements" to mapOf("dismissed" to setOf("x", "y")),
            "app_usage" to mapOf("a:x" to "1"),
        )
    private val newPrefs =
        FakePrefs(
            "launcher" to mapOf("setup_done" to true, "gestures_in_style" to true),
            "themes" to mapOf("rendered_by" to "59", "last_animated" to "eye.owl"),
            "steps" to mapOf("day" to 5L),
        )

    private fun File.put(
        path: String,
        text: String,
    ) = File(this, path).apply { parentFile?.mkdirs() }.writeText(text)

    private fun File.text(path: String) = File(this, path).takeIf { it.isFile }?.readText()

    @Before fun folders() {
        old = tmp.newFolder("old")
        new = tmp.newFolder("new")
        old.put("widgets/mine.owl", "mine")
        old.put("widgets/.errors/mine.owl.txt", "error")
        old.put("widget-state/mine.owl.json", "{}")
        old.put("widget-state/mine.owl.secret", "sealed")
        old.put("themes/Grün/colors.toml", "green")
        old.put("home/layout.toml", "old home")
        old.put("launcher-managed.json", "managed")
        old.put("arch/etc/passwd", "root")
        Files.createSymbolicLink(File(old, "themes/link").toPath(), File(old, "arch").toPath())
        new.put("widgets/stock.owl", "stock")
        new.put("widget-state/stock.owl.secret", "kept on failure")
        new.put("home/layout.toml", "new home")
        new.put("voice/settings.json", "new voice")
        new.put("voice/transcript-claude.json", "talk")
    }

    private val all = setOf(BackupPart.Home, BackupPart.Style, BackupPart.Settings)

    private fun export(
        version: Int = 60,
        parts: Set<BackupPart> = all,
    ): ByteArray = ByteArrayOutputStream().also { BackupFile.write(it, old, oldPrefs.saved(parts), BackupInfo(version, "2.1.0", 1000, parts)) }.toByteArray()

    private fun swap() = BackupSwap(new, newPrefs)

    private fun unpacked(parts: Set<BackupPart> = all): BackupSwap =
        swap().also {
            it.staging.mkdirs()
            BackupFile.unpack(export(parts = parts).inputStream(), it.staging, 60)
        }

    private fun assertNew() {
        assertEquals("stock", new.text("widgets/stock.owl"))
        assertEquals(null, new.text("widgets/mine.owl"))
        assertEquals("kept on failure", new.text("widget-state/stock.owl.secret"))
        assertEquals("new home", new.text("home/layout.toml"))
        assertEquals("new voice", new.text("voice/settings.json"))
        assertEquals(null, new.text("launcher-managed.json"))
        assertEquals(null, new.text("themes/Grün/colors.toml"))
        assertEquals(mapOf("setup_done" to true, "gestures_in_style" to true), newPrefs.read("launcher"))
        assertEquals("eye.owl", newPrefs.read("themes")["last_animated"])
        assertEquals(emptyMap<String, Any>(), newPrefs.read("shortcuts"))
    }

    private fun assertImported() {
        assertEquals("mine", new.text("widgets/mine.owl"))
        assertEquals("stock", new.text("widgets/stock.owl"))
        assertEquals("kept on failure", new.text("widget-state/stock.owl.secret"))
        assertEquals("{}", new.text("widget-state/mine.owl.json"))
        assertEquals(null, new.text("widget-state/mine.owl.secret"))
        assertEquals("green", new.text("themes/Grün/colors.toml"))
        assertEquals("old home", new.text("home/layout.toml"))
        assertEquals("managed", new.text("launcher-managed.json"))
        assertEquals("new voice", new.text("voice/settings.json"))
        assertEquals("talk", new.text("voice/transcript-claude.json"))
        assertFalse(File(new, "arch").exists())
        assertEquals(mapOf("setup_done" to true, "language" to "de"), newPrefs.read("launcher"))
        assertEquals(mapOf("layout" to "grid"), newPrefs.read("widget_grid"))
        assertEquals(setOf("x", "y"), newPrefs.read("announcements")["dismissed"])
        assertEquals(emptyMap<String, Any>(), newPrefs.read("themes"))
        assertEquals(emptyMap<String, Any>(), newPrefs.read("app_usage"))
        assertEquals(mapOf("day" to 5L), newPrefs.read("steps"))
    }

    @Test fun imports() {
        unpacked().commit()
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertImported()
        assertFalse(swap().pending())
        assertEquals(emptyList<String>(), File(new, "backup").list().orEmpty().toList())
    }

    @Test fun importsOnlyWhatTheFileHolds() {
        unpacked(setOf(BackupPart.Style)).commit()
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertEquals("green", new.text("themes/Grün/colors.toml"))
        assertEquals(null, newPrefs.read("themes")["rendered_by"])
        assertEquals("stock", new.text("widgets/stock.owl"))
        assertEquals("new home", new.text("home/layout.toml"))
        assertEquals("new voice", new.text("voice/settings.json"))
        assertEquals(mapOf("setup_done" to true), newPrefs.read("launcher"))
        assertEquals(emptyMap<String, Any>(), newPrefs.read("shortcuts"))
    }

    @Test fun theFilesVersionOfAWidgetWinsButItsMissingKeyStays() {
        new.put("widgets/mine.owl", "my other one")
        new.put("widget-state/mine.owl.json", "[1]")
        new.put("widget-state/mine.owl.secret", "my key")
        new.put("widgets/.mine/data.json", "data")
        new.put("widgets/.errors/stock.owl.txt", "error")
        new.put("widget-picked/stock.owl/photo.jpg", "photo")
        val swap = unpacked()
        assertEquals(listOf("mine"), WidgetMerge(new, swap.staging).replaced())
        swap.commit()
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertEquals("mine", new.text("widgets/mine.owl"))
        assertEquals("{}", new.text("widget-state/mine.owl.json"))
        assertEquals("my key", new.text("widget-state/mine.owl.secret"))
        assertEquals("data", new.text("widgets/.mine/data.json"))
        assertEquals(null, new.text("widgets/.errors/stock.owl.txt"))
        assertEquals("photo", new.text("widget-picked/stock.owl/photo.jpg"))
    }

    @Test fun aStockWidgetDeletedInTheExportStaysDeletedUnlessItIsUsedHere() {
        val shipped = listOf("unused", "used", "edited").map { Managed(File(new, "widgets/$it.owl"), Policy.Seeded) { it.toByteArray() } }
        ManagedFiles(new, File(new, "launcher-managed.json")).sync(shipped)
        new.put("widget-state/used.owl.json", "{}")
        new.put("widgets/edited.owl", "my edit")
        new.text("launcher-managed.json")?.let { old.put("launcher-managed.json", it) }
        val swap = unpacked()
        assertEquals(emptyList<String>(), WidgetMerge(new, swap.staging).replaced())
        swap.commit()
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertEquals(null, new.text("widgets/unused.owl"))
        assertEquals("used", new.text("widgets/used.owl"))
        assertEquals("my edit", new.text("widgets/edited.owl"))
    }

    @Test fun finishesAMergeThatWasKilled() {
        new.put("widget-state/stock.owl.json", "[2]")
        unpacked().commit()
        new.put("backup/ready/copy/half.txt", "half")
        new.put("backup/ready/files/widget-state/stock.owl.json", "[2]")
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertImported()
        assertEquals("[2]", new.text("widget-state/stock.owl.json"))
    }

    @Test fun locksKeysWithAPassword() {
        val keys = mapOf("a.owl" to "schlüssel".toByteArray())
        val locked = BackupKeys.lock(keys, "pässword", iterations = 1000)
        assertFalse("schl" in locked)
        assertEquals("schlüssel", BackupKeys.unlock(locked, "pa\u0308ssword").getValue("a.owl").decodeToString())
        assertThrows(WrongPassword::class.java) { BackupKeys.unlock(locked, "password") }
        assertThrows(NotABackup::class.java) { BackupKeys.unlock("{}", "pässword") }
    }

    @Test fun carriesLockedKeysOnlyWhenTheyAreInTheExport() {
        val parts = setOf(BackupPart.Home, BackupPart.Keys)
        val out = tmp.newFolder("out")
        val file = ByteArrayOutputStream().also { BackupFile.write(it, old, oldPrefs.saved(parts), BackupInfo(60, "2.1.0", 1000, parts), "locked") }
        assertEquals(parts, BackupFile.unpack(file.toByteArray().inputStream(), out, 60).parts)
        assertEquals("locked", out.text("keys.json"))
        assertEquals(null, out.text("files/widget-state/mine.owl.secret"))
        assertThrows(IllegalArgumentException::class.java) { BackupFile.write(ByteArrayOutputStream(), old, emptyMap(), BackupInfo(60, "2.1.0", 1000, parts)) }
    }

    @Test fun theLinuxAppsWaitForTheImportToInstallThem() {
        old.put("linux-apps.json", "from an older import")
        val parts = setOf(BackupPart.LinuxApps)
        val file = ByteArrayOutputStream().also { BackupFile.write(it, old, emptyMap(), BackupInfo(60, "2.1.0", 1000, parts), linuxApps = listOf("btop", "yazi")) }
        val swap = swap().also { it.staging.mkdirs() }
        BackupFile.unpack(file.toByteArray().inputStream(), swap.staging, 60)
        swap.commit()
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertEquals(listOf("btop", "yazi"), LinuxAppList(new).read())
        LinuxAppList(new).keepOnly(setOf("yazi", "jq"))
        assertEquals(listOf("yazi"), LinuxAppList(new).read())
        LinuxAppList(new).keepOnly(setOf("jq"))
        assertEquals(null, new.text("linux-apps.json"))
    }

    @Test fun ignoresWhatIsNotAPackageName() {
        assertEquals(listOf("gtk4", "lib32-x"), LinuxAppList.decode(LinuxAppList.encode(listOf("gtk4", "--root=/", "a b", "x;rm", "lib32-x", "gtk4", ""))))
        assertEquals(emptyList<String>(), LinuxAppList.decode("[1"))
    }

    @Test fun knowsAnEmptyKey() {
        assertTrue(BackupKeys.isFilled("""{"key":{"value":"abc","hosts":["a.com"]}}""".toByteArray()))
        assertFalse(BackupKeys.isFilled("""{"key":{"value":"","hosts":[]},"b":{"value":null}}""".toByteArray()))
    }

    @Test fun describesTheExport() {
        val parts = setOf(BackupPart.Home, BackupPart.Settings)
        val out = tmp.newFolder("out")
        assertEquals(BackupInfo(60, "2.1.0", 1000, parts), BackupFile.unpack(export(parts = parts).inputStream(), out, 60))
        assertEquals(null, out.text("files/themes/Grün/colors.toml"))
        assertEquals(5L, BackupFile.size(old, BackupPart.Style))
    }

    @Test fun finishesAfterAKilledStart() {
        unpacked().commit()
        WidgetMerge(new, File(new, "backup/ready")).keepOwn()
        new.put("backup/ready/merged", "")
        File(new, "backup/previous/files").mkdirs()
        File(new, "widgets").renameTo(File(new, "backup/previous/files/widgets"))
        File(new, "home").renameTo(File(new, "backup/previous/files/home"))
        File(new, "backup/ready/files/home").renameTo(File(new, "home"))
        assertEquals(SwapOutcome.Imported, swap().apply())
        assertImported()
    }

    @Test fun aFailedImportChangesNothing() {
        unpacked().commit()
        newPrefs.fails = 1
        assertEquals(SwapOutcome.Failed, swap().apply())
        assertNew()
        assertFalse(swap().pending())
    }

    @Test fun refusesWhatItCantRead() {
        val out = tmp.newFolder("out")
        assertEquals("2.1.0", assertThrows(NewerBackup::class.java) { BackupFile.unpack(export(61).inputStream(), out, 60) }.versionName)
        assertThrows(NotABackup::class.java) { BackupFile.unpack("a photo".byteInputStream(), out, 60) }
        assertThrows(NotABackup::class.java) { BackupFile.unpack(ByteArray(0).inputStream(), out, 60) }
        val whole = export()
        for (size in listOf(whole.size / 2, whole.size - 4)) {
            assertThrows(NotABackup::class.java) { BackupFile.unpack(whole.copyOf(size).inputStream(), tmp.newFolder(), 60) }
        }
    }

    @Test fun keepsPreferenceTypes() {
        val prefs = mapOf("modes" to mapOf("s" to "a", "b" to true, "i" to 1, "l" to 2L, "f" to 0.5f, "set" to setOf("x")))
        assertEquals(prefs, BackupFile.decodePrefs(BackupFile.encodePrefs(prefs), all))
    }

    @Test fun refusesAPreferenceItsReaderWouldFailOn() {
        val wrong =
            mapOf(
                "launcher" to mapOf("language" to 1),
                "shortcuts" to mapOf("items" to true),
                "widget_grid" to mapOf("layout" to 2L),
                "themes" to mapOf("mono_icons" to "yes"),
                "modes" to mapOf("torch" to "high"),
                "announcements" to mapOf("dismissed" to "x"),
            )
        for (prefs in wrong) assertThrows(prefs.key, NotABackup::class.java) { BackupFile.decodePrefs(BackupFile.encodePrefs(mapOf(prefs.toPair())), all) }
        val right = mapOf("launcher" to mapOf("language" to "de", "proot_cpu_pinning" to false), "modes" to mapOf("torch" to 2), "announcements" to mapOf("dismissed" to setOf("x")))
        assertEquals(right, BackupFile.decodePrefs(BackupFile.encodePrefs(right), all))
    }

    @Test fun anErrorWhileImportingRollsBackToo() {
        unpacked().commit()
        val overflowing =
            object : PrefsAccess by newPrefs {
                var fails = true

                override fun change(
                    name: String,
                    remove: Set<String>,
                    put: Map<String, Any>,
                ) {
                    if (fails) {
                        fails = false
                        throw StackOverflowError()
                    }
                    newPrefs.change(name, remove, put)
                }
            }
        assertEquals(SwapOutcome.Failed, BackupSwap(new, overflowing).apply())
        assertNew()
        assertFalse(swap().pending())
    }
}
