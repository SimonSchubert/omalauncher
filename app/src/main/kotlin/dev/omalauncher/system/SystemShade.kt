package dev.omalauncher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import dev.omalauncher.ScreenAgent

internal enum class SystemShade(
    val word: String,
    private val expand: String,
    private val globalAction: Int,
) {
    Notifications("notifications", "expandNotificationsPanel", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
    QuickSettings("quick-settings", "expandSettingsPanel", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
    ;

    @SuppressLint("WrongConstant")
    fun open(context: Context) {
        runCatching {
            val statusBar = checkNotNull(context.getSystemService("statusbar"))
            statusBar.javaClass.getMethod(expand).invoke(statusBar)
        }.onFailure { if (!ScreenAgent.perform(globalAction)) Log.w("SystemShade", "cannot open $word", it) }
    }

    companion object {
        fun of(word: String): SystemShade? = entries.firstOrNull { it.word == word }
    }
}
