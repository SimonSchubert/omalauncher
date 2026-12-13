package dev.omalauncher.linux

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

/**
 * Each driver is a prerelease and talks to a kernel interface that Android updates can change, so it is only used
 * after a check passes, and checked again after every system update; until then apps render in software.
 */
class Gpu(
    private val context: Context,
    private val proot: Proot,
    private val pacman: Pacman,
) {
    private val prefs = LauncherData.prefs(context)

    private val spec: GpuDriver? = gpuKind(
        File("/dev/mali0").exists(),
        File("/dev/kgsl-3d0").exists(),
        runCatching { File("/sys/class/kgsl/kgsl-3d0/gpu_model").readText() }.getOrNull(),
        hasXclipse = xclipseIdentity() && xclipseAssetsBundled(),
    )?.let(GpuDrivers::of)

    private fun xclipseAssetsBundled(): Boolean =
        runCatching {
            val zink = mutableSetOf<String>()
            context.assets.list(GpuDrivers.ZINK_ASSET_DIR)?.forEach { name ->
                if (name == "gbm") {
                    context.assets.list("${GpuDrivers.ZINK_ASSET_DIR}/gbm")?.forEach { zink += "gbm/$it" }
                } else {
                    zink += name
                }
            }
            val radvBundled = context.assets.list("xclipse")?.contains("libvulkan_radeon.so") == true
            GpuDrivers.xclipseBundled(zink, radvBundled)
        }.getOrDefault(false)

    val supported = spec != null

    val driverLabel: String get() = spec?.label ?: ""
    val isXclipseExperimental: Boolean get() = spec?.kind == GpuKind.XCLIPSE

    var wanted by mutableStateOf(prefs.getBoolean(WANTED, false))
        private set

    var zinkWanted by mutableStateOf(prefs.getBoolean(ZINK_WANTED, false))
        private set

    var active by mutableStateOf(false)
        private set

    var device by mutableStateOf(prefs.getString(DEVICE, null))
        private set

    var state by mutableStateOf<JobState>(JobState.Idle)
        private set

    /** What changes under the driver: the kernel and Android's own GPU driver come with system updates. */
    private val build get() = Build.FINGERPRINT + " " + System.getProperty("os.version")

    suspend fun recheck() {
        val driver = spec ?: return
        if (!wanted || active || state is JobState.Working) return
        if (!proot.hostFile(driver.driverPath).isFile) return turnOff()
        if (driver.kind == GpuKind.XCLIPSE) {
            recheckXclipse(driver)
            return
        }
        val mesaCurrent = runCatching { proot.hostFile(GpuDrivers.MESA_ZINK_STAMP).readText().trim() }
            .getOrNull() == GpuDrivers.MESA_ZINK_TAR_SHA256
        if (mesaCurrent && prefs.getString(CHECKED_BUILD, null) == build) {
            if (!proot.hostFile(driver.icdPath).isFile) {
                retireLegacyManifest(driver)
                if (!run(R.string.linux_job_installing, GpuDrivers.manifestScript(driver))) {
                    proot.graphicsEnv = SOFTWARE_ENV
                    conceal(driver)
                    return
                }
            }
            return activate(driver)
        }
        val ok = if (mesaCurrent) {
            Log.i(TAG, "system changed since the last GPU check, checking again")
            run(R.string.linux_job_checking, GpuDrivers.probeScript(driver))
        } else {
            Log.i(TAG, "the patched Mesa changed, installing it and checking again")
            stageMesaBundle()
            run(R.string.linux_job_installing, GpuDrivers.mesaZinkScript() + " && " + GpuDrivers.probeScript(driver))
        }
        if (ok) {
            activate(driver)
        } else {
            proot.graphicsEnv = SOFTWARE_ENV
            conceal(driver)
        }
    }

    private suspend fun recheckXclipse(driver: GpuDriver) {
        val installed = proot.hostFile(driver.driverPath)
        val current = installed.isFile && installed.length() > 0L
        if (current && prefs.getString(CHECKED_BUILD, null) == build && proot.hostFile(driver.icdPath).isFile) {
            if (zinkWanted && !zinkStaged()) stageZinkBundle()
            val ok = run(R.string.linux_job_checking, GpuDrivers.probeScript(driver))
            if (ok) { activate(driver) } else { proot.graphicsEnv = SOFTWARE_ENV; conceal(driver) }
            return
        }
        Log.i(TAG, "xclipse driver missing/stale or system changed, installing/checking again")
        stageXclipseBundle()
        if (zinkWanted) stageZinkBundle()
        val script = GpuDrivers.installScript(driver) + " && " + GpuDrivers.probeScript(driver)
        val ok = run(R.string.linux_job_installing, script)
        if (ok) {
            activate(driver)
        } else {
            proot.graphicsEnv = SOFTWARE_ENV
            conceal(driver)
        }
    }

    suspend fun turnOn() {
        val driver = spec ?: return
        if (state is JobState.Working) return
        prefs.edit { putBoolean(WANTED, true) }
        wanted = true
        if (driver.kind == GpuKind.XCLIPSE) stageXclipseBundle() else stageMesaBundle()
        retireLegacyManifest(driver)
        val script = GpuDrivers.installScript(driver) + " && " + GpuDrivers.probeScript(driver)
        if (run(R.string.linux_job_installing, script, pacman.lock)) {
            activate(driver)
        } else {
            prefs.edit { putBoolean(WANTED, false) }
            wanted = false
            active = false
            proot.graphicsEnv = SOFTWARE_ENV
            conceal(driver)
        }
    }

    /** The ICD manifest goes: while it exists the Vulkan loader finds it with no env var set. */
    fun turnOff() {
        prefs.edit { putBoolean(WANTED, false).remove(CHECKED_BUILD) }
        wanted = false
        active = false
        state = JobState.Idle
        proot.graphicsEnv = SOFTWARE_ENV
        spec?.let(::conceal)
    }

    fun lavapipeAvailable(): Boolean = proot.hostFile(LAVAPIPE_ICD).isFile

    fun drmRenderNodeAccessible(): Boolean {
        val node = File("/dev/dri/renderD128")
        return node.exists() && node.canRead() && node.canWrite()
    }

    fun xclipseSysfsPrepared(): Boolean = proot.xclipseSysfsPrepared()

    private fun activate(driver: GpuDriver) {
        active = true
        val existingLd = driver.env.firstOrNull { it.startsWith("LD_LIBRARY_PATH=") }?.substringAfter("=")
        proot.graphicsEnv = driver.env +
            GpuDrivers.zinkEnv(zinkWanted && driver.kind == GpuKind.XCLIPSE, existingLd)
    }

    fun zinkStaged(): Boolean =
        spec?.kind == GpuKind.XCLIPSE &&
            GpuDrivers.ZINK_ASSETS.all { name ->
                val file = proot.hostFile("${GpuDrivers.ZINK_LIB}/$name")
                file.isFile && file.length() > 0L && sha256(file) == GpuDrivers.ZINK_ASSET_SHA256[name]
            } &&
            GpuDrivers.ZINK_ALIASES.all { (alias, target) ->
                GpuDrivers.zinkAliasOk(proot.hostFile(GpuDrivers.ZINK_LIB), alias, target)
            }

    suspend fun setZink(on: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (on) {
            val driver = spec
            if (driver?.kind != GpuKind.XCLIPSE || !xclipseIdentity() || !stageZinkBundle()) {
                Log.w(TAG, "zink runtime not staged (identity/abi/glibc check failed)")
                return@withContext false
            }
            prefs.edit { putBoolean(ZINK_WANTED, true) }
            zinkWanted = true
        } else {
            prefs.edit { putBoolean(ZINK_WANTED, false) }
            zinkWanted = false
            runCatching {
                LauncherData.deleteTree(proot.hostFile(GpuDrivers.ZINK_BUNDLE_DIR))
                LauncherData.deleteTree(proot.hostFile("${GpuDrivers.ZINK_BUNDLE_DIR}.staging"))
                LauncherData.deleteTree(proot.hostFile("${GpuDrivers.ZINK_BUNDLE_DIR}.backup"))
            }
                .onFailure { Log.w(TAG, "zink runtime unstage failed", it) }
        }
        if (active) spec?.let(::activate)
        true
    }

    private fun stageZinkBundle(): Boolean {
        if (Build.SUPPORTED_ABIS.none { it.startsWith("arm64") }) {
            Log.w(TAG, "zink runtime requires arm64")
            return false
        }
        val libc = runCatching {
            proot.hostFile("/lib/libc.so.6").inputStream().use { it.readBytes() }
        }.getOrNull()
        if (libc == null || !libc.decodeToString().contains("GLIBC_${GpuDrivers.ZINK_GLIBC_MIN}")) {
            Log.w(TAG, "zink runtime requires glibc >= ${GpuDrivers.ZINK_GLIBC_MIN} in the rootfs")
            return false
        }
        val missingDep = GpuDrivers.ZINK_SYSTEM_DEPS.firstOrNull { !proot.hostFile(it).isFile }
        if (missingDep != null) {
            Log.w(TAG, "zink runtime requires $missingDep in the rootfs")
            return false
        }
        val bundleDir = proot.hostFile(GpuDrivers.ZINK_BUNDLE_DIR)
        val stagingDir = proot.hostFile("${GpuDrivers.ZINK_BUNDLE_DIR}.staging")
        val backupDir = proot.hostFile("${GpuDrivers.ZINK_BUNDLE_DIR}.backup")
        runCatching {
            LauncherData.deleteTree(stagingDir)
            LauncherData.deleteTree(backupDir)
        }.onFailure { Log.w(TAG, "zink runtime staging cleanup failed", it) }
        val stagingLib = File(stagingDir, "lib")
        stagingLib.mkdirs()
        for (name in GpuDrivers.ZINK_ASSETS) {
            val dest = File(stagingLib, name)
            dest.parentFile?.mkdirs()
            val input = try {
                context.assets.open("${GpuDrivers.ZINK_ASSET_DIR}/$name")
            } catch (_: FileNotFoundException) {
                Log.w(TAG, "zink runtime asset missing: $name")
                runCatching { LauncherData.deleteTree(stagingDir) }
                return false
            }
            input.use { src -> dest.outputStream().use { src.copyTo(it) } }
            if (sha256(dest) != GpuDrivers.ZINK_ASSET_SHA256[name]) {
                Log.w(TAG, "zink runtime asset hash mismatch: $name")
                runCatching { LauncherData.deleteTree(stagingDir) }
                return false
            }
        }
        if (!GpuDrivers.createZinkAliases(stagingLib)) {
            Log.w(TAG, "zink runtime alias staging failed")
            runCatching { LauncherData.deleteTree(stagingDir) }
            return false
        }
        bundleDir.parentFile?.mkdirs()
        if (bundleDir.exists() && !bundleDir.renameTo(backupDir)) {
            Log.w(TAG, "zink runtime staging swap failed")
            runCatching { LauncherData.deleteTree(stagingDir) }
            return false
        }
        if (!stagingDir.renameTo(bundleDir)) {
            Log.w(TAG, "zink runtime staging swap failed")
            if (backupDir.exists()) backupDir.renameTo(bundleDir)
            runCatching { LauncherData.deleteTree(stagingDir) }
            return false
        }
        runCatching { LauncherData.deleteTree(backupDir) }
            .onFailure { Log.w(TAG, "zink runtime backup cleanup failed", it) }
        return true
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun conceal(driver: GpuDriver) {
        proot.hostFile(driver.icdPath).delete()
        retireLegacyManifest(driver)
    }

    private fun retireLegacyManifest(driver: GpuDriver) = GpuDrivers.retireLegacyManifest(driver, proot.hostFile(GpuDrivers.LEGACY_MALI_ICD))

    private fun stageMesaBundle() {
        val dest = proot.hostFile(GpuDrivers.MESA_ZINK_BUNDLE)
        val input = try {
            context.assets.open("mesa-zink/mesa-zink.tar.xz")
        } catch (_: FileNotFoundException) {
            return
        }
        dest.parentFile?.mkdirs()
        input.use { src -> dest.outputStream().use { src.copyTo(it) } }
    }

    private fun stageXclipseBundle() {
        val dest = proot.hostFile(GpuDrivers.XCLIPSE_BUNDLE)
        val input = try {
            context.assets.open("xclipse/libvulkan_radeon.so")
        } catch (_: FileNotFoundException) {
            Log.w(TAG, "xclipse driver asset missing")
            return
        }
        dest.parentFile?.mkdirs()
        input.use { src -> dest.outputStream().use { src.copyTo(it) } }
    }

    private suspend fun run(
        @StringRes action: Int,
        script: String,
        lock: Mutex? = null,
    ): Boolean {
        withContext(Dispatchers.IO) { shellSyntaxError(script) }?.let { error ->
            Log.e(TAG, "refusing a script that sh -n rejects: $error")
            state = JobState.Failed(listOf(error))
            return false
        }
        val (ok, tail) = proot.trackedJob(action, script, lock) { state = it }
        val name = tail.toList().firstNotNullOfOrNull { DEVICE_NAME.find(it)?.groupValues?.get(1) }
        Log.i(TAG, "${context.getString(action)}: ${if (ok) "ok, $name" else "failed"}")
        if (ok) {
            device = name
            prefs.edit { putString(CHECKED_BUILD, build).putString(DEVICE, name) }
        }
        return ok
    }

    companion object {
        private const val TAG = "gpu"
        private const val WANTED = "gpu_wanted"
        private const val CHECKED_BUILD = "gpu_checked_build"
        private const val DEVICE = "gpu_device"
        private const val ZINK_WANTED = "gpu_zink_wanted"

        private val DEVICE_NAME = Regex("""deviceName\s*=\s*(.+)""")
    }
}
