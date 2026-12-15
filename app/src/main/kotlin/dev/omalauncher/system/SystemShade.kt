package dev.omalauncher.system

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.util.Log

internal enum class SystemShade(
    val action: String,
    private val method: String,
    private val accessibilityAction: Int,
) {
    Notifications("notifications", "expandNotificationsPanel", AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
    QuickSettings("quick-settings", "expandSettingsPanel", AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
    ;

    fun open(context: Context): Boolean {
        val statusBar = runCatching {
            val service = checkNotNull(context.getSystemService("statusbar"))
            // Android restricts the String overload of expandSettingsPanel separately.
            service.javaClass.getMethod(method).invoke(service)
        }
        if (statusBar.isSuccess || ScreenLock.perform(accessibilityAction)) return true
        Log.w("SystemShade", "Could not open the Android panel: $action", statusBar.exceptionOrNull())
        return false
    }

    companion object {
        const val SPLIT = "split-shade"

        fun forAction(action: String): SystemShade? = entries.firstOrNull { it.action == action }

        fun forSwipe(choice: String, startedOnRight: Boolean): SystemShade? =
            if (choice == SPLIT) {
                if (startedOnRight) QuickSettings else Notifications
            } else {
                forAction(choice)
            }

        fun startsOnRight(x: Float, width: Int): Boolean = width > 0 && x >= width / 2f
    }
}
