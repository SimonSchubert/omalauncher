package dev.omaracle

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.ui.LocalPanelBack
import dev.omalauncher.ui.settings.AgentsScreen

enum class SettingsPage { Main, Agents }

class SettingsActivity : AgentActivity() {
    private var page by mutableStateOf(SettingsPage.Main)

    override fun create(savedInstanceState: Bundle?) {
        runtime.start()
        val first = SettingsPage.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_PAGE) } ?: SettingsPage.Main
        page = first
        setInstantContent {
            val back: () -> Unit = { if (page == first) finish() else page = first }
            BackHandler(onBack = back)
            CompositionLocalProvider(LocalPanelBack provides back) {
                when (page) {
                    SettingsPage.Main -> SettingsScreen(runtime, onDismiss = ::finish, onAgents = { page = SettingsPage.Agents })
                    SettingsPage.Agents -> AgentsScreen(runtime.agents, onDismiss = ::finish, onOpen = runtime::openTerminal)
                }
            }
        }
    }

    companion object {
        private const val EXTRA_PAGE = "page"

        fun intent(
            context: Context,
            page: SettingsPage,
        ): Intent = Intent(context, SettingsActivity::class.java).putExtra(EXTRA_PAGE, page.name)
    }
}
