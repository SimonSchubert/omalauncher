package dev.omalauncher.system

import android.content.Context
import android.content.pm.PackageManager

fun Context.hasPermission(permission: String): Boolean = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

@Volatile private var requested: Set<String>? = null

fun Context.declares(permission: String): Boolean = permission in (requested ?: requestedPermissions().also { requested = it })

@Suppress("DEPRECATION")
private fun Context.requestedPermissions(): Set<String> =
    packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
