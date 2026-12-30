package dev.omalauncher.system

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

enum class NavigationMode {
    Buttons,
    TwoButton,
    Gestures,
    Unknown,
    ;

    val key: String
        get() =
            when (this) {
                Buttons -> BUTTONS
                TwoButton -> TWO_BUTTON
                Gestures -> GESTURES
                Unknown -> UNKNOWN
            }

    companion object {
        const val BUTTONS = "buttons"
        const val TWO_BUTTON = "two-buttons"
        const val GESTURES = "gestures"
        const val UNKNOWN = "unknown"
        const val SECURE_KEY = "navigation_mode"
        const val HONOR_GESTURE_KEY = "secure_gesture_navigation"
        const val SETTINGS_ACTION = "com.android.settings.NAVIGATION_MODE_SETTINGS"
        const val GESTURE_SETTINGS_ACTION = "com.android.settings.GESTURE_NAVIGATION_SETTINGS"
        const val BUTTON_SETTINGS_ACTION = "com.android.settings.BUTTON_NAVIGATION_SETTINGS"

        fun of(
            interaction: Int?,
            secure: Int?,
        ): NavigationMode = fromCode(interaction) ?: fromCode(secure) ?: Unknown

        fun fromKey(key: String): NavigationMode? =
            when (key) {
                BUTTONS -> Buttons
                TWO_BUTTON -> TwoButton
                GESTURES -> Gestures
                UNKNOWN -> Unknown
                else -> null
            }

        fun current(context: Context): NavigationMode = of(interactionMode(context), secureMode(context))

        fun apply(
            context: Context,
            mode: NavigationMode,
        ): Boolean {
            val honor = honor(Build.MANUFACTURER)
            val value = secureValue(mode, honor) ?: return false
            if (!context.declares(Manifest.permission.WRITE_SECURE_SETTINGS)) return false
            if (!context.hasPermission(Manifest.permission.WRITE_SECURE_SETTINGS)) return false
            return try {
                val written = Settings.Secure.putInt(context.contentResolver, SECURE_KEY, value)
                if (written) writeHonorGesture(context, mode, honor)
                written && switched(interactionMode(context), secureMode(context), mode)
            } catch (_: SecurityException) {
                false
            }
        }

        fun openSettings(context: Context): Boolean {
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK
            val intents =
                listOf(
                    Intent(SETTINGS_ACTION),
                    Intent(GESTURE_SETTINGS_ACTION),
                    Intent(BUTTON_SETTINGS_ACTION),
                    Intent(Settings.ACTION_SETTINGS),
                )
            for (intent in intents) {
                try {
                    context.startActivity(intent.addCategory(Intent.CATEGORY_DEFAULT).addFlags(flags))
                    return true
                } catch (_: ActivityNotFoundException) {
                } catch (_: SecurityException) {
                }
            }
            return false
        }

        internal fun fromCode(code: Int?): NavigationMode? =
            when (code) {
                0, 101 -> Buttons
                1 -> TwoButton
                2, 105, 106 -> Gestures
                else -> null
            }

        internal fun honor(manufacturer: String): Boolean {
            val maker = manufacturer.lowercase()
            return maker == "honor" || maker == "huawei"
        }

        internal fun secureValue(
            mode: NavigationMode,
            honor: Boolean = false,
        ): Int? =
            when (mode) {
                Buttons -> if (honor) 101 else 0
                TwoButton -> 1
                Gestures -> if (honor) 105 else 2
                Unknown -> null
            }

        internal fun switched(
            interaction: Int?,
            secure: Int?,
            wanted: NavigationMode,
        ): Boolean = if (interaction != null) fromCode(interaction) == wanted else of(interaction, secure) == wanted

        private fun interactionMode(context: Context): Int? {
            val id = context.resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
            if (id == 0) return null
            return runCatching { context.resources.getInteger(id) }.getOrNull()
        }

        private fun secureMode(context: Context): Int? =
            runCatching { Settings.Secure.getInt(context.contentResolver, SECURE_KEY) }.getOrNull()

        private fun writeHonorGesture(
            context: Context,
            mode: NavigationMode,
            honor: Boolean,
        ) {
            if (!honor) return
            val gesture =
                when (mode) {
                    Gestures -> 1
                    Buttons, TwoButton -> 0
                    Unknown -> return
                }
            Settings.Secure.putInt(context.contentResolver, HONOR_GESTURE_KEY, gesture)
        }
    }
}
