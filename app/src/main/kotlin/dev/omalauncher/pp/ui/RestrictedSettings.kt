package dev.omalauncher.pp.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageInstaller
import android.os.Build

internal object RestrictedSettings {
    private val CONFIRMED = setOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS)

    @SuppressLint("InlinedApi")
    fun blocks(
        permission: String,
        sdk: Int,
        source: Int?,
    ): Boolean = permission in CONFIRMED && sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM && source != PackageInstaller.PACKAGE_SOURCE_STORE

    @SuppressLint("InlinedApi")
    fun blocksAccessibility(
        sdk: Int,
        source: Int?,
    ): Boolean = sdk >= Build.VERSION_CODES.TIRAMISU && source != PackageInstaller.PACKAGE_SOURCE_STORE

    fun source(context: Context): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { context.packageManager.getInstallSourceInfo(context.packageName).packageSource }.getOrNull()
        } else {
            null
        }
}
