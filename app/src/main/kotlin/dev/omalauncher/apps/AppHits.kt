package dev.omalauncher.apps

import androidx.compose.ui.graphics.ImageBitmap
import dev.omalauncher.Runtime
import dev.omalauncher.linux.AppRemoval
import dev.omalauncher.linux.LinuxApp
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.widgets.WidgetSpec
import dev.omalauncher.widgets.lang.STORE_APP
import dev.omalauncher.widgets.runtime.NotificationDots

internal sealed interface AppHit {
    val key: String
    val label: String

    val spoken: String get() = label

    val alias: String? get() = null

    fun paused(runtime: Runtime) = false

    val hasDot: Boolean get() = false

    data class Linux(
        val app: LinuxApp,
        val removal: AppRemoval? = null,
    ) : AppHit {
        override val key get() = "l:" + app.id
        override val label get() = app.name
    }

    data class Android(
        val app: AndroidApp,
    ) : AppHit {
        override val key get() = "a:" + app.key
        override val label get() = app.label
        override val spoken get() = app.spoken
        override val alias get() = if (app.profile != null) "${app.label} ${if (app.clone) "clone" else "work"}" else null

        override val hasDot get() = NotificationDots.has(app.component.packageName, app.profile)

        override fun paused(runtime: Runtime) = runtime.androidApps.paused(app.profile)
    }

    data class Owl(
        val spec: WidgetSpec,
    ) : AppHit {
        override val key get() = "o:" + spec.file.name
        override val label get() = spec.name
    }

    data class Shortcut(
        val shortcut: AndroidShortcut,
    ) : AppHit {
        override val key get() = "s:" + shortcut.key
        override val label get() = shortcut.label
        override val spoken get() = shortcut.spoken
        override val alias get() = if (shortcut.profile != null) "${shortcut.label} ${if (shortcut.clone) "clone" else "work"}" else null

        override val hasDot get() = NotificationDots.has(shortcut.ref.packageName, shortcut.profile, shortcut.ref.id)

        override fun paused(runtime: Runtime) = runtime.androidApps.paused(shortcut.profile)
    }

    data class Store(
        override val label: String,
    ) : AppHit {
        override val key get() = STORE_APP
    }
}

internal fun linuxHits(runtime: Runtime): List<AppHit.Linux> = runtime.linuxApps.let { linux -> linux.apps.map { AppHit.Linux(it, linux.removals[it.id]) } }

internal fun allApps(runtime: Runtime): List<AppHit> =
    runtime.widgets.apps().map { AppHit.Owl(it) } + linuxHits(runtime) + runtime.androidApps.apps.map { AppHit.Android(it) } +
        runtime.androidApps.shortcuts.map { AppHit.Shortcut(it) }

internal class AppHandlers(
    val launch: (AppHit) -> Unit,
    val pin: (AppHit) -> Unit,
    val info: (AndroidApp) -> Unit,
    val uninstall: (AndroidApp) -> Unit,
    val uninstallLinux: (LinuxApp, AppRemoval) -> Unit,
    val remove: (AndroidShortcut) -> Unit,
    val shortcuts: (AndroidApp) -> ShortcutMenu,
    val edit: (WidgetSpec) -> Unit,
    val voice: (WidgetSpec) -> Unit,
    val share: (WidgetSpec) -> Unit,
    val removeOwl: (WidgetSpec) -> Unit,
    val widgets: (String, Long?) -> Unit,
    val hasWidgets: (String, Long?) -> Boolean,
)

/** What `android.drawer` and `android.recent` call its kind. */
internal val AppHit.kind: String
    get() =
        when (this) {
            is AppHit.Android -> "android"
            is AppHit.Linux -> "linux"
            is AppHit.Owl -> "owl"
            is AppHit.Shortcut -> "shortcut"
            is AppHit.Store -> "store"
        }

