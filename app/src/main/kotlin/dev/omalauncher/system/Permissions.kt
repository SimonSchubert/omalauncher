package dev.omalauncher.system

import android.content.Context
import android.content.pm.PackageManager

fun Context.hasPermission(permission: String): Boolean = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
