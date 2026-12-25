package dev.omalauncher.pp.apps

import androidx.compose.ui.graphics.ImageBitmap
import dev.omalauncher.pp.Runtime
import dev.omalauncher.pp.linux.AppRemoval
import dev.omalauncher.pp.linux.LinuxApp
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.widgets.WidgetSpec
import dev.omalauncher.pp.widgets.lang.STORE_APP
import dev.omalauncher.pp.widgets.runtime.NotificationDots
import dev.omalauncher.pp.AppTweakStore

internal sealed interface AppHit {
    val key: String

    /** The app's own name. */
    val own: String

    /** What it's called everywhere: the name apps.toml gives it, else [own]. The private space's apps keep theirs. */
    val label: String get() = if (privateSpace) own else AppTweakStore.current.label(key, own)

    /** Hidden in apps.toml: kept out of the drawer, the recent apps and search, but for its full name typed. Never the private space's. */
    val hidden: Boolean get() = !privateSpace && AppTweakStore.current.hidden(key)
    val spoken: String get() = label

    val alias: String? get() = own.takeIf { it != label }

    fun paused(runtime: Runtime) = false

    /** In the private space: kept off home, and opening it isn't counted, so it never shows among recent apps. */
    val privateSpace: Boolean get() = false
    val hasDot: Boolean get() = false

    data class Linux(
        val app: LinuxApp,
        val removal: AppRemoval? = null,
    ) : AppHit {
        override val key get() = "l:" + app.id
        override val own get() = app.name
    }

    data class Android(
        val app: AndroidApp,
        /** It offers widgets to put on home (only apps in the launcher's own profile): its menu says "widgets". */
        val widgets: Boolean = false,
    ) : AppHit {
        override val key get() = "a:" + app.key
        override val own get() = app.label
        override val spoken get() = spokenLabel(label, app.profile, app.clone, app.privateSpace)
        override val alias get() = profileKind?.let { "$own $it" } ?: own.takeIf { it != label }
        override val privateSpace get() = app.privateSpace

        override val hasDot get() = NotificationDots.has(app.component.packageName, app.profile)

        override fun paused(runtime: Runtime) = runtime.androidApps.paused(app.profile)
    }

    data class Owl(
        val spec: WidgetSpec,
    ) : AppHit {
        override val key get() = "o:" + spec.file.name
        override val own get() = spec.name
    }

    data class Shortcut(
        val shortcut: AndroidShortcut,
    ) : AppHit {
        override val key get() = "s:" + shortcut.key
        override val own get() = shortcut.label
        override val spoken get() = spokenLabel(label, shortcut.profile, shortcut.clone, shortcut.privateSpace)
        override val alias get() = profileKind?.let { "$own $it" } ?: own.takeIf { it != label }
        override val privateSpace get() = shortcut.privateSpace

        override val hasDot get() = NotificationDots.has(shortcut.ref.packageName, shortcut.profile, shortcut.ref.id)

        override fun paused(runtime: Runtime) = runtime.androidApps.paused(shortcut.profile)
    }

    data class Store(
        override val own: String,
    ) : AppHit {
        override val key get() = STORE_APP
    }
}

internal fun linuxHits(runtime: Runtime): List<AppHit.Linux> = runtime.linuxApps.let { linux -> linux.apps.map { AppHit.Linux(it, linux.removals[it.id]) } }

internal fun allApps(runtime: Runtime): List<AppHit> =
    runtime.widgets.apps().map { AppHit.Owl(it) } + linuxHits(runtime) + runtime.androidApps.apps.map { AppHit.Android(it, runtime.appWidgets.offers(it)) } +
        runtime.androidApps.shortcuts.map { AppHit.Shortcut(it) }