internal val AppHit.profileKind: String?
    get() =
        when (this) {
            is AppHit.Android -> app.profile?.let { if (app.clone) "clone" else "work" }
            is AppHit.Shortcut -> shortcut.profile?.let { if (shortcut.clone) "clone" else "work" }
            else -> null
        }

internal fun AppHit.hasWidgets(available: (String, Long?) -> Boolean): Boolean = when (this) {
    is AppHit.Android -> available(app.component.packageName, app.profile)
    is AppHit.Shortcut -> available(shortcut.ref.packageName, shortcut.profile)
    else -> false
}

internal fun androidAppActionWords(system: Boolean, widgets: Boolean): List<String> =
    listOfNotNull("pin", if (widgets) "widgets" else null, "info", if (system) null else "uninstall")

internal fun AppHit.actionWords(voice: Boolean = true, widgets: Boolean = false): List<String> =
    when (this) {
        is AppHit.Linux ->
            listOfNotNull(
                "pin",
                when (removal) {
                    null -> null
                    is AppRemoval.Entry -> "remove"
                    is AppRemoval.Package, is AppRemoval.Program -> "uninstall"
                },
            )
        is AppHit.Owl -> listOfNotNull("pin", "edit", if (voice) "voice" else null, "share", "remove")
        is AppHit.Android -> androidAppActionWords(app.system, widgets)
        is AppHit.Shortcut -> listOfNotNull("pin", "remove", if (widgets) "widgets" else null)
        is AppHit.Store -> listOf("pin")
    }

/** A word the app's menu doesn't offer does nothing: widgets call this through `appAction(...)`. */
internal fun AppHit.act(
    word: String,
    handlers: AppHandlers,
) {
    if (word !in actionWords(widgets = word == "widgets" && hasWidgets(handlers.hasWidgets))) return
    when (word) {
        "pin" -> handlers.pin(this)
        "info" -> (this as? AppHit.Android)?.let { handlers.info(it.app) }
        "uninstall" ->
            when (this) {
                is AppHit.Android -> handlers.uninstall(app)
                is AppHit.Linux -> removal?.let { handlers.uninstallLinux(app, it) }
                else -> {}
            }
        "remove" ->
            when (this) {
                is AppHit.Shortcut -> handlers.remove(shortcut)
                is AppHit.Owl -> handlers.removeOwl(spec)
                is AppHit.Linux -> removal?.let { handlers.uninstallLinux(app, it) }
                else -> {}
            }
        "edit" -> (this as? AppHit.Owl)?.let { handlers.edit(it.spec) }
        "voice" -> (this as? AppHit.Owl)?.let { handlers.voice(it.spec) }
        "share" -> (this as? AppHit.Owl)?.let { handlers.share(it.spec) }
        "widgets" -> when (this) {
            is AppHit.Android -> requestWidgetPicker(app.component.packageName, app.profile, handlers.widgets)
            is AppHit.Shortcut -> requestWidgetPicker(shortcut.ref.packageName, shortcut.profile, handlers.widgets)
            else -> {}
        }
    }
}

internal fun requestWidgetPicker(
    packageName: String,
    profile: Long?,
    handler: (String, Long?) -> Unit,
) = handler(packageName, profile)

internal fun widgetPickerPackage(packageName: String, selectedPackage: String?, launcherPackage: String): Boolean =
    packageName != launcherPackage && (selectedPackage == null || packageName == selectedPackage)

internal fun AppHit.icons(runtime: Runtime): Pair<ImageBitmap?, ImageBitmap?> =
    when (this) {
        is AppHit.Linux -> runtime.linuxApps.icon(app.id, mono = false) to runtime.linuxApps.icon(app.id, mono = true)
        is AppHit.Owl -> runtime.looks.owlIcon(spec, mono = false) to runtime.looks.owlIcon(spec, mono = true)
        is AppHit.Android -> runtime.androidApps.icons[app.key] to runtime.androidApps.masks[app.key]
        is AppHit.Shortcut -> runtime.androidApps.icons[shortcut.key] to runtime.androidApps.masks[shortcut.key]
        is AppHit.Store -> runtime.looks.storeIcon(mono = false) to runtime.looks.storeIcon(mono = true)
    }

