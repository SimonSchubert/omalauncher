package dev.omalauncher.pp.linux

import android.content.Context
import dev.omalauncher.pp.storage.LauncherData
import java.io.File

fun launcherBinds(context: Context): List<Pair<String, File>> =
    listOf(
        "${Proot.GUEST_HOME}/.local/share/omarchy" to LauncherData.omarchyDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/widgets" to LauncherData.widgetsDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/style" to LauncherData.styleDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/home" to LauncherData.homeDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/apps" to LauncherData.appsDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/focus" to LauncherData.focusDir(context),
        "${Proot.GUEST_HOME}/.config/omalauncher/jobs" to LauncherData.jobsDir(context),
        "${Proot.GUEST_HOME}/.config/omarchy/themes" to LauncherData.userThemesDir(context),
        "${Proot.GUEST_HOME}/.config/omarchy/backgrounds" to LauncherData.userBackgroundsDir(context),
    )
