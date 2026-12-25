package dev.omalauncher.pp.linux

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.omalauncher.pp.storage.LauncherData
import dev.omalauncher.pp.R
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.FileNotFoundException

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
    )?.let(GpuDrivers::of)

    val supported = spec != null

    val driverLabel: String get() = spec?.label ?: ""

    var wanted by mutableStateOf(prefs.getBoolean(WANTED, false))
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
        val mesaCurrent = runCatching { proot.hostFile(GpuDrivers.MESA_ZINK_STAMP).readText().trim() }
            .getOrNull() == GpuDrivers.MESA_ZINK_TAR_SHA256
        // The APK pins a newer driver than the one that passed (or none was recorded yet).
        val driverCurrent = prefs.getString(DRIVER_SHA, null) == driver.librarySha256
        if (driverCurrent && mesaCurrent && prefs.getString(CHECKED_BUILD, null) == build) {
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
        val ok = when {
            !driverCurrent -> {
                Log.i(TAG, "the pinned driver changed, installing it and checking again")
                stageMesaBundle()
                run(R.string.linux_job_installing, GpuDrivers.updateScript(driver) + " && " + GpuDrivers.probeScript(driver))
            }
            mesaCurrent -> {
                Log.i(TAG, "system changed since the last GPU check, checking again")
                run(R.string.linux_job_checking, GpuDrivers.probeScript(driver))
            }
            else -> {
                Log.i(TAG, "the patched Mesa changed, installing it and checking again")
                stageMesaBundle()
                run(R.string.linux_job_installing, GpuDrivers.mesaZinkScript() + " && " + GpuDrivers.probeScript(driver))
            }
        }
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
        stageMesaBundle()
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
        prefs.edit { putBoolean(WANTED, false).remove(CHECKED_BUILD).remove(DRIVER_SHA) }
        wanted = false
        active = false
        state = JobState.Idle
        proot.graphicsEnv = SOFTWARE_ENV
        spec?.let(::conceal)
    }

    private fun activate(driver: GpuDriver) {
        active = true
        proot.graphicsEnv = if (prefs.getBoolean(NEEDS_RETRY_ENV, false)) driver.env + driver.retryEnv else driver.env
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

    /**
     * Runs [script]; on success remembers the build it passed on, the GPU's name from vulkaninfo
     * and the driver's hash. Every script that reaches here leaves the pinned library in place:
     * [recheck] only skips the install when the recorded hash is already the pinned one.
     */
    private suspend fun run(
        @StringRes action: Int,
        script: String,
        lock: Mutex? = null,
    ): Boolean {
        val (ok, tail) = proot.trackedJob(action, script, lock) { state = it }
        val name = tail.toList().firstNotNullOfOrNull { DEVICE_NAME.find(it)?.groupValues?.get(1) }
        Log.i(TAG, "${context.getString(action)}: ${if (ok) "ok, $name" else "failed"}")
        if (ok) {
            device = name
            prefs.edit {
                putString(CHECKED_BUILD, build).putString(DEVICE, name).putString(DRIVER_SHA, spec?.librarySha256)
                if (name != null) putBoolean(NEEDS_RETRY_ENV, tail.toList().any { GpuDrivers.PASSED_ON_RETRY in it })
            }
        }
        return ok
    }

    companion object {
        private const val TAG = "gpu"
        private const val WANTED = "gpu_wanted"
        private const val CHECKED_BUILD = "gpu_checked_build"
        private const val DEVICE = "gpu_device"
        private const val DRIVER_SHA = "gpu_driver_sha256"
        private const val NEEDS_RETRY_ENV = "gpu_needs_retry_env"

        private val DEVICE_NAME = Regex("""deviceName\s*=\s*(.+)""")
    }
}
