package dev.omalauncher.pp.system

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import androidx.core.content.edit

/** Android gives its assistant app texts and the call log without asking the user, and takes them back with the role. */
class AssistantGrants(
    private val held: (String) -> Boolean,
    private val isAssistant: () -> Boolean,
    private val agreed: Agreed,
) {
    interface Agreed {
        operator fun contains(permission: String): Boolean

        operator fun set(
            permission: String,
            agreed: Boolean,
        )
    }

    fun sync() {
        for (permission in GIVEN) {
            if (!held(permission)) {
                if (permission in agreed) agreed[permission] = false
            } else if (permission !in agreed && !isAssistant()) {
                agreed[permission] = true
            }
        }
    }

    fun allows(permission: String) = held(permission) && !unconfirmed(permission)

    fun unconfirmed(permission: String) = permission in GIVEN && held(permission) && permission !in agreed && isAssistant()

    fun agree(vararg permissions: String) = permissions.forEach { if (held(it)) agreed[it] = true }

    fun withdraw(vararg permissions: String): Boolean {
        if (!isAssistant()) return false
        permissions.forEach { agreed[it] = false }
        return true
    }

    companion object {
        private const val PREFS = "assistant"

        val GIVEN = listOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.READ_CALL_LOG)

        fun of(context: Context): AssistantGrants {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return AssistantGrants(
                held = context::hasPermission,
                isAssistant = { context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT) },
                agreed =
                    object : Agreed {
                        override fun contains(permission: String) = prefs.getBoolean(permission, false)

                        override fun set(
                            permission: String,
                            agreed: Boolean,
                        ) = prefs.edit { if (agreed) putBoolean(permission, true) else remove(permission) }
                    },
            )
        }
    }
}
