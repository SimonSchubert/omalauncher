package dev.omalauncher.linux

import dev.omalauncher.system.readUpTo
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Mali keeps the PanVK-kbase blob. Adreno 6xx and newer get Turnip built for
 * KGSL, which is what Android exposes at /dev/kgsl-3d0; Arch's own Mesa talks
 * to DRM and would not see that node. Older Adreno GPUs are not offered:
 * Turnip cannot pass its probe there, and the install would still download.
 */
/* Samsung Xclipse (Exynos 2400 / S926B) uses a RADV glibc build with a validated SHM WSI fix. */
internal enum class GpuKind { MALI, TURNIP, XCLIPSE }

internal sealed interface DriverPayload {
    data class RawLibrary(val sha256: String) : DriverPayload

    data class ArchPackage(
        val packageSha256: String,
        val member: String,
        val librarySha256: String,
    ) : DriverPayload
}

internal data class GpuDriver(
    val kind: GpuKind,
    val probeId: String,
    val label: String,
    val packages: List<String>,
    val url: String,
    val payload: DriverPayload,
    val driverPath: String,
    /** Under /usr/local, which pacman does not own. The loader still finds it while the file exists. */
    val icdPath: String,
    val apiVersion: String,
    /**
     * How OpenGL finds this GPU: zink, through the patched libEGL under
     * /usr/local/omalauncher-mesa. Stock Mesa clears Zink when Wayland DRM
     * init fails, then the shm buffer stays black; that happens on every GPU
     * here, Mali included. The override keeps Zink set. The two paths select
     * the patched libEGL and its matching zink, not Arch's.
     */
    val openGlEnv: List<String> = listOf(
        "MESA_LOADER_DRIVER_OVERRIDE=zink",
        "GALLIUM_DRIVER=zink",
        "LIBGL_DRIVERS_PATH=/usr/local/omalauncher-mesa/lib/dri",
        "__EGL_VENDOR_LIBRARY_FILENAMES=/usr/local/share/glvnd/egl_vendor.d/50_mesa.json",
    ),
    val extraEnv: List<String> = listOf("MESA_VK_WSI_DEBUG=sw"),
) {
    val env: List<String> =
        listOf(
            "VK_ICD_FILENAMES=$icdPath",
            "VK_DRIVER_FILES=$icdPath",
        ) + extraEnv + openGlEnv

    val librarySha256: String
        get() = when (val payload = payload) {
            is DriverPayload.RawLibrary -> payload.sha256
            is DriverPayload.ArchPackage -> payload.librarySha256
        }
}

/** Mesa's CPU Vulkan driver, from Arch's vulkan-swrast. */
internal const val LAVAPIPE_ICD = "/usr/share/vulkan/icd.d/lvp_icd.json"

/**
 * Software rendering. VK_ICD_FILENAMES and VK_DRIVER_FILES name only lavapipe,
 * so the loader does not scan the default ICD directories and cannot pick up a
 * GPU driver that was left behind, while Vulkan apps still run on the CPU when
 * vulkan-swrast is installed.
 */
internal val SOFTWARE_ENV = listOf(
    "LIBGL_ALWAYS_SOFTWARE=1",
    "VK_ICD_FILENAMES=$LAVAPIPE_ICD",
    "VK_DRIVER_FILES=$LAVAPIPE_ICD",
)

internal fun xclipseIdentity(
    renderNode: File = File("/dev/dri/renderD128"),
    vendorFile: File = File("/sys/class/drm/renderD128/device/vendor"),
    deviceFile: File = File("/sys/class/drm/renderD128/device/device"),
    hardware: String? = android.os.Build.HARDWARE,
    board: String? = android.os.Build.BOARD,
    socModel: String? = runCatching { android.os.Build.SOC_MODEL }.getOrNull(),
): Boolean {
    if (!renderNode.exists()) return false
    val vendor = runCatching { vendorFile.readText().trim().lowercase() }.getOrNull()
    val device = runCatching { deviceFile.readText().trim().lowercase() }.getOrNull()
    // Samsung vendor 0x144d and device 0x73a0 are the real Xclipse 940 identity.
    if (vendor == "0x144d" && device == "0x73a0") return true
    // Samsung Exynos 2400 / S926B markers are the fallback when sysfs identity is unreadable.
    val blob = listOfNotNull(hardware, board, socModel).joinToString(" ").lowercase()
    val exynos2400 = blob.contains("s5e9945") || blob.contains("exynos2400") || blob.contains("erd9945")
    return exynos2400 && vendor == null && device == null
}

