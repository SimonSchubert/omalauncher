package dev.omalauncher.pp

import dev.omalauncher.pp.linux.ComputerLink
import dev.omalauncher.pp.linux.CorePackages
import dev.omalauncher.pp.system.AppLanguage
import dev.omalauncher.pp.widgets.lang.MAX_SCENE_TRIANGLES
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class SharedValuesTest {
    private val root = File("..").canonicalFile

    private fun text(path: String) = File(root, path).readText()

    private fun shellValue(
        path: String,
        name: String,
    ): String = Regex("""(?m)^$name=(\S+)""").find(text(path))?.groupValues?.get(1) ?: error("$path has no $name=")

    private fun mapKeys(
        path: String,
        name: String,
    ): Set<String> {
        val body = text(path).substringAfter("val $name =").substringBefore("\n            )")
        return Regex(""""([a-z]+)" to """).findAll(body).map { it.groupValues[1] }.toSet()
    }

    private fun wordSet(name: String): Set<String> {
        val line = text("owl/src/main/kotlin/dev/omalauncher/pp/widgets/lang/Schema.kt").lines().first { it.contains("val $name = setOf(") }
        return Regex(""""([a-z]+)"""").findAll(line).map { it.groupValues[1] }.toSet()
    }

    @Test
    fun linkScriptsTakeTheLauncherLimits() {
        assertEquals("omalauncher-sync.sh's INVITE_SECONDS", ComputerLink.INVITE_SECONDS.toString(), shellValue("app/src/main/assets/omalauncher-sync.sh", "INVITE_SECONDS"))
        assertEquals("omalauncher-link.sh's max", ComputerLink.MAX_BYTES.toString(), shellValue("app/src/main/assets/omalauncher-link.sh", "max"))
        assertEquals("omalauncher-link.sh's bgmax", ComputerLink.MAX_IMAGE_BYTES.toString(), shellValue("app/src/main/assets/omalauncher-link.sh", "bgmax"))
    }

    @Test
    fun sceneKernelTakesAsManyTrianglesAsTheKotlin() {
        val c = Regex("""#define MAX_TRIANGLES (\d+)""").find(text("app/src/main/cpp/scene3d.c"))!!.groupValues[1]
        assertEquals("scene3d.c's MAX_TRIANGLES", MAX_SCENE_TRIANGLES.toString(), c)
    }

    @Test
    fun vtNumbersItsInfoAndResultsAsTheKotlin() {
        val c = text("app/src/main/cpp/vt.c")
        val kotlin =
            Regex("""const val ((?:INFO|RESULT)_[A-Z_]+) = (\d+)""").findAll(text("app/src/main/kotlin/dev/omalauncher/pp/terminal/Vt.kt"))
                .associate { it.groupValues[1] to it.groupValues[2].toInt() }
        for (prefix in listOf("INFO_", "RESULT_")) {
            val names = Regex("""enum \{\s*(${prefix}[^}]*)\}""").find(c)!!.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val inC = names.withIndex().associate { (i, name) -> name to i }.filterKeys { it in kotlin }
            assertEquals("vt.c's $prefix* enum and Vt.kt's constants", kotlin.filterKeys { it.startsWith(prefix) }, inC)
        }
    }

    @Test
    fun everyOwlWordHasItsAndroidTarget() {
        assertEquals("SystemPanels.PAGES keys and owl's SETTINGS_PAGES", wordSet("SETTINGS_PAGES"), mapKeys("app/src/main/kotlin/dev/omalauncher/pp/widgets/runtime/SystemPanels.kt", "PAGES"))
        assertEquals("Volume.STREAMS keys and owl's VOLUME_STREAMS", wordSet("VOLUME_STREAMS"), mapKeys("app/src/main/kotlin/dev/omalauncher/pp/widgets/runtime/Volume.kt", "STREAMS"))
    }

    @Test
    fun everyLanguageOfferedHasItsStrings() {
        val folders = File(root, "app/src/main/res").list()!!.filter { Regex("""values-([a-z]{2}|b\+[a-zA-Z+]+)""").matches(it) }.map { it.removePrefix("values-") }.toSet()
        val offered = AppLanguage.supported.filter { it != "en" }.map { mapOf("id" to "in", "zh-TW" to "b+zh+Hant")[it] ?: it }.toSet()
        assertEquals("AppLanguage.supported and the res/values-* folders", folders, offered)
    }

    @Test
    fun licencesNameThePinnedVersions() {
        val licences = text("app/src/main/kotlin/dev/omalauncher/pp/ui/settings/LicensesScreen.kt")
        val commit = shellValue("scripts/fetch-ghostty-vt.sh", "GHOSTTY_COMMIT")
        val tag = shellValue("scripts/fetch-ghostty-vt.sh", "GHOSTTY_TAG")
        val shmem = shellValue("scripts/fetch-proot.sh", "SHMEM")
        val sherpa = shellValue("scripts/fetch-sherpa.sh", "SHERPA_TAG")
        val onnx = shellValue("scripts/fetch-sherpa.sh", "ORT_VERSION")
        for (pinned in listOf("ghostty/tree/$commit", "Release $tag.", "libandroid-shmem/tree/v$shmem", "sherpa-onnx/tree/$sherpa", "onnxruntime/tree/v$onnx")) {
            assertEquals("LicensesScreen.kt names what the fetch scripts pin: $pinned", true, licences.contains(pinned))
        }
    }

    @Test
    fun changedPackagesGetANewStepId() {
        val hash = MessageDigest.getInstance("SHA-256").digest(CorePackages.ALL.toSet().joinToString("\n").toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
        assertEquals(
            "CorePackages changed. Existing installs only get them through a new step id: rename the packages " +
                "step (its step, \"packages-N\") to the next number, then put the new id and this hash here.",
            PACKAGES_STEP,
            CorePackages.STEP to hash,
        )
    }

    @Test
    fun nativeTestsBuildTheCAsTheAppDoes() {
        val cmake = text("app/src/main/cpp/CMakeLists.txt")
        val hostNative = text("app/src/test/kotlin/dev/omalauncher/pp/HostNative.kt")
        for (target in listOf("scene3d", "pixels")) {
            assertEquals("CMakeLists.txt builds $target without fused multiply-adds", true, Regex("""target_compile_options\($target [^)]*-ffp-contract=off""").containsMatchIn(cmake))
        }
        assertEquals("HostNative builds without fused multiply-adds, as CMakeLists.txt does", true, hostNative.contains("\"-ffp-contract=off\""))
    }

    @Test
    fun syncScriptsUsagePrintsItsUsageLines() {
        val lines = text("app/src/main/assets/omalauncher-sync.sh").lines()
        val (from, to) = Regex("""usage\(\) \{ sed -n '(\d+),(\d+)p'""").find(lines.joinToString("\n"))!!.destructured
        val start = lines.indexOfFirst { it.startsWith("#   omalauncher-sync connect") } + 1
        val end = (start until lines.size).first { !lines[it].startsWith("#") }
        assertEquals("omalauncher-sync.sh's usage() prints lines $from-$to: set them to where its usage block is", start to end, from.toInt() to to.toInt())
    }

    private companion object {
        val PACKAGES_STEP = "packages-2" to "32d4464d9d77b779"
    }
}
