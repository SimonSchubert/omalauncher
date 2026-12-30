package dev.omalauncher.system

import android.content.Context
import androidx.core.content.edit
import dev.omalauncher.ScreenAgent
import dev.omalauncher.linux.ScreenApp
import dev.omalauncher.linux.ScreenAnswer
import dev.omalauncher.linux.ScreenConsent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AppGrants(
    always: Set<String>,
    private val now: () -> Long,
) {
    val always = always.toMutableSet()
    private val lately = HashMap<String, Long>()

    fun allowed(pkg: String): Boolean = pkg in always || lately[pkg]?.let { now() - it < GRANT_MS } == true

    fun allow(
        pkg: String,
        forever: Boolean,
    ) {
        if (forever) always += pkg else lately[pkg] = now()
    }

    fun forgetUnless(serviceEnabled: Boolean): Boolean {
        if (serviceEnabled) return false
        always.clear()
        lately.clear()
        return true
    }

    companion object {
        const val GRANT_MS = 10 * 60_000L
    }
}

class ScreenApps(
    context: Context,
) : ScreenConsent {
    enum class Reply { No, Allow, Always, None }

    class Ask(
        val app: ScreenApp,
    ) {
        val reply = CompletableDeferred<Reply>()
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val grants = AppGrants(prefs.getStringSet(ALWAYS, null).orEmpty(), System::currentTimeMillis)
    private val one = Mutex()

    override fun granted(app: ScreenApp) = grants.allowed(app.pkg)

    override suspend fun ask(app: ScreenApp): ScreenAnswer =
        one.withLock {
            if (grants.allowed(app.pkg)) return@withLock ScreenAnswer.Yes
            val ask = Ask(app)
            val shown = withContext(Dispatchers.Main) { ScreenAgent.ask(ask) }
            if (!shown) return@withLock ScreenAnswer.NotAsked
            val reply = withTimeoutOrNull(ASK_MS) { ask.reply.await() } ?: Reply.None
            withContext(Dispatchers.Main) { ScreenAgent.asked(ask) }
            if (reply == Reply.No) return@withLock ScreenAnswer.No
            if (reply == Reply.None) return@withLock ScreenAnswer.Unanswered
            grants.allow(app.pkg, forever = reply == Reply.Always)
            if (reply == Reply.Always) prefs.edit { putStringSet(ALWAYS, grants.always.toSet()) }
            ScreenAnswer.Yes
        }

    fun forgetUnless(serviceEnabled: Boolean) {
        if (grants.forgetUnless(serviceEnabled)) prefs.edit { remove(ALWAYS) }
    }

    private companion object {
        const val PREFS = "screen_agent"
        const val ALWAYS = "always"
        const val ASK_MS = 60_000L
    }
}
