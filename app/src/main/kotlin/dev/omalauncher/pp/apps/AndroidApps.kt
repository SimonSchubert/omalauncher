package dev.omalauncher.pp.apps

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.LauncherUserInfo
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import dev.omalauncher.pp.graphics.IconLook
import dev.omalauncher.pp.graphics.IconPackStore
import dev.omalauncher.pp.theme.LauncherStyle
import dev.omalauncher.pp.graphics.finishIcon
import dev.omalauncher.pp.graphics.iconMask
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.omalauncher.pp.system.registerNotExported

data class AndroidApp(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    /** Android never reuses a profile's serial number, unlike its id. */
    val profile: Long? = null,
    /** Android can't uninstall a preinstalled app that wasn't updated in place, only disable it. */
    val system: Boolean = false,
    val clone: Boolean = false,
    /** [user] is the private space: listed only while it's unlocked, on the drawer's private tab, and never on home or in usage. */
    val privateSpace: Boolean = false,
) {
    /** Stable across restarts and unique across profiles; icons, usage and pinned apps go by it. */
    val key get() = androidAppKey(component, profile)

    val spoken get() = spokenLabel(label, profile, clone, privateSpace)

    val work get() = profile != null && !clone && !privateSpace
}

/** Worded as Android's own badged labels. */
fun spokenLabel(
    label: String,
    profile: Long?,
    clone: Boolean = false,
    privateSpace: Boolean = false,
) = when {
    profile == null -> label
    clone -> "Clone $label"
    privateSpace -> "Private $label"
    else -> "Work $label"
}

/** The activity alone in the launcher's own profile, as keys were before other profiles were listed; `@serial` in any other. */
fun androidAppKey(
    component: ComponentName,
    profile: Long?,
) = component.flattenToShortString() + (profile?.let { "@$it" } ?: "")

data class ShortcutRef(
    val packageName: String,
    val id: String,
)

/** A shortcut an app put on the home screen once the user agreed (ShortcutManager.requestPinShortcut). */
data class AndroidShortcut(
    val label: String,
    val ref: ShortcutRef,
    val user: UserHandle,
    val profile: Long? = null,
    val clone: Boolean = false,
    /** As in [AndroidApp.privateSpace]. */
    val privateSpace: Boolean = false,
) {
    val key get() = androidShortcutKey(ref, profile)

    val spoken get() = spokenLabel(label, profile, clone, privateSpace)

    val work get() = profile != null && !clone && !privateSpace
}

/**
 * The package first, as in an app's key, so an update of the app reloads these icons along with its own. The profile
 * comes before the id, which may hold any character, so no two shortcuts share a key.
 */
fun androidShortcutKey(
    ref: ShortcutRef,
    profile: Long?,
) = "${ref.packageName}/#${profile ?: ""}#${ref.id}"