internal fun gpuKind(
    hasMali: Boolean,
    hasKgsl: Boolean,
    kgslModel: String? = null,
    hasXclipse: Boolean = false,
): GpuKind? = when {
    hasMali -> GpuKind.MALI
    hasKgsl && turnipSupports(kgslModel) -> GpuKind.TURNIP
    hasXclipse -> GpuKind.XCLIPSE
    else -> null
}

internal fun adrenoModelNumber(model: String?): Int? {
    if (model.isNullOrBlank()) return null
    val named = Regex("(?i)adreno\\D*(\\d{3})").find(model)
    val token = named ?: Regex("(?<!\\d)(\\d{3})(?!\\d)").find(model.trim())
    return token?.groupValues?.get(1)?.toIntOrNull()
}

/** Turnip in this pin speaks Adreno 6xx and newer. */
internal fun turnipSupports(model: String?): Boolean {
    val number = adrenoModelNumber(model) ?: return false
    return number >= 600
}

internal object GpuDrivers {
    private val basePackages =
        listOf("mesa", "vulkan-icd-loader", "vulkan-tools", "mesa-utils", "vulkan-swrast")

    /** Removed on the way out. A previous install wrote Mali's manifest on pacman's path. */
    const val LEGACY_MALI_ICD = "/usr/share/vulkan/icd.d/panfrost_icd.aarch64.json"

    /**
     * Deletes [legacy], the host file of [LEGACY_MALI_ICD], if it is our manifest for [driver]:
     * a regular file naming its library. Mesa's own Panfrost manifest has that name too.
     */
    fun retireLegacyManifest(
        driver: GpuDriver,
        legacy: File,
    ) {
        if (driver.kind != GpuKind.MALI) return
        val path = legacy.toPath()
        val head = runCatching {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return@runCatching null
            Files.newInputStream(path).use { it.readUpTo(4096).decodeToString() }
        }.getOrNull()
        if (head?.contains(driver.driverPath) == true) Files.deleteIfExists(path)
    }

    /**
     * Patched Mesa 26.2.4 (scripts/mesa/0001-egl-wayland-keep-zink-on-shm.patch and 0002-zink-acquire-swapchain-resolve-before-use.patch).
     * The tar is staged into the guest from the APK before [installScript] runs.
     * Not on the default linker path, so software mode keeps Arch's Mesa.
     */
    const val MESA_ZINK_BUNDLE = "/usr/local/share/omalauncher/mesa-zink.tar.xz"
    const val MESA_ZINK_LIB = "/usr/local/omalauncher-mesa/lib/libEGL_mesa.so"
    const val MESA_EGL_JSON = "/usr/local/share/glvnd/egl_vendor.d/50_mesa.json"
    const val MESA_ZINK_TAR_SHA256 = "2f9a58343997e972bd2c82bb78c6a30fbbda342ac3e0df4ad148732ced541f93"

    // Mesa RADV (experimental, local asset). See assets/xclipse/METADATA.txt.
    const val XCLIPSE_BUNDLE = "/usr/local/share/omalauncher/xclipse/libvulkan_radeon.so"

    const val ZINK_BUNDLE_DIR = "/usr/local/share/omalauncher/ruraam-zink"
    const val ZINK_LIB = "$ZINK_BUNDLE_DIR/lib"
    const val ZINK_GBM_BACKENDS = "$ZINK_LIB/gbm"
    const val ZINK_GLIBC_MIN = "2.43"
    const val ZINK_ASSET_DIR = "xclipse-zink"
    val ZINK_ASSETS = listOf(
        "libEGL.so.1",
        "libGLESv2.so.2",
        "libgallium-27.0.0-devel.so",
        "libgbm.so.1",
        "gbm/dri_gbm.so",
    )
    val ZINK_ASSET_SHA256 = mapOf(
        "libEGL.so.1" to "d0915f95e294c45a9e19a956ca34c1bcd417f32caf64453390c527344e70ee23",
        "libGLESv2.so.2" to "c75075cae8ed8b90e28707c1ca3440d75aeac51b5e5e44ea8c2f91878295196b",
        "libgallium-27.0.0-devel.so" to "0904513eff49c217b15fa1c0506995fa1deb62bd4ea1bcb788b7686b64f61f34",
        "libgbm.so.1" to "83fe1f08073eb13dece884dac97c93758dbdbd0fe7173e09bde055ffec1d7060",
        "gbm/dri_gbm.so" to "41c81b48f9afdfe5b1e7554700b66205212e0029a48e728c93d9b581906cd3ba",
    )
    val ZINK_ALIASES = mapOf(
        "libEGL.so" to "libEGL.so.1",
        "libGLESv2.so" to "libGLESv2.so.2",
    )
    val ZINK_SYSTEM_DEPS = listOf(
        "/usr/lib/libSPIRV-Tools.so",
        "/usr/lib/libdrm.so.2",
        "/usr/lib/libwayland-client.so.0",
    )

