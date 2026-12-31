package dev.omalauncher.storage

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.annotation.RequiresApi
import dev.omalauncher.system.declares
import java.io.File

/**
 * Android shows an app without all files access only the files it made in shared storage itself, and lets it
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

    fun canAskForAllFiles(context: Context): Boolean = supported() && context.declares(Manifest.permission.MANAGE_EXTERNAL_STORAGE)

    fun hasAllFiles(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    @RequiresApi(Build.VERSION_CODES.R)
    fun allFilesSettings(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
