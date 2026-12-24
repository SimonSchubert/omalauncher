package dev.omalauncher.storage

import android.annotation.SuppressLint
import android.os.Build
import android.os.Environment
import java.io.File

/**
 * Android shows an app without the storage permission only the files it made in shared storage itself, and lets it
 * make them only where they belong (any file in Download and Documents, pictures in Pictures and DCIM, …). Android 10
 * gives it no path into it at all.
 */
object PhoneStorage {
    /** Where Linux sees it, as Termux and Android's own shell do: a guest path, not Android's. */
    @SuppressLint("SdCardPath")
    const val GUEST = "/sdcard"

    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** The storage itself, /storage/emulated/0 for the phone's owner. */
    val root: File get() = Environment.getExternalStorageDirectory()
}
