package dev.omalauncher.linux

import android.content.Context
import dev.omalauncher.storage.LauncherData
import java.io.File

fun launcherBinds(context: Context): List<Pair<String, File>> =
    listOf(
        "${Proot.GUEST_HOME}/.local/share/omarchy" to LauncherData.omarchyDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/widgets" to LauncherData.widgetsDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/style" to LauncherData.styleDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/home" to LauncherData.homeDir(context),
        "${Proot.GUEST_HOME}/.config/omarchy/themes" to LauncherData.userThemesDir(context),
        "${Proot.GUEST_HOME}/.config/omarchy/backgrounds" to LauncherData.userBackgroundsDir(context),
    )
