package dev.omalauncher.apps

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.LauncherApps.ShortcutQuery
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.graphics.iconMask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.omalauncher.system.registerNotExported
import java.time.LocalDate

data class AndroidApp(
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    /** Android never reuses a profile's serial number, unlike its id. */
    val profile: Long? = null,
    /** Android can't uninstall a preinstalled app that wasn't updated in place, only disable it. */
    val system: Boolean = false,
    val clone: Boolean = false,
    val privateSpace: Boolean = false,
) {
    /** Stable across restarts and unique across profiles; icons, usage and pinned apps go by it. */
    val key get() = androidAppKey(component, profile)

    val spoken get() = spokenLabel(label, profile, clone, privateSpace)

    val profileKind get() =
        when {
            profile == null -> null
            privateSpace -> ProfileKind.PRIVATE
            clone -> ProfileKind.CLONE
            else -> ProfileKind.WORK
        }

    val work get() = profileKind == ProfileKind.WORK
}

/** Worded as Android's own badged labels. */
fun spokenLabel(
    label: String,
    profile: Long?,
    clone: Boolean = false,
    privateSpace: Boolean = false,
) = when {
    profile == null -> label
    privateSpace -> "Private $label"
    clone -> "Clone $label"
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
    val privateSpace: Boolean = false,
) {
    val key get() = androidShortcutKey(ref, profile)

    val spoken get() = spokenLabel(label, profile, clone, privateSpace)

    val profileKind get() =
        when {
            profile == null -> null
            privateSpace -> ProfileKind.PRIVATE
            clone -> ProfileKind.CLONE
            else -> ProfileKind.WORK
        }

    val work get() = profileKind == ProfileKind.WORK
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

    fun get(
        pkg: String,
        info: ApplicationInfo?,
    ): String {
        val known = this[pkg]
        if (known != pkg || info?.packageName != pkg) return known
        return runCatching { context.packageManager.getApplicationLabel(info).toString() }.getOrDefault(pkg).also { labels[pkg] = it }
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

/** Private space stays hidden: listing it takes ACCESS_HIDDEN_PROFILES. */
class AndroidAppCatalog(
    private val context: Context,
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

    var privateProfiles by mutableStateOf(emptySet<Long>())
        private set

    fun isPrivateSpace(profile: Long?) = profile != null && profile in privateProfiles

    fun kindOf(profile: Long?): ProfileKind? =
        when {
            profile == null -> null
            profile in privateProfiles -> ProfileKind.PRIVATE
            profile in cloneProfiles -> ProfileKind.CLONE
            else -> ProfileKind.WORK
        }

    /** Android allows one work profile. */
    var workProfiles by mutableStateOf(emptySet<Long>())
        private set

    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val iconDispatcher = Dispatchers.IO.limitedParallelism(4)
    private var loading: Job? = null

    var listsShortcuts by mutableStateOf(false)
        private set

    var iconsFirst: () -> Set<String> = { emptySet() }

    var listed by mutableStateOf(false)
        private set

    var iconPack: String? = null
        set(value) {
            if (field == value) return
            field = value
            if (started) reload()
        }

    private var pack: IconPack? = null
    private var packRead: String? = null
    private var started = false

    private val drawnIcons = DrawnIcons()
    private var dayRead: LocalDate? = null

    private class Landed(
        val icon: ImageBitmap,
        val mask: ImageBitmap,
        val drawn: () -> Unit,
    )

    private val landing =
        Batched<String, Landed>(scope, ICONS_EVERY_MS) { batch ->
            Snapshot.withMutableSnapshot {
                for ((key, l) in batch) {
                    icons[key] = l.icon
                    masks[key] = l.mask
                }
            }
            batch.values.forEach { it.drawn() }
        }

    private val iconPx = (52 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)

    fun start() {
        started = true
        launcherApps.registerCallback(
            object : LauncherApps.Callback() {
                override fun onPackageAdded(packageName: String, user: UserHandle) = reload(evict = packageName)

                override fun onPackageRemoved(packageName: String, user: UserHandle) = reload(evict = packageName)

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
            },
        )
        // The package callback doesn't tell of a work profile added, removed, paused or resumed, or the phone's language changing.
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
        val clock =
            IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        context.registerNotExported(clock) { if (LocalDate.now() != dayRead) reload() }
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
        // Throws if it was accepted already.
        val pinned = runCatching { request.isValid && request.accept() }.onFailure { Log.w(TAG, "cannot pin ${info.id} of ${info.`package`}", it) }.getOrDefault(false)
        if (!pinned) return null
        reload()
        val user = info.userHandle
        val profile = serialOf(user)
        return AndroidShortcut(shortcutLabel(info), ShortcutRef(info.`package`, info.id), user, profile, cloned(profile), isPrivateSpace(profile))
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
                runCatching { launcherApps.getShortcutIconDrawable(info, density)?.let { render(it, app.profile, app.clone, app.privateSpace) } }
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
            onPinned(AndroidShortcut(shortcut.label, shortcut.ref, shortcut.user, profile, cloned(profile), isPrivateSpace(profile)))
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
            launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi)
                ?.let { render(it, profile, cloned(profile), isPrivateSpace(profile)).first }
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

    fun setPrivateLocked(locked: Boolean) {
        for (profile in privateProfiles) {
            val user = userManager.getUserForSerialNumber(profile) ?: continue
            runCatching { userManager.requestQuietModeEnabled(locked, user) }
                .onFailure { Log.w(TAG, "cannot ${if (locked) "lock" else "unlock"} private space $profile", it) }
        }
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
                if (evict != null) {
                    icons.keys.removeAll { it.startsWith("$evict/") }
                    masks.keys.removeAll { it.startsWith("$evict/") }
                }
                val wanted = iconPack
                val day = LocalDate.now()
                dayRead = day
                if (wanted != packRead || (wanted != null && evict == wanted)) {
                    pack = wanted?.let { withContext(Dispatchers.IO) { IconPack.load(context, it) } }
                    packRead = wanted
                    drawnIcons.clear()
                }
                val iconPack = pack
                val dpi = context.resources.displayMetrics.densityDpi
                var paused = emptySet<Long>()
                var clones = emptySet<Long>()
                var privateSpaces = emptySet<Long>()
                var works = emptySet<Long>()
                var canList = false
                var made = emptyList<Pair<ShortcutInfo?, AndroidShortcut>>()
                var calendars = emptySet<String>()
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
                            calendars = calendarPackages()
                            profiles
                                .flatMap { user ->
                                    val profile = if (user == me) null else userManager.getSerialNumberForUser(user)
                                    val kind = kindFor(user)
                                    val clone = kind == ProfileKind.CLONE
                                    val privateSpace = kind == ProfileKind.PRIVATE
                                    if (profile != null && userManager.isQuietModeEnabled(user)) paused += profile
                                    if (profile != null && clone) clones += profile
                                    if (profile != null && privateSpace) privateSpaces += profile
                                    if (profile != null && kind == ProfileKind.WORK) works += profile
                                    // Android can't list a paused profile's shortcuts.
                                    if (canList) made += if (profile != null && profile in paused) listed.filter { it.profile == profile }.map { null to it } else pinnedShortcuts(user, profile, clone, privateSpace)
                                    runCatching { launcherApps.getActivityList(null, user) }
                                        .onFailure { Log.w(TAG, "cannot list apps in $user", it) }
                                        .getOrDefault(emptyList())
                                        .filter { it.componentName.packageName != context.packageName }
                                        .also { if (user == me) check(it.isNotEmpty()) { "Android listed no apps" } }
                                        .map { it to AndroidApp(it.label.toString(), it.componentName, user, profile, it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0, clone = clone, privateSpace = privateSpace) }
                                }
                                .sortedWith(compareBy({ it.second.label.lowercase() }, { it.second.profile != null }))
                        }
                    } ?: return@launch
                listsShortcuts = canList
                pausedProfiles = paused
                cloneProfiles = clones
                privateProfiles = privateSpaces
                workProfiles = works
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
                drawnIcons.keepOnly(present)
                val first = iconsFirst()
                for ((info, app) in infos.sortedBy { it.second.key !in first }) {
                    val look = DrawnIcons.Look(wanted, day.takeIf { app.component.packageName in calendars })
                    if (app.key !in icons || drawnIcons.outdated(app.key, look)) {
                        loadIcon(app.key, app.profile, app.clone, now = app.key in first, drawn = { drawnIcons.drew(app.key, look) }) { iconPack?.drawable(app.component, dpi) ?: info.getIcon(0) }
                    }
                }
                // Apps change a shortcut's icon without an update.
                for ((info, shortcut) in made) {
                    if (info != null) loadIcon(shortcut.key, shortcut.profile, shortcut.clone, shortcut.privateSpace) { launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi) }
                }
            }
    }

    @WorkerThread
    private fun calendarPackages(): Set<String> =
        runCatching { context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR), 0) }
            .onFailure { Log.w(TAG, "cannot list calendar apps", it) }
            .getOrDefault(emptyList())
            .mapTo(HashSet()) { it.activityInfo.packageName }

    private fun reloadShortcuts(
        packageName: String,
        user: UserHandle,
    ) {
        if (loading?.isActive == true || !listsShortcuts) return reload()
        scope.launch {
            val profile = serialOf(user)
            val clone = cloned(profile)
            val privateSpace = isPrivateSpace(profile)
            val made = withContext(Dispatchers.IO) { pinnedShortcuts(user, profile, clone, privateSpace, packageName) }
            if (loading?.isActive == true) return@launch
            val others = shortcuts.filterNot { it.ref.packageName == packageName && it.user == user }
            val pinned = (others + made.map { it.second }).sortedWith(shortcutOrder)
            if (pinned != shortcuts.toList()) {
                shortcuts.clear()
                shortcuts += pinned
            }
            val present = pinned.mapTo(HashSet()) { it.key }
            val gone = icons.keys.filterTo(HashSet()) { it.startsWith("$packageName/#") && it !in present }
            icons.keys.removeAll(gone)
            masks.keys.removeAll(gone)
            for ((info, shortcut) in made) loadIcon(shortcut.key, shortcut.profile, shortcut.clone, shortcut.privateSpace) { launcherApps.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi) }
        }
    }

    /** Android can't open the shortcuts their app turned off (a chat that's gone). */
    private fun pinnedShortcuts(
        user: UserHandle,
        profile: Long?,
        clone: Boolean,
        privateSpace: Boolean,
        packageName: String? = null,
    ): List<Pair<ShortcutInfo, AndroidShortcut>> =
        runCatching { launcherApps.getShortcuts(ShortcutQuery().setPackage(packageName).setQueryFlags(ShortcutQuery.FLAG_MATCH_PINNED), user) }
            .onFailure { Log.w(TAG, "cannot list shortcuts in $user", it) }
            .getOrNull()
            .orEmpty()
            .filter { it.isEnabled }
            .map { it to AndroidShortcut(shortcutLabel(it), ShortcutRef(it.`package`, it.id), user, profile, clone, privateSpace) }

    private fun CoroutineScope.loadIcon(
        key: String,
        profile: Long?,
        clone: Boolean,
        privateSpace: Boolean,
        drawn: () -> Unit = {},
        drawable: () -> Drawable?,
    ) = launch {
        val rendered = withContext(iconDispatcher) { runCatching { drawable()?.let { render(it, profile, clone, privateSpace) } }.getOrNull() }
        if (rendered != null) {
            icons[key] = rendered.first
            masks[key] = rendered.second
            drawn()
        }
    }

    private fun render(
        d: Drawable,
        profile: Long?,
        clone: Boolean,
        privateSpace: Boolean,
    ): Pair<ImageBitmap, ImageBitmap> {
        val bmp = createBitmap(iconPx, iconPx)
        d.setBounds(0, 0, iconPx, iconPx)
        d.draw(Canvas(bmp))
        var mask = iconMask(d, iconPx)
        if (profile != null) mask = addBadge(bmp, mask, when { privateSpace -> privateMark; clone -> cloneMark; else -> briefcase })
        return bmp.asImageBitmap() to mask.asImageBitmap()
    }

    /** Only Android 15 on tells a launcher a profile's kind. */
    private fun kindFor(user: UserHandle): ProfileKind? =
        if (user == Process.myUserHandle()) {
            null
        } else if (Build.VERSION.SDK_INT >= 35) {
            profileKindOf(runCatching { launcherApps.getLauncherUserInfo(user)?.userType }.getOrNull())
        } else {
            ProfileKind.WORK
        }

    /** PackageManager.getUserBadgedIcon leaves some work profiles unbadged. */
    private fun addBadge(
        icon: Bitmap,
        silhouette: Bitmap,
        mark: Path,
    ): Bitmap {
        val mask = if (silhouette.isMutable) silhouette else silhouette.copy(Bitmap.Config.ALPHA_8, true)
        val r = iconPx * 0.2f
        val cx = iconPx - r
        val cy = iconPx - r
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

        private val privateMark by lazy {
            PathParser()
                .parsePathString(
                    "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10" +
                        "c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1" +
                        "c1.71,0 3.1,1.39 3.1,3.1v2z",
                ).toPath()
                .asAndroidPath()
        }

        private const val BADGE_BACKGROUND = 0xFF3C4043.toInt()
    }
}
