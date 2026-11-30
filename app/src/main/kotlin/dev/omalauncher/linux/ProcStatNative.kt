package dev.omalauncher.linux

import android.util.Log

object ProcStatNative {
    private val loaded by lazy {
        try {
            System.loadLibrary("procstat")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.w("ProcShim", "/proc/stat is counted without procstat", e)
            false
        }
    }

    fun cpuTicks(proc: String): LongArray? = if (loaded) ticks(proc) else null

    @JvmStatic external fun ticks(proc: String): LongArray?
}
