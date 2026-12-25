package dev.omalauncher.pp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import dev.omalauncher.pp.ui.settings.SettingsPages

class SettingsActivity : LauncherActivity() {
    private val stack = mutableStateListOf<SettingsPage>()

    private var homePage by mutableIntStateOf(1)

    override fun create(savedInstanceState: Bundle?) {
        // Android brings this back on its own after it ended the process.
        runtime.start()
        // Android ends the process when a permission is turned off on its page: back from it, the same screens show.
        val saved = savedInstanceState?.getStringArrayList(STATE_STACK)?.mapNotNull { name -> SettingsPage.entries.firstOrNull { it.name == name } }
        if (saved.isNullOrEmpty()) {
            open(intent)
        } else {
            homePage = savedInstanceState.getInt(EXTRA_HOME_PAGE, homePage)
            stack += saved
        }
        setInstantContent {
            SettingsPages(runtime, stack, homePage, onClose = ::closeInstantly)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(STATE_STACK, ArrayList(stack.map { it.name }))
        outState.putInt(EXTRA_HOME_PAGE, homePage)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) {
        homePage = intent.getIntExtra(EXTRA_HOME_PAGE, homePage)
        val page = intent.getStringExtra(EXTRA_PAGE)?.let { name -> SettingsPage.entries.firstOrNull { it.name == name } } ?: SettingsPage.Settings
        if (page == SettingsPage.Settings && stack.firstOrNull() == SettingsPage.Settings) return
        stack.clear()
        stack += page
    }

    companion object {
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_HOME_PAGE = "home_page"
        private const val STATE_STACK = "stack"

        fun intent(
            context: Context,
            page: SettingsPage,
            homePage: Int?,
        ): Intent =
            Intent(context, SettingsActivity::class.java)
                .putExtra(EXTRA_PAGE, page.name)
                .apply { if (homePage != null) putExtra(EXTRA_HOME_PAGE, homePage) }
    }
}

enum class SettingsPage {
    Settings,
    Style,

    Pages,

    Themes,
    Agents,
    Store,

    FaceStore,

    AppStore,
    Packages,

    Linux,

    /** The SSH server and Linux's local servers, from settings › linux. */
    Ssh,
    Licenses,
    Gestures,

    /** What the bar finds besides apps. */
    Search,
    /** Apps hidden and renamed (apps.toml). */
    HiddenApps,
    /** The quick settings tiles, to add; a long press on the terminal or ask tile opens it too. */
    QuickTiles,
    /** Focus mode's profiles and the app timers. */
    Focus,
    /** Snapshots of Linux to roll back to, from settings › linux. */
    Snapshots,
    /** Scheduled agent jobs, from the agents screen. */
    Jobs,
    Permissions,

    Computers,

    HallOfFame,

    PanelStore,

    Backup,

    WallpaperStore,
}
