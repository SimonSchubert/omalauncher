package dev.omalauncher.pp.linux

data class LinuxApp(
    val name: String,
    val exec: String,
    val terminal: Boolean,
    /** Desktop file id (foot.desktop -> "foot"); GUI apps usually use it as their Wayland app_id. */
    val id: String,
    val wmClass: String?,
    val icon: String? = null,
)

fun LinuxApp.matches(appId: String): Boolean {
    val id = appId.lowercase()
    return this.id.lowercase() == id || wmClass?.lowercase() == id || this.id.substringAfterLast('.').lowercase() == id
}
