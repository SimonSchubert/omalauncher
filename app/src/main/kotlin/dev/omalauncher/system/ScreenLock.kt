package dev.omalauncher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class ScreenLock : AccessibilityService() {
    @MainThread
    override fun onServiceConnected() {
        connected = this
    }

    @MainThread
    override fun onUnbind(intent: Intent?): Boolean {
        if (connected === this) connected = null
        return super.onUnbind(intent)
    }

    @MainThread
    override fun onDestroy() {
        if (connected === this) connected = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    companion object {
        private var connected by mutableStateOf<ScreenLock?>(null)

        @Volatile private var declaredHere: Boolean? = null

        val on: Boolean get() = connected != null

        fun declared(context: Context): Boolean =
            declaredHere ?: runCatching { context.packageManager.getServiceInfo(ComponentName(context, ScreenLock::class.java), 0) }.isSuccess.also { declaredHere = it }

        @MainThread
        fun lock(): Boolean = perform(GLOBAL_ACTION_LOCK_SCREEN)

        @MainThread
        internal fun perform(action: Int): Boolean = connected?.performGlobalAction(action) == true

        fun settings(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