    fun zinkAliasOk(libDir: File, alias: String, target: String): Boolean {
        val link = File(libDir, alias).toPath()
        if (!Files.isSymbolicLink(link)) return false
        val rawTarget = runCatching { Files.readSymbolicLink(link) }.getOrNull() ?: return false
        if (rawTarget.toString() != target) return false
        val resolved = runCatching { link.toFile().canonicalFile }.getOrNull() ?: return false
        return resolved.isFile && resolved.parentFile?.canonicalFile == libDir.canonicalFile
    }

    fun createZinkAliases(libDir: File): Boolean =
        ZINK_ALIASES.all { (alias, target) ->
            val link = File(libDir, alias)
            runCatching { Files.createSymbolicLink(link.toPath(), File(target).toPath()) }.isSuccess &&
                zinkAliasOk(libDir, alias, target)
        }

    fun zinkEnv(
        enabled: Boolean,
        existingLdLibraryPath: String? = null,
    ): List<String> =
        if (!enabled) {
            emptyList()
        } else {
            val kept = existingLdLibraryPath.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() && it != ZINK_LIB }
            val ld = (listOf(ZINK_LIB) + kept).joinToString(":")
            listOf(
                "LD_LIBRARY_PATH=$ld",
                "GBM_BACKENDS_PATH=$ZINK_GBM_BACKENDS",
                "MESA_LOADER_DRIVER_OVERRIDE=zink",
                "RURAAM_EGL_WAYLAND_SHM_FIX=1",
                "RURAAM_EGL_RENDER_NODE=/dev/dri/renderD128",
            )
        }
    const val XCLIPSE_SO_SHA256 = "a38bd5478344b37d352d6bf1fc40f00700f9342805ff42f5f1e1e2e9246ed9df"
    /** libEGL_mesa.so after extract. sha256sum follows the symlink. */
    const val MESA_ZINK_LIB_SHA256 = "bf9ea007f4babd55c86cfe87e8fd7b0cfa47e78fc34aa89b72fa60c7b84837e9"
    /**
     * The archive's sha256, written after a good extract. Zink lives in
     * libgallium, so a rebuilt bundle can keep the same libEGL; this changes anyway.
     */
    const val MESA_ZINK_STAMP = "/usr/local/omalauncher-mesa/bundle.sha256"

    private val mali = GpuDriver(
        kind = GpuKind.MALI,
        probeId = "DRIVER_ID_MESA_PANVK",
        label = "Mali",
        packages = basePackages,
        // PanVK-kbase 26.3.1, the glibc build. Mesa 26 Zink needs its VK_EXT_robustness2, which rc2 lacked (#404).
        url = "https://github.com/zenithblue-oss/panvk-kbase-android/releases/download/panvk-kbase-v26.3.1/libvulkan_panfrost-glibc-aarch64.so",
        payload = DriverPayload.RawLibrary(
            sha256 = "063bcf0cacd6605458f01530e7fc4f4de43cda7d7a995d9518e1a6e38f5d0db6",
        ),
        driverPath = "/usr/local/lib64/libvulkan_panfrost.so",
        icdPath = "/usr/local/share/vulkan/icd.d/panfrost_icd.aarch64.json",
        apiVersion = "1.4.363",
    )

    private val turnip = GpuDriver(
        kind = GpuKind.TURNIP,
        probeId = "DRIVER_ID_MESA_TURNIP",
        label = "Adreno",
        // The .so needs libSPIRV-Tools.so and libxcb-keysyms.so.1, which mesa does not always pull in.
        packages = basePackages + listOf("spirv-tools", "xcb-util-keysyms"),
        // lfdevs turnip-26.3.0-devel-20260824, the Arch aarch64 vulkan-freedreno package (KGSL, glibc).
        url = "https://github.com/lfdevs/mesa-for-android-container/releases/download/turnip-26.3.0-devel-20260824/vulkan-freedreno-1-26.3.0-1-aarch64.pkg.tar.xz",
        payload = DriverPayload.ArchPackage(
            packageSha256 = "9824514d7180402d936f83f4ad422f338b7df31ff2804eab8a0badb13ee44a77",
            member = "usr/lib/libvulkan_freedreno.so",
            librarySha256 = "d7e22a8be00e94482a0bfc7b769f4c7c9b03573532f3257c42242d1502e9f69f",
        ),
        driverPath = "/usr/local/lib64/libvulkan_freedreno.so",
        icdPath = "/usr/local/share/vulkan/icd.d/freedreno_icd.aarch64.json",
        apiVersion = "1.4.359",
    )

    private val xclipse = GpuDriver(
        kind = GpuKind.XCLIPSE,
        probeId = "DRIVER_ID_MESA_RADV",
        label = "Xclipse 940 (experimental)",
        packages = basePackages,
        url = "asset://xclipse/libvulkan_radeon.so",
        payload = DriverPayload.RawLibrary(
            sha256 = "a38bd5478344b37d352d6bf1fc40f00700f9342805ff42f5f1e1e2e9246ed9df",
        ),
        driverPath = "/usr/local/lib64/libvulkan_radeon_xclipse.so",
        icdPath = "/usr/local/share/vulkan/icd.d/radeon_xclipse_icd.aarch64.json",
        apiVersion = "1.4.368",
        // Vulkan keeps the validated native Wayland SHM path: no Zink and no forced WSI debug.
        openGlEnv = emptyList(),
        extraEnv = emptyList(),
    )

    fun of(kind: GpuKind): GpuDriver = when (kind) {
        GpuKind.MALI -> mali
        GpuKind.TURNIP -> turnip
        GpuKind.XCLIPSE -> xclipse
    }

    fun installScript(driver: GpuDriver): String {
        val fallback = if (driver.kind == GpuKind.XCLIPSE) lavapipeProbe() + " && " else ""
        val base = pacmanInstall(driver.packages, upgrade = false) + " && " + fallback + fetch(driver)
        return when (driver.kind) {
            GpuKind.XCLIPSE -> base + " && " + xclipseSysfsSetupScript()
            else -> base + " && " + mesaZinkScript()
        }
    }

    private fun lavapipeProbe(): String {
        val icd = shellQuote(LAVAPIPE_ICD)
        return "{ VK_ICD_FILENAMES=$icd VK_DRIVER_FILES=$icd LIBGL_ALWAYS_SOFTWARE=1 " +
            "timeout 60 vulkaninfo --summary 2>/dev/null | grep -q 'DRIVER_ID_MESA_LLVMPIPE' || " +
            "{ echo 'lavapipe: the software fallback did not load'; false; }; }"
    }

    fun mesaZinkScript(): String {
        val json = """{"file_format_version":"1.0.0","ICD":{"library_path":"$MESA_ZINK_LIB"}}"""
        val bundle = shellQuote(MESA_ZINK_BUNDLE)
        val list = shellQuote("/tmp/omalauncher-mesa.list")
        val tarOk = "echo '$MESA_ZINK_TAR_SHA256  $MESA_ZINK_BUNDLE' | sha256sum -c -"
        val libOk = "echo '$MESA_ZINK_LIB_SHA256  $MESA_ZINK_LIB' | sha256sum -c -"
        val stamp = shellQuote(MESA_ZINK_STAMP)
        // Refuse a member that leaves the prefix or walks up. Then extract.
        // Arch's tar is GNU tar. It has no --no-absolute-names (that flag is
        // bsdtar) and exits 64 before unpacking. GNU tar already strips a
        // leading slash unless --absolute-names is set, which this script
        // does not pass.
        val members =
            "tar -tJf $bundle > $list && " +
                "! grep -Ev '^usr/local/omalauncher-mesa/' $list && " +
                "! grep -E '(^/|\\.\\.)' $list"
        val unpack =
            "$tarOk && $members && tar -xJf $bundle -C / && $libOk && rm -f $list && " +
                "echo '$MESA_ZINK_TAR_SHA256' > $stamp"
        return "{ grep -qx '$MESA_ZINK_TAR_SHA256' $stamp 2>/dev/null || { $unpack; }; } && rm -f $list && " +
            "mkdir -p ${shellQuote(MESA_EGL_JSON.substringBeforeLast('/'))} && " +
            "printf '%s\\n' ${shellQuote(json)} > ${shellQuote(MESA_EGL_JSON)}"
    }

    fun probeScript(driver: GpuDriver): String {
        // The guest still has SOFTWARE_ENV here. The loader prefers VK_DRIVER_FILES
        // over VK_ICD_FILENAMES, so both have to name this ICD or the check sees no driver.
        val exports = driver.env.joinToString(" ") { entry ->
            val key = entry.substringBefore("=")
            val value = entry.substringAfter("=")
            "export $key=${shellQuote(value)};"
        }
        val failure = shellQuote("Vulkan: the ${driver.label} driver did not load")
        val lavapipeCheck = "{ [ -f $LAVAPIPE_ICD ] || echo 'WARNING: lavapipe ICD missing (software fallback unavailable)'; }"
        val drmCheck = "{ [ -e /dev/dri/renderD128 ] && [ -r /dev/dri/renderD128 ] || { echo 'DRM: /dev/dri/renderD128 not accessible'; false; }; }"
        val sysfs = if (driver.kind == GpuKind.XCLIPSE) xclipseSysfsSetupScript() + " && " else ""
        val identityCheck = if (driver.kind == GpuKind.XCLIPSE) {
            " { echo \"\$vk\" | grep -Eq '0x144[Dd]|144[Dd]' || true; } &&" +
            " { echo \"\$vk\" | grep -Eq 'Xclipse|MAGELLAN|0x73A0|73A0' || { echo 'Vulkan: Xclipse identity not confirmed'; false; }; } &&"
        } else ""
        val glCheck = if (driver.kind == GpuKind.XCLIPSE) {
            ""
        } else {
            " { timeout 60 eglinfo -B -p surfaceless 2>/dev/null | grep 'renderer: zink' || { echo 'OpenGL: zink did not start on the GPU'; false; }; } &&"
        }
        return "{ $lavapipeCheck && $drmCheck && $sysfs unset LIBGL_ALWAYS_SOFTWARE VK_ICD_FILENAMES VK_DRIVER_FILES; " + exports +
            " vk=\$(timeout 60 vulkaninfo --summary 2>/dev/null); echo \"\$vk\" | grep -E 'deviceName|driverID|vendorID|deviceID';" +
            " { echo \"\$vk\" | grep -q ${shellQuote(driver.probeId)} || { echo $failure; false; }; } &&" +
            identityCheck +
            glCheck + " true; }"
    }

    fun manifestScript(driver: GpuDriver): String =
        "{ echo '${driver.librarySha256}  ${driver.driverPath}' | sha256sum -c - && " + writeManifest(driver) + "; }"

    /**
     * Linux libdrm needs these synthetic sysfs nodes for Xclipse render node enumeration.
     * proot's guest /sys is the app-private sysDir bind, not Android sysfs.
     * Idempotent; no-op if entries already exist.
     */
    fun xclipseSysfsSetupScript(): String =
        "{ XSYS=/sys; " +
            "if [ ! -e \"\$XSYS/dev/char/226:128/device\" ] || " +
            "[ ! -e \"\$XSYS/dev/char/226:0/device/subsystem\" ] || " +
            "[ ! -d \"\$XSYS/dev/char/226:0/device/drm\" ] || " +
            "! grep -q '^OF_COMPATIBLE_0=samsung,xclipse-940\$' \"\$XSYS/dev/char/226:0/device/uevent\" 2>/dev/null; then " +
            "mkdir -p \"\$XSYS/dev/char/226:0/device/drm\" \"\$XSYS/dev/char/226:128\" \"\$XSYS/bus/platform\" 2>/dev/null || true; " +
            "printf 'OF_FULLNAME=/sgpu\\nOF_COMPATIBLE_N=1\\nOF_COMPATIBLE_0=samsung,xclipse-940\\n' " +
            "> \"\$XSYS/dev/char/226:0/device/uevent\" 2>/dev/null || true; " +
            "ln -sfn /sys/bus/platform \"\$XSYS/dev/char/226:0/device/subsystem\" 2>/dev/null || true; " +
            "ln -sfn /sys/dev/char/226:0/device \"\$XSYS/dev/char/226:128/device\" 2>/dev/null || true; " +
            "printf 'omalauncher-xclipse-sysfs synthetic\\n' > \"\$XSYS/.omalauncher-xclipse-sysfs\" 2>/dev/null || true; " +
            "fi; }"

    fun xclipseSysfsCleanupScript(): String =
        "{ XSYS=/sys; " +
            "if [ -f \"\$XSYS/.omalauncher-xclipse-sysfs\" ]; then " +
            "rm -f \"\$XSYS/dev/char/226:128/device\" \"\$XSYS/dev/char/226:0/device/subsystem\" " +
            "\"\$XSYS/dev/char/226:0/device/uevent\" \"\$XSYS/.omalauncher-xclipse-sysfs\" 2>/dev/null || true; " +
            "rmdir \"\$XSYS/dev/char/226:128\" \"\$XSYS/dev/char/226:0/device/drm\" " +
            "\"\$XSYS/dev/char/226:0/device\" \"\$XSYS/dev/char/226:0\" 2>/dev/null || true; " +
            "fi; }"

    private fun fetch(driver: GpuDriver): String {
        val download = when (val payload = driver.payload) {
            is DriverPayload.RawLibrary -> rawDownload(driver, payload)
            is DriverPayload.ArchPackage -> packageDownload(driver, payload)
        }
        return """
            { echo '${driver.librarySha256}  ${driver.driverPath}' | sha256sum -c - 2>/dev/null || { $download; }; } &&
            ${writeManifest(driver)}
            """.trimIndent().replace("\n", " ")
    }

    private fun writeManifest(driver: GpuDriver): String {
        val icdDir = driver.icdPath.substringBeforeLast('/')
        val icd = """{"file_format_version":"1.0.1","ICD":{"library_path":"${driver.driverPath}","api_version":"${driver.apiVersion}"}}"""
        return "mkdir -p ${shellQuote(icdDir)} && printf '%s\\n' ${shellQuote(icd)} > ${shellQuote(driver.icdPath)}"
    }

    private fun rawDownload(driver: GpuDriver, payload: DriverPayload.RawLibrary): String {
        val tmp = "/tmp/omalauncher-gpu.so"
        val source = if (driver.url.startsWith("asset://")) {
            val staged = when (driver.kind) {
                GpuKind.XCLIPSE -> XCLIPSE_BUNDLE
                else -> XCLIPSE_BUNDLE
            }
            "cp ${shellQuote(staged)} $tmp"
        } else {
            "curl -fL --retry 3 -o $tmp ${driver.url}"
        }
        val body = """
            $source &&
            echo '${payload.sha256}  $tmp' | sha256sum -c - &&
            install -Dm755 $tmp ${driver.driverPath}
            """.trimIndent().replace("\n", " ")
        return guarded(body)
    }

    private fun packageDownload(driver: GpuDriver, payload: DriverPayload.ArchPackage): String {
        requireSafeMember(payload.member)
        val pkg = "/tmp/omalauncher-gpu.pkg.tar.xz"
        val dir = "/tmp/omalauncher-gpu-extract"
        val body = """
            curl -fL --retry 3 -o $pkg ${driver.url} &&
            echo '${payload.packageSha256}  $pkg' | sha256sum -c - &&
            rm -rf $dir && mkdir -p $dir &&
            tar -xJf $pkg -C $dir ${payload.member} &&
            echo '${payload.librarySha256}  $dir/${payload.member}' | sha256sum -c - &&
            install -Dm755 $dir/${payload.member} ${driver.driverPath}
            """.trimIndent().replace("\n", " ")
        return guarded(body)
    }

    private fun guarded(body: String): String =
        "{ trap 'rm -rf /tmp/omalauncher-gpu.so /tmp/omalauncher-gpu.pkg.tar.xz /tmp/omalauncher-gpu-extract' EXIT; $body; }"

    private fun requireSafeMember(member: String) {
        val parts = member.split('/')
        require(
            member.isNotEmpty() &&
                !member.startsWith("/") &&
                ".." !in parts &&
                parts.none { it.isEmpty() } &&
                "'" !in member &&
                " " !in member,
        ) { "unsafe archive member" }
    }
}
