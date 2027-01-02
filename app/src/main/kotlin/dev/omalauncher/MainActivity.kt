package dev.omalauncher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Bundle
import android.os.Process
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.widgets.render.BrowserPages
import dev.omalauncher.ui.ImagePicker
import dev.omalauncher.ui.WidgetAsks
import dev.omalauncher.theme.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.ui.KeyIndicated
import dev.omalauncher.ui.LauncherDirection
import dev.omalauncher.ui.keyPressed
import dev.omalauncher.ui.keysFocused
import dev.omalauncher.ui.keysStartAgain
import dev.omalauncher.ui.movesFocus
import dev.omalauncher.ui.home.gestureAction
import dev.omalauncher.theme.LauncherStyle
import dev.omalauncher.apps.widgetPickerPackage
import dev.omalauncher.ui.SystemBarsEffect
import dev.omalauncher.ui.applySystemBars
import dev.omalauncher.ui.showStatusBar
import dev.omalauncher.ui.home.LauncherRoot
import dev.omalauncher.ui.home.LauncherState
import dev.omalauncher.ui.home.PromptRequest
import dev.omalauncher.widgets.market.Share
import dev.omalauncher.widgets.market.StoreLink
import dev.omalauncher.backup.Backup
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.widgets.Screen
import dev.omalauncher.widgets.hasOptionalInitialWidgetConfiguration
import dev.omalauncher.widgets.shouldSaveConfiguredWidget

