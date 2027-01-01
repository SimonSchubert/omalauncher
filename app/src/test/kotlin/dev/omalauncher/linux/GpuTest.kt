package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.io.path.createTempDirectory

class GpuTest {
    @Test fun noNodeMeansNoDriver() {
        assertEquals(null, gpuKind(hasMali = false, hasKgsl = false, kgslModel = "Adreno 740"))
    }

    @Test fun maliNodeSelectsPanvk() {
        assertEquals(GpuKind.MALI, gpuKind(hasMali = true, hasKgsl = false))
    }

    @Test fun adreno6xxSelectsTurnip() {
        assertEquals(GpuKind.TURNIP, gpuKind(hasMali = false, hasKgsl = true, kgslModel = "Adreno (TM) 642L"))
        assertEquals(GpuKind.TURNIP, gpuKind(hasMali = false, hasKgsl = true, kgslModel = "Adreno630v2"))
        assertTrue(turnipSupports("Adreno 750"))
    }

    @Test fun olderAdrenoAndUnreadableModelAreNotOffered() {
        assertEquals(null, gpuKind(hasMali = false, hasKgsl = true, kgslModel = "Adreno 540"))
        assertEquals(null, gpuKind(hasMali = false, hasKgsl = true, kgslModel = null))
        assertEquals(null, gpuKind(hasMali = false, hasKgsl = true, kgslModel = "\n"))
        assertFalse(turnipSupports("not a gpu"))
        assertEquals(540, adrenoModelNumber("Adreno 540"))
        assertEquals(642, adrenoModelNumber("Adreno (TM) 642L"))
    }

    @Test fun bothNodesStayOnMali() {
        assertEquals(GpuKind.MALI, gpuKind(hasMali = true, hasKgsl = true, kgslModel = "Adreno 740"))
    }

    @Test fun softwareEnvNamesOnlyLavapipe() {
        val icds = listOf(GpuDrivers.of(GpuKind.MALI).icdPath, GpuDrivers.of(GpuKind.TURNIP).icdPath)
        assertEquals(
            listOf(
                "LIBGL_ALWAYS_SOFTWARE=1",
                "VK_ICD_FILENAMES=/usr/share/vulkan/icd.d/lvp_icd.json",
                "VK_DRIVER_FILES=/usr/share/vulkan/icd.d/lvp_icd.json",
            ),
            SOFTWARE_ENV,
        )
        assertTrue(SOFTWARE_ENV.none { line -> icds.any { line.endsWith(it) } })
    }

    @Test fun retiresOnlyOurOldMaliManifest() {
        val dir = createTempDirectory().toFile()
        val mali = GpuDrivers.of(GpuKind.MALI)
        val ours = File(dir, "ours.json").apply { writeText("""{"ICD":{"library_path":"${mali.driverPath}"}}""") }
        val mesas = File(dir, "mesa.json").apply { writeText("""{"ICD":{"library_path":"/usr/lib/libvulkan_panfrost.so"}}""") }
        GpuDrivers.retireLegacyManifest(mali, ours)
        GpuDrivers.retireLegacyManifest(mali, mesas)
        assertFalse(ours.exists())
        assertTrue(mesas.exists())
        val link = File(dir, "link.json").toPath()
        Files.createSymbolicLink(link, File(dir, "target.json").apply { writeText(mali.driverPath) }.toPath())
        GpuDrivers.retireLegacyManifest(mali, link.toFile())
        assertTrue(Files.isSymbolicLink(link))
        GpuDrivers.retireLegacyManifest(GpuDrivers.of(GpuKind.TURNIP), mesas.apply { writeText(mali.driverPath) })
        assertTrue(mesas.exists())
        dir.deleteRecursively()
    }