/** Looking up a label is a binder call. */
class AppLabels(
    private val context: Context,
) {
    private val labels = HashMap<String, String>()

    operator fun get(pkg: String): String =
        labels.getOrPut(pkg) {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
}

fun shortcutLabel(info: ShortcutInfo) = (info.shortLabel ?: info.longLabel)?.toString()?.takeIf { it.isNotBlank() } ?: info.id

class OfferedShortcut(
    val label: String,
    val ref: ShortcutRef,
    val user: UserHandle,
    val icon: ImageBitmap?,
    val mask: ImageBitmap?,
)

/**
 * As Launcher3 picks them: those from an app's manifest before those it adds as it runs (recent chats), each by the
 * rank the app gave it.
 */
fun <T> offeredOrder(
    shortcuts: List<T>,
    dynamic: (T) -> Boolean,
    rank: (T) -> Int,
): List<T> = shortcuts.sortedWith(compareBy(dynamic, rank)).take(MAX_OFFERED)

/** As stock launchers show. */
const val MAX_OFFERED = 4

/** Android sets an app's pinned shortcuts all at once, and drops any left out. */
fun pinnedIds(
    pinned: List<String>,
    id: String,
) = (pinned + id).distinct()

/**
 * The private space (Android 15 on), a profile Android shows only to the default home app holding
 * ACCESS_HIDDEN_PROFILES. [locked] while Android keeps it shut: then none of its apps are listed, so nothing finds
 * them, search included, as Android asks of launchers. [hidden] while the user chose to hide it as it locks, here
 * (Android 15) or in Android's private space settings (16 on): the drawer then shows no tab for it, and only typing
 * "private" offers to unlock it.
 */
data class PrivateSpace(
    /** As in [AndroidApp.profile]. */
    val profile: Long,
    val locked: Boolean,
    val hidden: Boolean,
)

/** Android lets a launcher read its own setting for this only from 16 on. */
fun hidesWhileLocked(
    sdk: Int,
    own: Boolean,
    android: Boolean?,
) = if (sdk >= 36) android == true else own

/**
 * The phone's launchable apps, loaded once per process and kept current through
 * LauncherApps callbacks, so the drawer never waits on PackageManager.
 * Labels arrive first; icons fill in behind them. Apps in a work profile are listed beside the
 * owner's with a briefcase on their icons, apps in a clone profile with the clone mark stock
 * launchers use, and apps in the private space with a lock, only while it's unlocked.
 */
class AndroidAppCatalog(
    private val context: Context,
    /** The icons an icon pack draws in place of the apps' own; see [IconPackStore]. */
    private val iconPacks: IconPackStore,
) {
    val apps = mutableStateListOf<AndroidApp>()

    /** Android shows pinned shortcuts only to the default home app. */
    val shortcuts = mutableStateListOf<AndroidShortcut>()

    val icons = mutableStateMapOf<String, ImageBitmap>()

    val masks = mutableStateMapOf<String, ImageBitmap>()

    val openAnimation = AppOpenAnimation()

    val labels by derivedStateOf { apps.associate { it.key to it.label } + shortcuts.associate { it.key to it.label } }

    internal val byKey by derivedStateOf { apps.associateBy { it.key } }

    /**
     * Asked before an app or shortcut opens, with its package and what opens it: true when it handled the launch
     * itself, as focus mode and app timers do with their time's-up screen ([dev.omalauncher.pp.focus.Focus]).
     */
    var gate: ((pkg: String, open: () -> Unit) -> Boolean)? = null

    /**
     * Apps that let you pick another icon (Duolingo, X) do it by switching to another launcher activity, and an update
     * may rename theirs.
     */
    fun pinned(
        component: ComponentName,
        profile: Long?,
    ): AndroidApp? =
        byKey[androidAppKey(component, profile)]
            ?: apps.firstOrNull { it.component.packageName == component.packageName && it.profile == profile }

    var pausedProfiles by mutableStateOf(emptySet<Long>())
        private set

    fun paused(profile: Long?) = profile != null && profile in pausedProfiles

    var cloneProfiles by mutableStateOf(emptySet<Long>())
        private set

    fun cloned(profile: Long?) = profile != null && profile in cloneProfiles

    /** Android allows one work profile. */
    var workProfiles by mutableStateOf(emptySet<Long>())
        private set

    /** The private space, while there's one and Android lets this launcher see it (the default home app, Android 15 on); else null. */
    var privateSpace by mutableStateOf<PrivateSpace?>(null)
        private set

    /** Whether [profile] (as in [AndroidApp.profile]) is the private space's, locked or not. */
    fun isPrivate(profile: Long?) = profile != null && profile == privateSpace?.profile

    /** Whether [user] is the private space. */
    fun isPrivate(user: UserHandle) = user != Process.myUserHandle() && isPrivate(userManager.getSerialNumberForUser(user))

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)

    /** The launcher's own choice to hide the private space while it's locked, for Android 15, where it can't read Android's. */
    private val privatePrefs = context.getSharedPreferences("private_space", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val iconDispatcher = Dispatchers.IO.limitedParallelism(4)
    private var loading: Job? = null

    var listsShortcuts by mutableStateOf(false)
        private set

    var iconsFirst: () -> Set<String> = { emptySet() }

    var listed by mutableStateOf(false)
        private set

    /** How icons are drawn (style.toml's [icons]): set before [start], and through [restyle] after. */
    @Volatile
    var look = IconLook(px = (52 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48))

    /** Icons drawn in an earlier [look], drawn again by the next [reload] and kept on show until then. */
    private val stale = HashSet<String>()

    /** Draws every icon again in [look], an icon pack or tint picked in style.toml among them. */
    fun restyle(look: IconLook) {
        if (look == this.look) return
        this.look = look
        stale += icons.keys
        reload()
    }

    private class Landed(
        val icon: ImageBitmap,
        val mask: ImageBitmap,
    )

    private val landing =
        Batched<String, Landed>(scope, ICONS_EVERY_MS) { batch ->
            Snapshot.withMutableSnapshot {
                for ((key, l) in batch) {
                    icons[key] = l.icon
                    masks[key] = l.mask
                }
            }
        }

    fun start() {
        launcherApps.registerCallback(
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) = reload()

                override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()

                override fun onPackageChanged(packageName: String, user: UserHandle) = reload(evict = packageName)

                override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()

                override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()

                // Apps change their other shortcuts (a chat app's recent chats) often.
                override fun onShortcutsChanged(
                    packageName: String,
                    shortcuts: List<ShortcutInfo>,
                    user: UserHandle,
                ) {
                    if (shortcuts.any { it.isPinned } || this@AndroidAppCatalog.shortcuts.any { it.ref.packageName == packageName && it.user == user }) reloadShortcuts(packageName, user)
                }

                // Android 16 on: hiding the private space while it's locked was turned on or off in its settings.
                override fun onUserConfigChanged(info: LauncherUserInfo) = reload()
            },
        )
        // The package callback doesn't tell of a work profile or the private space added, removed, paused or locked,
        // resumed or unlocked, or the phone's language changing.
        val changed =
            IntentFilter().apply {
                addAction(Intent.ACTION_LOCALE_CHANGED)
                addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
                addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
                addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
                addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
                if (Build.VERSION.SDK_INT >= 35) {
                    addAction(Intent.ACTION_PROFILE_ADDED)
                    addAction(Intent.ACTION_PROFILE_REMOVED)
                    addAction(Intent.ACTION_PROFILE_AVAILABLE)
                    addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
                }
            }
        context.registerNotExported(changed) { reload() }
        reload()
    }

    /** The system may ask for the work PIN before it turns work apps back on. */
    fun open(app: AndroidApp) = open(app.component, app.user)

    fun open(
        component: ComponentName,
        profile: Long?,
    ) {
        val user = userOf(profile)
        if (user == null) {
            Log.w(TAG, "cannot open $component: its profile $profile is gone")
            return
        }
        open(component, user)
    }

    private fun open(
        component: ComponentName,
        user: UserHandle,
    ) {
        if (resume(user)) return
        if (gate?.invoke(component.packageName) { start(component, user) } == true) return
        start(component, user)
    }

    private fun start(
        component: ComponentName,
        user: UserHandle,
    ) {
        val options = openAnimation.options(LauncherStyle.appAnimation)
        runCatching {
            if (user == Process.myUserHandle()) {
                // As Launcher3 does for its own profile; only an intent can ask for no open-an-app animation.
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(component)
                        .addFlags(launchFlags(LauncherStyle.appAnimation, Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)),
                    options,
                )
            } else {
                launcherApps.startMainActivity(component, user, null, options)
            }
        }.onFailure { Log.w(TAG, "cannot open $component in $user", it) }
    }

    fun open(shortcut: AndroidShortcut) = open(shortcut.ref, shortcut.user)

    fun open(
        ref: ShortcutRef,
        profile: Long?,
    ) {
        val user = userOf(profile)
        if (user == null) {
            Log.w(TAG, "cannot open shortcut $ref: its profile $profile is gone")
            return
        }
        open(ref, user)
    }

    private fun open(
        ref: ShortcutRef,
        user: UserHandle,
    ) {
        if (resume(user)) return
        if (gate?.invoke(ref.packageName) { start(ref, user) } == true) return
        start(ref, user)
    }

    private fun start(
        ref: ShortcutRef,
        user: UserHandle,
    ) {
        val options = openAnimation.options(LauncherStyle.appAnimation)
        runCatching { launcherApps.startShortcut(ref.packageName, ref.id, null, options, user) }
            .onFailure { Log.w(TAG, "cannot open shortcut $ref in $user", it) }
    }

    private fun userOf(profile: Long?): UserHandle? = if (profile == null) Process.myUserHandle() else userManager.getUserForSerialNumber(profile)

    private fun resume(user: UserHandle): Boolean {
        if (!userManager.isQuietModeEnabled(user)) return false
        runCatching { userManager.requestQuietModeEnabled(false, user) }.onFailure { Log.w(TAG, "cannot resume profile $user", it) }
        return true
    }

    fun accept(request: LauncherApps.PinItemRequest): AndroidShortcut? {
        val info = request.shortcutInfo ?: return null
        // Home shows whatever's on it while the private space is locked: its apps' shortcuts stay off it.
        if (isPrivate(info.userHandle)) return null
        // Throws if it was accepted already.
        val pinned = runCatching { request.isValid && request.accept() }.onFailure { Log.w(TAG, "cannot pin ${info.id} of ${info.`package`}", it) }.getOrDefault(false)
        if (!pinned) return null
        reload()
        val user = info.userHandle
        val profile = serialOf(user)
        return AndroidShortcut(shortcutLabel(info), ShortcutRef(info.`package`, info.id), user, profile, cloned(profile), isPrivate(profile))
    }

    @WorkerThread
    fun offered(app: AndroidApp): List<OfferedShortcut> {
        if (!listsShortcuts || paused(app.profile)) return emptyList()
        val query =
            ShortcutQuery()
                .setPackage(app.component.packageName)
                .setActivity(app.component)
                .setQueryFlags(ShortcutQuery.FLAG_MATCH_MANIFEST or ShortcutQuery.FLAG_MATCH_DYNAMIC)
        val infos =
            runCatching { launcherApps.getShortcuts(query, app.user) }
                .onFailure { Log.w(TAG, "cannot list the shortcuts of ${app.component}", it) }
                .getOrNull()
                .orEmpty()
                .filter { it.isEnabled }
        val density = context.resources.displayMetrics.densityDpi
        return offeredOrder(infos, { it.isDynamic }, { it.rank }).map { info ->
            val icon =
                runCatching { launcherApps.getShortcutIconDrawable(info, density)?.let { render(it, markOf(app.profile)) } }
                    .onFailure { Log.w(TAG, "cannot load the icon of ${info.id}", it) }
                    .getOrNull()
            OfferedShortcut(shortcutLabel(info), ShortcutRef(info.`package`, info.id), app.user, icon?.first, icon?.second)
        }
    }

    fun open(shortcut: OfferedShortcut) = open(shortcut.ref, shortcut.user)

    fun pin(
        shortcut: OfferedShortcut,
        onPinned: (AndroidShortcut) -> Unit,
    ) {
        if (isPrivate(shortcut.user)) return
        scope.launch {
            val pinned =
                withContext(Dispatchers.IO) {
                    runCatching {
                        // Android sets an app's pinned shortcuts all at once.
                        val query = ShortcutQuery().setPackage(shortcut.ref.packageName).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED)
                        val ids = launcherApps.getShortcuts(query, shortcut.user).orEmpty().map { it.id }
                        launcherApps.pinShortcuts(shortcut.ref.packageName, pinnedIds(ids, shortcut.ref.id), shortcut.user)
                    }.onFailure { Log.w(TAG, "cannot pin shortcut ${shortcut.ref}", it) }
                }
            if (pinned.isFailure) return@launch
            val profile = serialOf(shortcut.user)
            onPinned(AndroidShortcut(shortcut.label, shortcut.ref, shortcut.user, profile, cloned(profile), isPrivate(profile)))
        }
    }

    fun remove(shortcut: AndroidShortcut) {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    // Android sets an app's pinned shortcuts all at once, turned-off ones too.
                    val query = ShortcutQuery().setPackage(shortcut.ref.packageName).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED)
                    val others = launcherApps.getShortcuts(query, shortcut.user).orEmpty().map { it.id }.filter { it != shortcut.ref.id }
                    launcherApps.pinShortcuts(shortcut.ref.packageName, others, shortcut.user)
                }.onFailure { Log.w(TAG, "cannot remove shortcut ${shortcut.ref}", it) }
            }
            reload()
        }
    }

    @WorkerThread
    fun iconOf(info: ShortcutInfo): ImageBitmap? =
        runCatching {
            val profile = serialOf(info.userHandle)
            launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)?.let { render(it, markOf(profile)).first }
        }.onFailure { Log.w(TAG, "cannot load the icon of ${info.id}", it) }
            .getOrNull()

    fun checkShortcutAccess() {
        scope.launch {
            val access = withContext(Dispatchers.IO) { canListShortcuts() }
            if (access != listsShortcuts || (!listed && loading?.isActive != true)) reload()
        }
    }

    private fun canListShortcuts() = runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)

    private fun serialOf(user: UserHandle): Long? = if (user == Process.myUserHandle()) null else userManager.getSerialNumberForUser(user)

    /** Android lets only the default launcher do this, while it's in front; turning them on may ask for the work PIN. */
    fun pauseWork(pause: Boolean) {
        for (profile in workProfiles) {
            val user = userManager.getUserForSerialNumber(profile) ?: continue
            runCatching { userManager.requestQuietModeEnabled(pause, user) }
                .onFailure { Log.w(TAG, "cannot ${if (pause) "pause" else "resume"} profile $profile", it) }
        }
    }

    /**
     * Locks the private space or unlocks it, as stock launchers' lock button does; unlocking asks for its PIN or
     * fingerprint. The system only lets the default launcher. Locking stops its apps, and they leave the list.
     */
    fun lockPrivate(lock: Boolean) {
        val user = privateSpace?.let { userManager.getUserForSerialNumber(it.profile) } ?: return
        runCatching { userManager.requestQuietModeEnabled(lock, user) }
            .onFailure { Log.w(TAG, "cannot ${if (lock) "lock" else "unlock"} the private space", it) }
    }

    /** Hides the private space while it's locked, or shows it then too; from Android 16 on its own setting decides instead. */
    fun hidePrivate(hide: Boolean) {
        privatePrefs.edit().putBoolean(HIDE_PRIVATE, hide).apply()
        reload()
    }

    /** Whether Android's private space settings can be opened from here: from Android 16 on. */
    val privateSettings get() = Build.VERSION.SDK_INT >= 36

    /** Android's private space settings: its lock, hiding it while locked, deleting it. */
    fun openPrivateSettings() {
        if (Build.VERSION.SDK_INT < 36 || privateSpace == null) return
        runCatching { launcherApps.privateSpaceSettingsIntent?.let(::start) }
            .onFailure { Log.w(TAG, "cannot open the private space settings", it) }
    }

    /** The phone's app store, installing into the private space, as its install button on stock launchers does; while it's unlocked. */
    fun installPrivate() {
        val space = privateSpace?.takeIf { !it.locked } ?: return
        if (Build.VERSION.SDK_INT < 35) return
        val user = userManager.getUserForSerialNumber(space.profile) ?: return
        runCatching { launcherApps.getAppMarketActivityIntent(null, user)?.let(::start) }
            .onFailure { Log.w(TAG, "cannot open the app store in the private space", it) }
    }

    /** Starts what the system handed over to open, from home in front, as Launcher3 does. */
    private fun start(sender: IntentSender) {
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle() else null
        context.startIntentSender(sender, null, Intent.FLAG_ACTIVITY_NEW_TASK, Intent.FLAG_ACTIVITY_NEW_TASK, 0, options)
    }
    fun openInfo(app: AndroidApp) {
        runCatching { launcherApps.startAppDetailsActivity(app.component, app.user, null, null) }
            .onFailure { Log.w(TAG, "cannot open info for ${app.component}", it) }
    }

    fun uninstall(app: AndroidApp) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, ("package:" + app.component.packageName).toUri())
                    .putExtra(Intent.EXTRA_USER, app.user)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { Log.w(TAG, "cannot uninstall ${app.component}", it) }
    }

    private fun reload(evict: String? = null) {
        loading?.cancel()
        loading =
            scope.launch {
                landing.flush()
                if (evict != null) {
                    icons.keys.removeAll { it.startsWith("$evict/") }
                    masks.keys.removeAll { it.startsWith("$evict/") }
                }
                var paused = emptySet<Long>()
                var clones = emptySet<Long>()
                var works = emptySet<Long>()
                var space: PrivateSpace? = null
                var canList = false
                var made = emptyList<Pair<ShortcutInfo?, AndroidShortcut>>()
                val listed = shortcuts.toList()
                // The system can fail a call partway: a label's lookup threw BadParcelableException on a Galaxy A15
                // when its process died or binder ran out of buffer.
                val infos =
                    retrying(LIST_AGAIN_MS, failed = { Log.w(TAG, "cannot list apps", it) }) {
                        paused = emptySet()
                        clones = emptySet()
                        works = emptySet()
                        made = emptyList()
                        withContext(Dispatchers.IO) {
                            val me = Process.myUserHandle()
                            // The system lists the profiles it lets a launcher see, ours included.
                            val profiles = listOf(me) + runCatching { launcherApps.profiles }.getOrDefault(emptyList()).filter { it != me }
                            canList = canListShortcuts()
                            profiles
                                .flatMap { user ->
                                    val profile = if (user == me) null else userManager.getSerialNumberForUser(user)
                                    val type = if (profile == null) null else userType(user)
                                    val clone = type == UserManager.USER_TYPE_PROFILE_CLONE
                                    val secret = type == UserManager.USER_TYPE_PROFILE_PRIVATE
                                    val quiet = profile != null && userManager.isQuietModeEnabled(user)
                                    if (profile != null && secret) {
                                        space = PrivateSpace(profile, quiet, hiddenWhileLocked(user))
                                        // Locked: none of its apps or shortcuts are listed, so neither the drawer nor search nor widgets find them.
                                        if (quiet) return@flatMap emptyList()
                                    }
                                    if (profile != null && quiet) paused += profile
                                    if (profile != null && clone) clones += profile
                                    if (profile != null && !clone && !secret) works += profile
                                    // Android can't list a paused profile's shortcuts.
                                    if (canList) made += if (profile != null && profile in paused) listed.filter { it.profile == profile }.map { null to it } else pinnedShortcuts(user, profile, clone, secret)
                                    runCatching { launcherApps.getActivityList(null, user) }
                                        .onFailure { Log.w(TAG, "cannot list apps in $user", it) }
                                        .getOrDefault(emptyList())
                                        .filter { it.componentName.packageName != context.packageName }
                                        .also { if (user == me) check(it.isNotEmpty()) { "Android listed no apps" } }
                                        .map { it to AndroidApp(it.label.toString(), it.componentName, user, profile, it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0, clone = clone, privateSpace = secret) }
                                }
                                .sortedWith(compareBy({ it.second.label.lowercase() }, { it.second.profile != null }))
                        }
                    } ?: return@launch
                listsShortcuts = canList
                pausedProfiles = paused
                cloneProfiles = clones
                workProfiles = works
                privateSpace = space
                val list = infos.map { it.second }
                if (list != apps.toList()) {
                    apps.clear()
                    apps += list
                }
                made = made.sortedWith(compareBy(shortcutOrder) { it.second })
                val pinned = made.map { it.second }
                if (pinned != shortcuts.toList()) {
                    shortcuts.clear()
                    shortcuts += pinned
                }
                this@AndroidAppCatalog.listed = true
                val present = (list.map { it.key } + pinned.map { it.key }).toHashSet()
                icons.keys.retainAll(present)
                masks.keys.retainAll(present)
                val first = iconsFirst()
                for ((info, app) in infos.sortedBy { it.second.key !in first }) {
                    if (app.key !in icons || app.key in stale) loadIcon(app.key, markOf(app.profile), now = app.key in first) { iconPacks.iconFor(look, app.component) ?: info.getIcon(0) }
                }
                // Apps change a shortcut's icon without an update.
                for ((info, shortcut) in made) {
                    if (info != null) loadIcon(shortcut.key, markOf(shortcut.profile)) { launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi) }
                }
            }
    }

    private fun reloadShortcuts(
        packageName: String,
        user: UserHandle,
    ) {
        if (loading?.isActive == true || !listsShortcuts) return reload()
        scope.launch {
            val profile = serialOf(user)
            // The private space's shortcuts aren't listed while it's locked; one it changes then waits for it to unlock.
            if (privateSpace?.let { it.profile == profile && it.locked } == true) return@launch
            val made = withContext(Dispatchers.IO) { pinnedShortcuts(user, profile, cloned(profile), isPrivate(profile), packageName) }
            if (loading?.isActive == true) return@launch
            val others = shortcuts.filterNot { it.ref.packageName == packageName && it.user == user }
            val pinned = (others + made.map { it.second }).sortedWith(shortcutOrder)
            if (pinned != shortcuts.toList()) {
                shortcuts.clear()
                shortcuts += pinned
            }
            val present = pinned.mapTo(HashSet()) { it.key }
            landing.flush()
            val gone = icons.keys.filterTo(HashSet()) { it.startsWith("$packageName/#") && it !in present }
            icons.keys.removeAll(gone)
            masks.keys.removeAll(gone)
            for ((info, shortcut) in made) loadIcon(shortcut.key, markOf(shortcut.profile)) { launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi) }
        }
    }

    /** Android can't open the shortcuts their app turned off (a chat that's gone). */
    private fun pinnedShortcuts(
        user: UserHandle,
        profile: Long?,
        clone: Boolean,
        secret: Boolean,
        packageName: String? = null,
    ): List<Pair<ShortcutInfo, AndroidShortcut>> =
        runCatching { launcherApps.getShortcuts(ShortcutQuery().setPackage(packageName).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED), user) }
            .onFailure { Log.w(TAG, "cannot list shortcuts in $user", it) }
            .getOrNull()
            .orEmpty()
            .filter { it.isEnabled }
            .map { it to AndroidShortcut(shortcutLabel(it), ShortcutRef(it.`package`, it.id), user, profile, clone, secret) }

    private fun CoroutineScope.loadIcon(
        key: String,
        mark: Path?,
        now: Boolean = false,
        drawable: () -> Drawable?,
    ) = launch {
        val drawn = look
        val rendered = withContext(iconDispatcher) { runCatching { drawable()?.let { render(it, mark, drawn) } }.getOrNull() }
        // One drawn in a look that changed meanwhile waits for the next reload, which draws it in the new one.
        if (drawn != look) return@launch
        stale -= key
        if (rendered != null) landing.put(key, Landed(rendered.first, rendered.second), now)
    }

    private fun render(
        d: Drawable,
        mark: Path?,
        look: IconLook = this.look,
    ): Pair<ImageBitmap, ImageBitmap> {
        val px = look.px
        // Without its backdrop, an adaptive icon's logo, scaled as iconMask scales it so its safe zone fills the icon.
        val drawn = if (!look.backdrop) (d as? AdaptiveIconDrawable)?.foreground ?: d else d
        val inset = if (drawn !== d) px / 4 else 0
        var bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        drawn.setBounds(-inset, -inset, px + inset, px + inset)
        drawn.draw(Canvas(bmp))
        var mask = iconMask(d, px)
        // Shaped, drained and tinted before the badge, which keeps its own colors and isn't cut off by a circle.
        bmp = finishIcon(bmp, look)
        if (mark != null) mask = addBadge(bmp, mask, mark)
        return bmp.asImageBitmap() to mask.asImageBitmap()
    }

    /** What marks an icon from [profile] (as in [AndroidApp.profile]): a lock in the private space, the clone mark in a clone, else a briefcase; nothing in ours. */
    private fun markOf(profile: Long?): Path? =
        when {
            profile == null -> null
            isPrivate(profile) -> lock
            cloned(profile) -> cloneMark
            else -> briefcase
        }

    /**
     * [user]'s kind, as UserManager.USER_TYPE_PROFILE_CLONE or USER_TYPE_PROFILE_PRIVATE. Only Android 15 on tells a
     * launcher; before, every profile beside ours counts as work (and the private space doesn't exist).
     */
    private fun userType(user: UserHandle): String? =
        if (Build.VERSION.SDK_INT >= 35) runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull() else null

    private fun hiddenWhileLocked(user: UserHandle): Boolean {
        val android =
            if (Build.VERSION.SDK_INT >= 36) {
                runCatching { launcherApps.getLauncherUserInfo(user)?.userConfig?.getBoolean(LauncherUserInfo.PRIVATE_SPACE_ENTRYPOINT_HIDDEN) }.getOrNull()
            } else {
                null
            }
        return hidesWhileLocked(Build.VERSION.SDK_INT, privatePrefs.getBoolean(HIDE_PRIVATE, false), android)
    }

    /** PackageManager.getUserBadgedIcon leaves some work profiles unbadged. */
    private fun addBadge(
        icon: Bitmap,
        silhouette: Bitmap,
        mark: Path,
    ): Bitmap {
        val mask = if (silhouette.isMutable) silhouette else silhouette.copy(Bitmap.Config.ALPHA_8, true)
        val r = icon.width * 0.2f
        val cx = icon.width - r
        val cy = icon.width - r
        val glyph = Path(mark)
        val scale = r * 1.2f / 24f
        glyph.transform(Matrix().apply { setScale(scale, scale); postTranslate(cx - 12 * scale, cy - 12 * scale) })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(icon).run {
            drawCircle(cx, cy, r, paint.apply { color = BADGE_BACKGROUND })
            drawPath(glyph, paint.apply { color = Color.WHITE })
        }
        Canvas(mask).run {
            drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
            drawPath(glyph, paint)
        }
        return mask
    }

    companion object {
        private const val TAG = "apps"
        private const val ICONS_EVERY_MS = 16L
        private val LIST_AGAIN_MS = listOf(1_000L, 2_000L, 5_000L, 15_000L, 60_000L)

        private const val HIDE_PRIVATE = "hide_while_locked"
        private val shortcutOrder = compareBy<AndroidShortcut>({ it.label.lowercase() }, { it.profile != null })

        /** Material's "work" glyph, 24 units square. */
        private val briefcase by lazy {
            PathParser()
                .parsePathString(
                    "M20,6h-4V4c0,-1.11 -0.89,-2 -2,-2h-4c-1.11,0 -2,0.89 -2,2v2H4c-1.11,0 -1.99,0.89 -1.99,2L2,19c0,1.11 0.89,2 2,2h16" +
                        "c1.11,0 2,-0.89 2,-2V8c0,-1.11 -0.89,-2 -2,-2zM14,6h-4V4h4v2z",
                ).toPath()
                .asAndroidPath()
        }

        /** Launcher3's clone mark (ic_clone_app_badge), 24 units square: a disc, and a ring overlapping it. */
        private val cloneMark by lazy {
            val disc =
                PathParser()
                    .parsePathString("M22,9.5C22,13.642 18.642,17 14.5,17C10.358,17 7,13.642 7,9.5C7,5.358 10.358,2 14.5,2C18.642,2 22,5.358 22,9.5Z")
                    .toPath()
                    .asAndroidPath()
            val ring =
                PathParser()
                    .parsePathString(
                        "M9.5,20.333C12.722,20.333 15.333,17.722 15.333,14.5C15.333,11.278 12.722,8.667 9.5,8.667C6.278,8.667 3.667,11.278 3.667,14.5" +
                            "C3.667,17.722 6.278,20.333 9.5,20.333ZM9.5,22C13.642,22 17,18.642 17,14.5C17,10.358 13.642,7 9.5,7C5.358,7 2,10.358 2,14.5" +
                            "C2,18.642 5.358,22 9.5,22Z",
                    ).toPath()
                    .asAndroidPath()
                    .apply { fillType = Path.FillType.EVEN_ODD }
            // Two paths in Launcher3, one here: the ring's even-odd fill must not cut into the disc.
            disc.apply { op(ring, Path.Op.UNION) }
        }

        /** Material's "lock" glyph, 24 units square, for the private space as stock launchers mark it. */
        private val lock by lazy {
            PathParser()
                .parsePathString(
                    "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10" +
                        "c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6" +
                        "c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2z",
                ).toPath()
                .asAndroidPath()
        }

        private const val BADGE_BACKGROUND = 0xFF3C4043.toInt()
    }
}