/** [allApps] but the ones hidden in apps.toml: what lists of apps show, as the drawer does. */
internal fun shownApps(runtime: Runtime): List<AppHit> = allApps(runtime).filterNot { it.hidden }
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
    /** Lists an Android app's widgets, to put one on home. */
    val widgets: (AndroidApp) -> Unit,
    /** Hides the app from the drawer, the recent apps and search (true), or shows it again. */
    val hide: (AppHit, Boolean) -> Unit = { _, _ -> },
    /** Asks for a name to call the app by. */
    val rename: (AppHit) -> Unit = {},
    /** Sets an Android app's daily limit, in settings › focus. */
    val timer: (AndroidApp) -> Unit = {},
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
            is AppHit.Android -> profileWord(app.profile, app.clone, app.privateSpace)
            is AppHit.Shortcut -> profileWord(shortcut.profile, shortcut.clone, shortcut.privateSpace)
            else -> null
        }

/** As [AppHit.profileKind] words it, for an app in [profile] (as in [AndroidApp.profile]). */
internal fun profileWord(
    profile: Long?,
    clone: Boolean,
    privateSpace: Boolean,
): String? =
    when {
        profile == null -> null
        clone -> "clone"
        privateSpace -> "private"
        else -> "work"
    }

internal fun AppHit.actionWords(voice: Boolean = true): List<String> {
    val tweaks = if (privateSpace) emptyList() else listOf("rename", if (hidden) "unhide" else "hide")
    return when (this) {
        is AppHit.Linux ->
            listOfNotNull(
                "pin",
                when (removal) {
                    null -> null
                    is AppRemoval.Entry -> "remove"
                    is AppRemoval.Package, is AppRemoval.Program -> "uninstall"
                },
            ) + tweaks
        is AppHit.Owl -> listOfNotNull("pin", "edit", if (voice) "voice" else null, "share") + tweaks + "remove"
        is AppHit.Android -> listOfNotNull(if (app.privateSpace) null else "pin", if (widgets) "widgets" else null) + tweaks + listOfNotNull("info", if (app.privateSpace) null else "timer", if (app.system) null else "uninstall")
        is AppHit.Shortcut -> listOfNotNull(if (shortcut.privateSpace) null else "pin") + tweaks + "remove"
        is AppHit.Store -> listOf("pin")
    }
}

/** A word the app's menu doesn't offer does nothing: widgets call this through `appAction(...)`. */
internal fun AppHit.act(
    word: String,
    handlers: AppHandlers,
) {
    if (word !in actionWords()) return
    when (word) {
        "pin" -> handlers.pin(this)
        "info" -> (this as? AppHit.Android)?.let { handlers.info(it.app) }
        "widgets" -> (this as? AppHit.Android)?.let { handlers.widgets(it.app) }
        "timer" -> (this as? AppHit.Android)?.let { handlers.timer(it.app) }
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
        "rename" -> handlers.rename(this)
        "hide", "unhide" -> handlers.hide(this, word == "hide")
    }
}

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
    if (!privateSpace && this !is AppHit.Store) runtime.usage.record(key)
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
): List<AppHit> = (recentApps(runtime, limit) + shownApps(runtime)).distinctBy { it.key }.take(limit)

internal fun recentApps(
    runtime: Runtime,
    limit: Int,
): List<AppHit> {
    val android = runtime.androidApps
    val owl by lazy { runtime.widgets.apps() }
    val focus = runtime.focus.active?.profile
    return runtime.usage.recent
        .asSequence()
        .mapNotNull { key ->
            val id = key.substringAfter(':')
            when (key.substringBefore(':')) {
                "a" -> android.byKey[id]?.let(AppHit::Android)
                "s" -> android.shortcuts.lastOrNull { it.key == id }?.let(AppHit::Shortcut)
                "l" -> runtime.linuxApps.apps.lastOrNull { it.id == id }?.let { AppHit.Linux(it, runtime.linuxApps.removals[id]) }
                "o" -> owl.lastOrNull { it.file.name == id }?.let(AppHit::Owl)
                else -> null
            }
        }.filter { !it.hidden && runtime.focus.allows(it, focus) }
        .take(limit)
        .toList()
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
