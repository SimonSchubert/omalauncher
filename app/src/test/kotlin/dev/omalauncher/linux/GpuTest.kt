package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        val tarHashAt = script.indexOf("2f9a58343997e972bd2c82bb78c6a30fbbda342ac3e0df4ad148732ced541f93")
        assertTrue(tarHashAt >= 0 && extractAt > tarHashAt)
        assertFalse(script.contains("--absolute-names"))
        assertTrue(script.contains("! grep -Ev '^usr/local/omalauncher-mesa/'"))
        assertTrue(script.contains("/usr/local/omalauncher-mesa/lib/libEGL_mesa.so"))
        assertTrue(script.contains("bf9ea007f4babd55c86cfe87e8fd7b0cfa47e78fc34aa89b72fa60c7b84837e9"))
        assertTrue(script.contains("{ grep -qx '2f9a58343997e972bd2c82bb78c6a30fbbda342ac3e0df4ad148732ced541f93' '/usr/local/omalauncher-mesa/bundle.sha256'"))
        assertTrue(script.indexOf("> '/usr/local/omalauncher-mesa/bundle.sha256'") > extractAt)
        assertEquals("Adreno", driver.label)
    }

    @Test fun everyGeneratedGpuScriptParsesWithSh() {
        for (kind in GpuKind.values()) {
            val driver = GpuDrivers.of(kind)
            assertParses(GpuDrivers.installScript(driver))
            assertParses(GpuDrivers.manifestScript(driver))
            assertParses(GpuDrivers.probeScript(driver))
            assertParses(GpuDrivers.installScript(driver) + " && " + GpuDrivers.probeScript(driver))
        }
        assertParses(GpuDrivers.mesaZinkScript())
        assertParses(GpuDrivers.xclipseSysfsSetupScript())
        assertParses(GpuDrivers.xclipseSysfsCleanupScript())
    }

    @Test fun theOldOneLineAssignmentWouldStillBeRejected() {
        assertNotNull(shellSyntaxError("{ XSYS=/sys if [ -e /sys ]; then true; fi; }"))
        assertNull(shellSyntaxError("{ XSYS=/sys; if [ -e /sys ]; then true; fi; }"))
    }

    @Test fun xclipseSysfsMatchesTheValidatedFixture() {
        val script = GpuDrivers.xclipseSysfsSetupScript()
        for (field in listOf("OF_FULLNAME=/sgpu", "OF_COMPATIBLE_N=1", "OF_COMPATIBLE_0=samsung,xclipse-940")) {
            assertTrue("$field missing from $script", script.contains(field))
        }
        assertTrue(script.contains("XSYS=/sys;"))
        assertTrue(script.contains("dev/char/226:128/device"))
        assertTrue(script.contains("ln -sfn /sys/dev/char/226:0/device"))
        assertFalse(script.contains("XSYS=/sys if"))
    }

    @Test fun xclipseInstallsWithAFullUpgradeAndTheSoftwareFallback() {
        val script = GpuDrivers.installScript(GpuDrivers.of(GpuKind.XCLIPSE))
        assertTrue(script.startsWith("pacman -Syu --noconfirm --needed"))
        assertTrue(script.contains("'vulkan-swrast'"))
        assertTrue(script.contains("DRIVER_ID_MESA_LLVMPIPE"))
        assertTrue(script.contains("lvp_icd.json"))
    }

    @Test fun maliAndTurnipKeepTheirDriverScripts() {
        for (kind in listOf(GpuKind.MALI, GpuKind.TURNIP)) {
            val script = GpuDrivers.installScript(GpuDrivers.of(kind))
            assertFalse(script.contains("omalauncher-xclipse-sysfs"))
            assertFalse(script.contains("DRIVER_ID_MESA_LLVMPIPE"))
            assertFalse(script.contains("'vulkan-swrast'"))
            assertTrue(script.contains("pacman -Syu --noconfirm --needed"))
            assertFalse(GpuDrivers.probeScript(GpuDrivers.of(kind)).contains("renderD128"))
        }
    }

    @Test fun xclipseKeepsTheValidatedRadvAndShmWsi() {
        val driver = GpuDrivers.of(GpuKind.XCLIPSE)
        assertEquals("a38bd5478344b37d352d6bf1fc40f00700f9342805ff42f5f1e1e2e9246ed9df", driver.librarySha256)
        assertEquals("/usr/local/lib64/libvulkan_radeon_xclipse.so", driver.driverPath)
        assertFalse(driver.env.any { it.startsWith("MESA_VK_WSI_DEBUG") })
        assertFalse(driver.env.any { it.startsWith("GALLIUM_DRIVER") })
        val probe = GpuDrivers.probeScript(driver)
        assertTrue(probe.contains("DRIVER_ID_MESA_RADV"))
        assertTrue(probe.contains("/dev/dri/renderD128"))
        assertFalse(probe.contains("eglinfo"))
    }

    @Test fun zinkEnvIsOptInAndXclipseOnly() {
        assertEquals(emptyList<String>(), GpuDrivers.zinkEnv(enabled = false))
        assertEquals(
            listOf(
                "LD_LIBRARY_PATH=/usr/local/share/omalauncher/ruraam-zink/lib",
                "GBM_BACKENDS_PATH=/usr/local/share/omalauncher/ruraam-zink/lib/gbm",
                "MESA_LOADER_DRIVER_OVERRIDE=zink",
                "RURAAM_EGL_WAYLAND_SHM_FIX=1",
                "RURAAM_EGL_RENDER_NODE=/dev/dri/renderD128",
            ),
            GpuDrivers.zinkEnv(enabled = true),
        )
        val xclipse = GpuDrivers.of(GpuKind.XCLIPSE)
        assertFalse(xclipse.env.any { it.startsWith("LD_LIBRARY_PATH") || it.contains("RURAAM_") })
        assertFalse(xclipse.env.any { it.startsWith("MESA_LOADER_DRIVER_OVERRIDE") })
        assertEquals("2.43", GpuDrivers.ZINK_GLIBC_MIN)
    }

    @Test fun zinkStagingAndLaunchPathsAreTheSameDirectory() {
        assertEquals("/usr/local/share/omalauncher/ruraam-zink", GpuDrivers.ZINK_BUNDLE_DIR)
        assertEquals("${GpuDrivers.ZINK_BUNDLE_DIR}/lib", GpuDrivers.ZINK_LIB)
        assertEquals("${GpuDrivers.ZINK_LIB}/gbm", GpuDrivers.ZINK_GBM_BACKENDS)
        for (name in GpuDrivers.ZINK_ASSETS) {
            val staged = "${GpuDrivers.ZINK_BUNDLE_DIR}/lib/$name"
            assertTrue("$name is staged outside the launch library path", staged.startsWith("${GpuDrivers.ZINK_LIB}/"))
            assertEquals(64, GpuDrivers.ZINK_ASSET_SHA256[name]?.length)
        }
        assertEquals(GpuDrivers.ZINK_ASSETS.toSet(), GpuDrivers.ZINK_ASSET_SHA256.keys)
        assertTrue(GpuDrivers.ZINK_SYSTEM_DEPS.contains("/usr/lib/libSPIRV-Tools.so"))
        for (kind in listOf(GpuKind.MALI, GpuKind.TURNIP)) {
            val env = GpuDrivers.of(kind).env
            assertFalse(env.any { it.contains("RURAAM_") || it.startsWith("GBM_BACKENDS_PATH") })
        }
    }

    @Test fun zinkEnvPreservesTheExistingLibraryPathBehindTheValidatedRuntime() {
        val env = GpuDrivers.zinkEnv(enabled = true, existingLdLibraryPath = "/home/user/lib:/opt/lib")
        assertEquals("LD_LIBRARY_PATH=${GpuDrivers.ZINK_LIB}:/home/user/lib:/opt/lib", env.first())
        val repeated = GpuDrivers.zinkEnv(enabled = true, existingLdLibraryPath = "${GpuDrivers.ZINK_LIB}:/home/user/lib")
        assertEquals("LD_LIBRARY_PATH=${GpuDrivers.ZINK_LIB}:/home/user/lib", repeated.first())
        assertEquals(emptyList<String>(), GpuDrivers.zinkEnv(enabled = false, existingLdLibraryPath = "/home/user/lib"))
    }

    @Test fun zinkAliasesAreBareNamesPointingAtStagedAssets() {
        assertEquals(mapOf("libEGL.so" to "libEGL.so.1", "libGLESv2.so" to "libGLESv2.so.2"), GpuDrivers.ZINK_ALIASES)
        for ((alias, target) in GpuDrivers.ZINK_ALIASES) {
            assertFalse(alias.contains('/'))
            assertTrue(GpuDrivers.ZINK_ASSETS.contains(target))
        }
        assertFalse(GpuDrivers.ZINK_ALIASES.containsKey("libgbm.so"))
    }

    @Test fun zinkAliasesResolveInsideTheBundle() {
        val lib = createTempDirectory().toFile()
        for ((_, target) in GpuDrivers.ZINK_ALIASES) {
            File(lib, target).writeText("fake")
        }
        assertTrue(GpuDrivers.createZinkAliases(lib))
        for ((alias, target) in GpuDrivers.ZINK_ALIASES) {
            assertTrue(GpuDrivers.zinkAliasOk(lib, alias, target))
            assertEquals(target, Files.readSymbolicLink(File(lib, alias).toPath()).toString())
        }
    }

    @Test fun zinkAliasChecksRejectEscapesDanglingAndRegularFiles() {
        val lib = createTempDirectory().toFile()
        val outside = createTempDirectory().toFile()
        File(outside, "libEGL.so.1").writeText("fake")
        Files.createSymbolicLink(File(lib, "libEGL.so").toPath(), File(outside, "libEGL.so.1").toPath())
        assertFalse(GpuDrivers.zinkAliasOk(lib, "libEGL.so", "libEGL.so.1"))
        Files.createSymbolicLink(File(lib, "libdangling.so").toPath(), File("libEGL.so.1").toPath())
        assertFalse(GpuDrivers.zinkAliasOk(lib, "libdangling.so", "libEGL.so.1"))
        File(lib, "libGLESv2.so.2").writeText("fake")
        File(lib, "libGLESv2.so").writeText("regular file, not a link")
        assertFalse(GpuDrivers.zinkAliasOk(lib, "libGLESv2.so", "libGLESv2.so.2"))
        assertFalse(GpuDrivers.createZinkAliases(lib))
    }

    @Test fun xclipseIdentityRequiresTheExactGpuId() {
        val dir = createTempDirectory().toFile()
        val node = File(dir, "renderD128").apply { writeText("") }
        val vendor = File(dir, "vendor")
        val device = File(dir, "device")
        assertFalse(xclipseIdentity(node, vendor, device))
        vendor.writeText("0x144d\n")
        device.writeText("0x73a0\n")
        assertTrue(xclipseIdentity(node, vendor, device))
        device.writeText("0x9999\n")
        assertFalse(xclipseIdentity(node, vendor, device))
        vendor.writeText("0x8086\n")
        device.writeText("0x73a0\n")
        assertFalse(xclipseIdentity(node, vendor, device))
        assertFalse(xclipseIdentity(File(dir, "missing"), vendor, device))
    }

    @Test fun xclipseBundledOnlyWhenEveryLibraryIsBundled() {
        assertTrue(GpuDrivers.xclipseBundled(GpuDrivers.ZINK_ASSETS, radvBundled = true))
        assertFalse(GpuDrivers.xclipseBundled(GpuDrivers.ZINK_ASSETS, radvBundled = false))
        assertFalse(GpuDrivers.xclipseBundled(GpuDrivers.ZINK_ASSETS - "gbm/dri_gbm.so", radvBundled = true))
        assertFalse(GpuDrivers.xclipseBundled(emptyList(), radvBundled = true))
    }

    private fun assertParses(script: String) {
        assertNull("sh -n rejects:\n$script", shellSyntaxError(script))
    }

    private fun trapCoversCurl(script: String): Boolean {
        val trap = script.indexOf("trap 'rm -rf /tmp/omalauncher-gpu.so /tmp/omalauncher-gpu.pkg.tar.xz /tmp/omalauncher-gpu-extract' EXIT")
        val curl = script.indexOf("curl -fL")
        return trap >= 0 && curl > trap
    }
}