class MainActivity : ComponentActivity() {
    private val runtime get() = (application as App).runtime
    private val state = LauncherState()
    private val imagePicker = ImagePicker(this) { runtime }
    private val asks = WidgetAsks(this)
    private var pendingAndroidWidgetId: Int? = null
    private var pendingAndroidWidgetProvider: ComponentName? = null
    private var pendingAndroidWidgetPage: Int? = null
    private var pendingAndroidWidgetScreen: Screen? = null
    private var androidWidgetPickerJob: Job? = null
    private var widgetAppsJob: Job? = null
    private val androidWidgetBinding =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val id = pendingAndroidWidgetId ?: return@registerForActivityResult
            Log.d(ANDROID_WIDGET_TAG, "bind result id=$id result=${result.resultCode}")
            val selectedId = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) ?: id
            if (result.resultCode != RESULT_OK || selectedId != id) {
                discardPendingAndroidWidget(id)
                return@registerForActivityResult
            }
            finishAndroidWidgetBinding(id)
        }
    @Deprecated("Routes AppWidgetHost's legacy result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CONFIGURE_ANDROID_WIDGET) return
        val id = pendingAndroidWidgetId ?: return
        Log.d(ANDROID_WIDGET_TAG, "configure result id=$id result=$resultCode")
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        if (shouldSaveConfiguredWidget(resultCode, pendingAndroidWidgetProvider?.flattenToString(), info?.provider?.flattenToString())) {
            saveAndroidWidget(id)
        } else {
            discardPendingAndroidWidget(id)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAndroidWidgetId = savedInstanceState?.takeIf { it.containsKey(PENDING_ANDROID_WIDGET_ID) }
            ?.getInt(PENDING_ANDROID_WIDGET_ID)?.takeIf { it > 0 }
        pendingAndroidWidgetProvider = savedInstanceState?.getString(PENDING_ANDROID_WIDGET_PROVIDER)
            ?.let(ComponentName::unflattenFromString)
        pendingAndroidWidgetPage = savedInstanceState?.takeIf { it.containsKey(PENDING_ANDROID_WIDGET_PAGE) }
            ?.getInt(PENDING_ANDROID_WIDGET_PAGE)
        pendingAndroidWidgetScreen = savedInstanceState?.getString(PENDING_ANDROID_WIDGET_SCREEN)
            ?.let { key -> Screen.entries.firstOrNull { it.key == key } }
        // While a backup or device transfer runs, Android gives the process a plain Application, and Home starts this activity in it anyway.
        if (application !is App) {
            finish()
            return
        }
        applySystemBars(this, Palette.isLight)
        runtime.start()
        runtime.widgets.androidWidgets.keepPendingId(pendingAndroidWidgetId)
        state.onSettings = { page, homePage -> runtime.openSettings(page, homePage) }
        state.onAddAndroidWidget = { showAndroidWidgetPicker(null, null) }
        state.onAddAndroidWidgetsForApp = ::showAndroidWidgetPicker
        state.onSelectAndroidWidget = ::bindAndroidWidget
        state.onConfigureAndroidWidget = ::configureAndroidWidget
        setContent {
            KeyIndicated { LauncherDirection { LauncherRoot(runtime, state) } }
            SystemBarsEffect(this@MainActivity)
            val fullScreen by remember { derivedStateOf { state.fullScreen && runtime.widgets.openScreen == null } }
            val statusBar = LauncherStyle.style[Style.STATUS_BAR_SHOWN] && !fullScreen
            LaunchedEffect(statusBar) { showStatusBar(this@MainActivity, statusBar) }
        }
        handleDebugExec(intent)
        handleSharedWidget(intent)
        handleStoreLink(intent)
        if (Backup.takeOutcomeToShow()) runtime.openSettings(SettingsPage.Backup)
        lifecycleScope.launch {
            snapshotFlow { runtime.launcherReady }.first { it }
            withResumed { requestHomeRole() }
        }
    }

    private fun requestHomeRole() {
        val roles = getSystemService(RoleManager::class.java)
        if (!roles.isRoleAvailable(RoleManager.ROLE_HOME) || roles.isRoleHeld(RoleManager.ROLE_HOME)) return
        val prefs = LauncherData.prefs(this)
        if (prefs.getBoolean("home_role_asked", false)) return
        prefs.edit { putBoolean("home_role_asked", true) }
        @Suppress("DEPRECATION")
        try {
            startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 1)
        } catch (e: ActivityNotFoundException) {
            Log.w("home", "this phone can't ask for the home app", e)
        }
    }

    /** Debug builds: `--es exec foot`, or `--es theme kanagawa` (scripts/collage-captures.sh). */
    private fun handleDebugExec(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        intent.getStringExtra("exec")?.let(runtime::launchApp)
        intent.getStringExtra("theme")?.let { name ->
            lifecycleScope.launch {
                snapshotFlow { runtime.themes.loaded }.first { it }
                runtime.themes.themes.firstOrNull { it.name == name }?.let { runtime.themes.apply(it) }
                    ?: Log.w("debug", "no theme $name")
            }
        }
    }

    /** The store page's "open in Omalauncher" button can't keep a widget link's fragment: it passes the data as the `widget` extra. */
    private fun handleSharedWidget(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.data
        val link =
            runCatching { intent.getStringExtra("widget") }.getOrNull()
                ?: data?.takeIf { it.host == Share.HOST && it.path.orEmpty().startsWith(Share.PATH) }?.toString()
                ?: return
        state.shared = link
    }

    private fun handleStoreLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val link = intent.dataString?.let(StoreLink::of) ?: return
        runtime.openStoreLink(link)
    }

    override fun onResume() {
        super.onResume()
        away = false
        runtime.wm.focus(null)
        runtime.keyboard.imagePicker = imagePicker
        asks.resumed(runtime)
        runtime.widgets.cleanupUninstalledAndroidWidgets()
        removeStaleWindowTasks()
        // Android shows pinned shortcuts only to the default home app.
        runtime.androidApps.checkShortcutAccess()
        refreshWidgetApps()
        lifecycleScope.launch { runtime.themes.refreshLiveWallpaper() }
    }

    /** Android's task list goes through the system for each task, a few ms each. */
    private fun removeStaleWindowTasks() {
        lifecycleScope.launch {
            val windows =
                withContext(Dispatchers.IO) {
                    getSystemService(ActivityManager::class.java).appTasks.mapNotNull { task ->
                        val data = runCatching { task.taskInfo?.baseIntent?.data }.getOrNull() ?: return@mapNotNull null
                        if (data.scheme == "omarchy" && data.host == "window") task to data.lastPathSegment else null
                    }
                }
            val stale = windows.filter { (_, handle) -> runtime.wm.windowByHandle(handle) == null }.map { it.first }
            // Android throws on finishing a task that's already gone.
            if (stale.isNotEmpty()) withContext(Dispatchers.IO) { stale.forEach { runCatching { it.finishAndRemoveTask() } } }
        }
    }

    private var away = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (application !is App) return
        val nothingOpen =
            state.drawer.value == 0f && state.pulled == null && !state.homeMenuOpen && state.shared == null &&
                state.sharing == null && runtime.widgets.openScreen == null && state.editing == null
        val homePressed = !away && intent.hasCategory(Intent.CATEGORY_HOME)
        if (homePressed && nothingOpen) state.onHomeAgain()
        if (homePressed) {
            runtime.terminals.deactivate()
            currentFocus?.let {
                getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0)
                it.clearFocus()
            }
        }
        state.close()
        if (!away) state.closePull()
        state.closeScreens()
        runtime.widgets.openScreen = null
        state.editing = null
        handleDebugExec(intent)
        handleSharedWidget(intent)
        handleStoreLink(intent)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        runtime.androidApps.openAnimation.touched(window.decorView, event)
        return super.dispatchTouchEvent(event)
    }

    // Lint flags super.dispatchKeyEvent: ComponentActivity marks its override @RestrictTo, but Activity's is public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) keyPressed(window.decorView)
        if (event.isMetaPressed && event.action == KeyEvent.ACTION_DOWN && shortcut(event.keyCode)) return true
        if (event.keyCode != KeyEvent.KEYCODE_BACK && runtime.terminals.active != null && runtime.keyboard.handle(event)) return true
        if (movesFocus(event.keyCode) && event.action == KeyEvent.ACTION_DOWN) {
            if (keysStartAgain(window.decorView) || !keysFocused(window.decorView) && state.focusHome()) return true
        }
        return super.dispatchKeyEvent(event) || escapeAsBack(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && application is App) runtime.server.clipboardChanged()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED) {
                    val packageName = intent.data?.schemeSpecificPart ?: return
                    val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                    runtime.widgets.cleanupUninstalledAndroidWidgets(packageName, replacing)
                }
                refreshWidgetApps()
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, filter)
        androidWidgetPackageReceiver = receiver
        runtime.widgets.androidWidgets.startListening()
        runtime.widgets.homeStarted()
        runtime.screenStarted()
        BrowserPages.started(true)
    }

    /** Android sends the lift of keys held as home goes, like Super, elsewhere. */
    override fun onPause() {
        super.onPause()
        runtime.keyboard.releaseHeld()
        if (runtime.keyboard.imagePicker === imagePicker) runtime.keyboard.imagePicker = null
        asks.paused(runtime)
    }

    override fun onStop() {
        super.onStop()
        away = true
        state.closeNow()
        runtime.usage.settle()
        runtime.widgets.homeStopped()
        runtime.widgets.androidWidgets.stopListening()
        androidWidgetPackageReceiver?.let { runCatching { unregisterReceiver(it) } }
        androidWidgetPackageReceiver = null
        runtime.screenStopped()
        BrowserPages.started(false)
    }

    private var androidWidgetPackageReceiver: BroadcastReceiver? = null

    override fun onDestroy() {
        if (application is App) runtime.widgets.androidWidgets.clearViews(this)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        pendingAndroidWidgetId?.let { outState.putInt(PENDING_ANDROID_WIDGET_ID, it) }
        pendingAndroidWidgetProvider?.let { outState.putString(PENDING_ANDROID_WIDGET_PROVIDER, it.flattenToString()) }
        pendingAndroidWidgetPage?.let { outState.putInt(PENDING_ANDROID_WIDGET_PAGE, it) }
        pendingAndroidWidgetScreen?.let { outState.putString(PENDING_ANDROID_WIDGET_SCREEN, it.key) }
        super.onSaveInstanceState(outState)
    }

    private fun refreshWidgetApps() {
        widgetAppsJob?.cancel()
        widgetAppsJob = lifecycleScope.launch { runtime.widgets.androidWidgets.refreshWidgetApps() }
    }

    private fun showAndroidWidgetPicker(packageName: String?, profile: Long?) {
        if (pendingAndroidWidgetId != null) return
        if (packageName != null && !runtime.widgets.androidWidgets.hasProviders(packageName, profile)) return
        pendingAndroidWidgetPage = state.currentPage
        pendingAndroidWidgetScreen = runtime.widgets.layout.screen
        state.androidWidgetProviders = emptyList()
        androidWidgetPickerJob?.cancel()
        androidWidgetPickerJob = lifecycleScope.launch {
            val providers = withContext(Dispatchers.IO) {
                val widgetManager = runtime.widgets.androidWidgets
                val profiles = if (profile != null || packageName != null) listOf(profile) else {
                    getSystemService(android.os.UserManager::class.java).userProfiles.map {
                        if (it == Process.myUserHandle()) null
                        else getSystemService(android.os.UserManager::class.java).getSerialNumberForUser(it)
                    }
                }
                profiles.flatMap { userProfile -> widgetManager.installedHomeProviders(userProfile) }
                    .filter { widgetPickerPackage(it.provider.packageName, packageName, this@MainActivity.packageName) }
                    .distinctBy { "${it.provider.flattenToString()}@${it.profile}" }
                    .sortedBy { runCatching { it.loadLabel(packageManager).toString().lowercase() }.getOrDefault(it.provider.packageName) }
            }
            if (!isFinishing && !isDestroyed && state.androidWidgetProviders != null) {
                state.androidWidgetProviders = providers.takeUnless { packageName != null && it.isEmpty() }
            }
        }
    }

    private fun bindAndroidWidget(providerInfo: AppWidgetProviderInfo) {
        if (pendingAndroidWidgetId != null) return
        val id = runtime.widgets.androidWidgets.allocateId()
        pendingAndroidWidgetId = id
        val manager = AppWidgetManager.getInstance(this)
        val provider = providerInfo.provider
        pendingAndroidWidgetProvider = provider
        Log.d(ANDROID_WIDGET_TAG, "bind provider=${provider.flattenToShortString()} id=$id")
        runCatching {
            if (manager.bindAppWidgetIdIfAllowed(id, providerInfo.profile, provider, null)) {
                finishAndroidWidgetBinding(id)
            } else {
                androidWidgetBinding.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, providerInfo.profile),
                )
            }
        }.onFailure {
            Log.w(ANDROID_WIDGET_TAG, "binding failed provider=${provider.flattenToShortString()} id=$id", it)
            discardPendingAndroidWidget(id)
        }
    }

    private fun configureAndroidWidget(id: Int) {
        if (pendingAndroidWidgetId != null) return
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id) ?: return
        if (info.configure == null) return
        launchAndroidWidgetConfiguration(id, RECONFIGURE_ANDROID_WIDGET)
    }

    private fun finishAndroidWidgetBinding(id: Int) {
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        Log.d(ANDROID_WIDGET_TAG, "bound id=$id provider=${info?.provider?.flattenToShortString()} configure=${info?.configure}")
        if (info == null || info.provider != pendingAndroidWidgetProvider) {
            discardPendingAndroidWidget(id)
        } else if (info.configure == null || hasOptionalInitialWidgetConfiguration(info.widgetFeatures)) {
            saveAndroidWidget(id)
        } else if (!launchAndroidWidgetConfiguration(id, CONFIGURE_ANDROID_WIDGET)) {
            discardPendingAndroidWidget(id)
        }
    }

    private fun launchAndroidWidgetConfiguration(id: Int, requestCode: Int): Boolean = try {
        runtime.widgets.androidWidgets.startConfigureActivityForResult(this, id, requestCode)
        true
    } catch (e: RuntimeException) {
        Log.w(ANDROID_WIDGET_TAG, "configuration could not start id=$id", e)
        false
    }

    private fun saveAndroidWidget(id: Int) {
        val added = runtime.widgets.androidWidgets.add(id)
        Log.d(ANDROID_WIDGET_TAG, "save id=$id added=$added provider=${AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.flattenToShortString()}")
        if (added) runtime.widgets.home.changed(
            id,
            pendingAndroidWidgetPage ?: state.currentPage,
            pendingAndroidWidgetScreen ?: runtime.widgets.layout.screen,
        )
        else runtime.widgets.androidWidgets.remove(id)
        clearPendingAndroidWidgetSetup()
    }

    private fun discardPendingAndroidWidget(id: Int) {
        clearPendingAndroidWidgetSetup()
        runtime.widgets.androidWidgets.remove(id)
    }

    private fun clearPendingAndroidWidgetSetup() {
        pendingAndroidWidgetId = null
        pendingAndroidWidgetProvider = null
        pendingAndroidWidgetPage = null
        pendingAndroidWidgetScreen = null
    }

    private companion object {
        const val CONFIGURE_ANDROID_WIDGET = 502
        const val RECONFIGURE_ANDROID_WIDGET = 503
        const val ANDROID_WIDGET_TAG = "AndroidWidget"
        const val PENDING_ANDROID_WIDGET_ID = "pending_android_widget_id"
        const val PENDING_ANDROID_WIDGET_PROVIDER = "pending_android_widget_provider"
        const val PENDING_ANDROID_WIDGET_PAGE = "pending_android_widget_page"
        const val PENDING_ANDROID_WIDGET_SCREEN = "pending_android_widget_screen"
    }

    private fun shortcut(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> if (runtime.terminals.active != null) runtime.terminals.deactivate() else return false
            // Android keeps Super+Space (the Assistant on a Pixel) and Super+Enter (Home) for itself.
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_SPACE -> state.toggle()
            KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_ENTER -> runtime.terminal(null, "Terminal")
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (state.pulled != null) {
                    state.closePull()
                } else {
                    (runtime.gestureAction(runtime.gestures.swipeDown, state) ?: return false)()
                }
            KeyEvent.KEYCODE_A -> state.promptRequest = PromptRequest.Type
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> state.requestedPage = keyCode - KeyEvent.KEYCODE_0
            else -> return false
        }
        return true
    }
}