    @Test fun maliScriptStaysThePinnedPanvkBlob() {
        val driver = GpuDrivers.of(GpuKind.MALI)
        val script = GpuDrivers.installScript(driver)
        assertTrue(script.contains("libvulkan_panfrost-glibc-aarch64.so"))
        assertTrue(script.contains("063bcf0cacd6605458f01530e7fc4f4de43cda7d7a995d9518e1a6e38f5d0db6  /usr/local/lib64/libvulkan_panfrost.so"))
        assertTrue(script.contains("063bcf0cacd6605458f01530e7fc4f4de43cda7d7a995d9518e1a6e38f5d0db6  /tmp/omalauncher-gpu.so"))
        assertTrue(script.contains("\"api_version\":\"1.4.363\""))
        assertTrue(script.contains("> '/usr/local/share/vulkan/icd.d/panfrost_icd.aarch64.json'"))
        assertTrue(trapCoversCurl(script))
        assertFalse(script.contains("/tmp/panvk.so"))
        assertFalse(script.contains("turnip"))
        assertFalse(script.contains("spirv-tools"))
        val probe = GpuDrivers.probeScript(driver)
        assertTrue(probe.contains("echo \"\$vk\""))
        assertTrue(probe.contains("grep -q 'DRIVER_ID_MESA_PANVK'"))
        assertTrue(probe.contains("Vulkan: the Mali driver did not load"))
        assertTrue(probe.contains("export VK_ICD_FILENAMES='/usr/local/share/vulkan/icd.d/panfrost_icd.aarch64.json';"))
        assertTrue(probe.contains("export VK_DRIVER_FILES='/usr/local/share/vulkan/icd.d/panfrost_icd.aarch64.json';"))
        assertTrue(probe.contains("unset LIBGL_ALWAYS_SOFTWARE VK_ICD_FILENAMES VK_DRIVER_FILES"))
        assertTrue(probe.contains("export MESA_VK_WSI_DEBUG='sw';"))
        assertTrue(probe.contains("export GALLIUM_DRIVER='zink';"))
        assertTrue(driver.env.any { it == "GALLIUM_DRIVER=zink" })
        // Stock Mesa drops zink on the shm path and shows black windows.
        assertTrue(probe.contains("export MESA_LOADER_DRIVER_OVERRIDE='zink';"))
        assertTrue(probe.contains("export __EGL_VENDOR_LIBRARY_FILENAMES='/usr/local/share/glvnd/egl_vendor.d/50_mesa.json';"))
        assertTrue(script.contains("tar -xJf '/usr/local/share/omalauncher/mesa-zink.tar.xz' -C / &&"))
    }

