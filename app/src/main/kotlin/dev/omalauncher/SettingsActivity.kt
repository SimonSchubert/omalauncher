package dev.omalauncher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.ui.settings.SettingsPages
import dev.omalauncher.widgets.market.StoreLink

class StoreArrival(
    val link: StoreLink,
)

class SettingsActivity : LauncherActivity() {
    private val stack = mutableStateListOf<SettingsPage>()

    private var homePage by mutableIntStateOf(1)

    private var arrival by mutableStateOf<StoreArrival?>(null)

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
            SettingsPages(runtime, stack, homePage, arrival, onClose = ::closeInstantly)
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
        arrival = intent.getStringExtra(EXTRA_STORE_LINK)?.let(StoreLink::of)?.let(::StoreArrival)
        stack.clear()
        stack += page
    }

    companion object {
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_HOME_PAGE = "home_page"
        private const val EXTRA_STORE_LINK = "store_link"
        private const val STATE_STACK = "stack"

        fun intent(
            context: Context,
            page: SettingsPage,
            homePage: Int?,
            storeLink: StoreLink? = null,
        ): Intent =
            Intent(context, SettingsActivity::class.java)
                .putExtra(EXTRA_PAGE, page.name)
                .putExtra(EXTRA_STORE_LINK, storeLink?.url)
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
    Licenses,
    Gestures,

    Permissions,

    Computers,

    HallOfFame,

    PanelStore,

    Backup,

    WallpaperStore,
}