internal val AppHit.opensAnimated: Boolean
    get() = LauncherStyle.appAnimation && (this is AppHit.Android || this is AppHit.Shortcut)

internal fun AppHit.open(runtime: Runtime) {
    if (this !is AppHit.Store) runtime.usage.record(key)
    when (this) {
        is AppHit.Linux -> runtime.launch(app)
        is AppHit.Android -> runtime.androidApps.open(app)
        is AppHit.Shortcut -> runtime.androidApps.open(shortcut)
        is AppHit.Owl -> runtime.openOwlApp(spec.file.name)
        is AppHit.Store -> runtime.openAppStore()
    }
}

internal fun appIconOf(
    runtime: Runtime,
    key: String,
    mono: Boolean,
): ImageBitmap? {
    val id = key.substringAfter(':')
    return when (key.substringBefore(':')) {
        "a", "s" -> (if (mono) runtime.androidApps.masks else runtime.androidApps.icons)[id]
        "l" -> runtime.linuxApps.icon(id, mono)
        "o" -> runtime.widgets.apps().firstOrNull { it.file.name == id }?.let { runtime.looks.owlIcon(it, mono) }
        else -> null
    }
}

internal fun familiarApps(
    runtime: Runtime,
    limit: Int,
): List<AppHit> = (recentApps(runtime, limit) + allApps(runtime)).distinctBy { it.key }.take(limit)

internal fun recentApps(
    runtime: Runtime,
    limit: Int,
): List<AppHit> {
    val owl by lazy { runtime.widgets.apps() }
    return runtime.usage.recent
        .asSequence()
        .mapNotNull { key -> appOf(runtime, key) { owl } }
        .take(limit)
        .toList()
}

internal fun appOf(
    runtime: Runtime,
    key: String,
    owl: () -> List<WidgetSpec> = runtime.widgets::apps,
): AppHit? {
    val id = key.substringAfter(':')
    return when (key.substringBefore(':', "")) {
        "a" -> runtime.androidApps.byKey[id]?.let(AppHit::Android)
        "s" -> runtime.androidApps.shortcuts.lastOrNull { it.key == id }?.let(AppHit::Shortcut)
        "l" -> runtime.linuxApps.apps.lastOrNull { it.id == id }?.let { AppHit.Linux(it, runtime.linuxApps.removals[id]) }
        "o" -> owl().lastOrNull { it.file.name == id }?.let(AppHit::Owl)
        else -> null
    }
}

internal class ShortcutMenu(
    /** Blocks; called off the main thread. */
    val load: () -> List<OfferedShortcut>,
    val open: (OfferedShortcut) -> Unit,
    val pin: (OfferedShortcut) -> Unit,
)

internal fun shortcutMenu(
    runtime: Runtime,
    app: AndroidApp,
    page: () -> Int,
    onOpen: () -> Unit = {},
    onPinned: () -> Unit = {},
) = ShortcutMenu(
    load = { runtime.androidApps.offered(app) },
    open = {
        onOpen()
        runtime.androidApps.open(it)
    },
    pin = { offered ->
        runtime.androidApps.pin(offered) {
            runtime.widgets.shortcuts.addAndroidShortcut(it, page())
            onPinned()
        }
    },
)

private val NON_ALNUM = Regex("[^A-Za-z0-9]+")

internal fun initials(name: String): String {
    val words = name.split(NON_ALNUM).filter { it.isNotEmpty() }
    return when {
        words.size >= 2 -> "${words[0][0]}${words[1][0]}".uppercase()
        words.isNotEmpty() -> words[0].take(2).replaceFirstChar(Char::uppercase)
        else -> "?"
    }
}