    private fun probe(
        kind: GpuKind,
        vulkaninfo: String,
    ): Pair<Int, String> {
        val dir = Files.createTempDirectory("gpu-probe").toFile()
        try {
            mapOf("vulkaninfo" to vulkaninfo, "eglinfo" to "echo \"renderer: zink tiler=\$PANVK_KBASE_TILER_IR\"").forEach { (name, body) ->
                File(dir, name).apply { writeText("#!/bin/sh\n$body\n") }.setExecutable(true)
            }
            val process =
                ProcessBuilder("sh", "-c", GpuDrivers.probeScript(GpuDrivers.of(kind)))
                    .redirectErrorStream(true)
                    .apply { environment()["PATH"] = dir.path + ":" + environment()["PATH"] }
                    .start()
            val output = process.inputStream.bufferedReader().readText()
            return process.waitFor() to output
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun aMaliDriverThatLoadsIsNotTriedAgain() {
        val (code, output) = probe(GpuKind.MALI, "echo deviceName = Mali-G610; echo driverID = DRIVER_ID_MESA_PANVK")
        assertEquals(0, code)
        assertFalse(GpuDrivers.PASSED_ON_RETRY in output)
        assertTrue(output, "zink tiler=\n" in output)
    }

    @Test fun aMaliDriverThatFailsIsTriedWithItsRetrySettings() {
        val (code, output) = probe(GpuKind.MALI, "[ \"\$PANVK_KBASE_TILER_IR\" = 0 ] || exit 1; echo deviceName = Mali-G715; echo driverID = DRIVER_ID_MESA_PANVK")
        assertEquals(0, code)
        assertTrue(output, GpuDrivers.PASSED_ON_RETRY in output)
        assertTrue(output, "zink tiler=0\n" in output)
    }

    @Test fun aDriverThatFailsBothWaysFailsTheCheck() {
        for (kind in GpuKind.entries) {
            val (code, output) = probe(kind, "exit 1")
            assertEquals(1, code)
            assertTrue(output, "driver did not load" in output)
            assertFalse(GpuDrivers.PASSED_ON_RETRY in output)
        }
    }

    @Test fun turnipScriptPinsTheKgslPackageAndTheExtractedLibrary() {
        val driver = GpuDrivers.of(GpuKind.TURNIP)
        val script = GpuDrivers.installScript(driver)
        assertTrue(script.contains("turnip-26.3.0-devel-20260824/vulkan-freedreno-1-26.3.0-1-aarch64.pkg.tar.xz"))
        assertTrue(script.contains("9824514d7180402d936f83f4ad422f338b7df31ff2804eab8a0badb13ee44a77  /tmp/omalauncher-gpu.pkg.tar.xz"))
        assertTrue(script.contains("d7e22a8be00e94482a0bfc7b769f4c7c9b03573532f3257c42242d1502e9f69f  /usr/local/lib64/libvulkan_freedreno.so"))
        assertTrue(script.contains("d7e22a8be00e94482a0bfc7b769f4c7c9b03573532f3257c42242d1502e9f69f  /tmp/omalauncher-gpu-extract/usr/lib/libvulkan_freedreno.so"))
        assertTrue(script.contains("tar -xJf /tmp/omalauncher-gpu.pkg.tar.xz -C /tmp/omalauncher-gpu-extract usr/lib/libvulkan_freedreno.so"))
        assertTrue(script.contains("'spirv-tools'"))
        assertTrue(script.contains("'xcb-util-keysyms'"))
        assertTrue(script.contains("\"api_version\":\"1.4.359\""))
        assertTrue(script.contains("> '/usr/local/share/vulkan/icd.d/freedreno_icd.aarch64.json'"))
        assertTrue(trapCoversCurl(script))
        assertFalse(script.contains("panvk"))
        assertFalse(script.contains("/tmp/panvk.so"))
        val probe = GpuDrivers.probeScript(driver)
        assertTrue(probe.contains("grep -q 'DRIVER_ID_MESA_TURNIP'"))
        assertTrue(probe.contains("Vulkan: the Adreno driver did not load"))
        assertTrue(probe.contains("export VK_ICD_FILENAMES='/usr/local/share/vulkan/icd.d/freedreno_icd.aarch64.json';"))
        assertTrue(probe.contains("export VK_DRIVER_FILES='/usr/local/share/vulkan/icd.d/freedreno_icd.aarch64.json';"))
        assertTrue(probe.contains("unset LIBGL_ALWAYS_SOFTWARE VK_ICD_FILENAMES VK_DRIVER_FILES"))
        assertTrue(probe.contains("export MESA_LOADER_DRIVER_OVERRIDE='zink';"))
        assertTrue(probe.contains("export GALLIUM_DRIVER='zink';"))
        assertTrue(probe.contains("export LIBGL_DRIVERS_PATH='/usr/local/omalauncher-mesa/lib/dri';"))
        assertTrue(probe.contains("export __EGL_VENDOR_LIBRARY_FILENAMES='/usr/local/share/glvnd/egl_vendor.d/50_mesa.json';"))
        val extractAt = script.indexOf("tar -xJf '/usr/local/share/omalauncher/mesa-zink.tar.xz' -C / &&")
        val tarHashAt = script.indexOf("a30dd5304facc98efb6e82d273bc920b8dd0040b9bbd7f5bb86f20ca2a8ea439")
        assertTrue(tarHashAt >= 0 && extractAt > tarHashAt)
        assertTrue(script.indexOf("rm -rf '/usr/local/omalauncher-mesa' && tar -xJf") > tarHashAt)
        assertFalse(script.contains("--absolute-names"))
        assertTrue(script.contains("! grep -Ev '^usr/local/omalauncher-mesa/'"))
        assertTrue(script.contains("/usr/local/omalauncher-mesa/lib/libEGL_mesa.so"))
        assertTrue(script.contains("be785869a16e728d03d6f1d19ac7d7079c35705009f3b50c725407ca3d694d4a"))
        assertTrue(script.contains("{ grep -qx 'a30dd5304facc98efb6e82d273bc920b8dd0040b9bbd7f5bb86f20ca2a8ea439' '/usr/local/omalauncher-mesa/bundle.sha256'"))
        assertTrue(script.indexOf("> '/usr/local/omalauncher-mesa/bundle.sha256'") > extractAt)
        assertEquals("Adreno", driver.label)
    }

    @Test fun mesaIsDownloadedOnlyWhenTheGuestLacksItAndCheckedBeforeItIsUnpacked() {
        val script = GpuDrivers.mesaZinkScript()
        val check = "echo '${GpuDrivers.MESA_ZINK_TAR_SHA256}  ${GpuDrivers.MESA_ZINK_BUNDLE}' | sha256sum -c -"
        val download = "curl -fL --retry 3 -o '${GpuDrivers.MESA_ZINK_BUNDLE}' ${GpuDrivers.MESA_ZINK_URL} && $check"
        assertTrue(script, "{ $check 2>/dev/null || {" in script)
        assertTrue(script, download in script)
        assertTrue(script, script.indexOf(download) < script.indexOf("tar -xJf"))
    }

    private fun trapCoversCurl(script: String): Boolean {
        val trap = script.indexOf("trap 'rm -rf /tmp/omalauncher-gpu.so /tmp/omalauncher-gpu.pkg.tar.xz /tmp/omalauncher-gpu-extract' EXIT")
        val curl = script.indexOf("curl -fL")
        return trap >= 0 && curl > trap
    }
}
