package dev.omalauncher.net

import android.content.Context
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

class GitHubStars(
    context: Context,
) {
    private val scope = MainScope()
    private val prefs = context.getSharedPreferences("github", Context.MODE_PRIVATE)
    private var checking = false

    var count by mutableStateOf(prefs.getInt(STARS, -1).takeIf { it >= 0 })
        private set

    @MainThread
    fun check() {
        if (checking || System.currentTimeMillis() - prefs.getLong(CHECKED_AT, 0) < CHECK_EVERY) return
        checking = true
        scope.launch {
            try {
                val stars = withContext(Dispatchers.IO) { parse(String(httpGet(API_URL), Charsets.UTF_8)) }
                if (stars != null) {
                    count = stars
                    prefs.edit { putInt(STARS, stars).putLong(CHECKED_AT, System.currentTimeMillis()) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "loading GitHub stars failed", e)
            } finally {
                checking = false
            }
        }
    }

    internal companion object {
        const val TAG = "GitHubStars"
        const val REPO_URL = "https://github.com/SimonSchubert/omalauncher"
        const val API_URL = "https://api.github.com/repos/SimonSchubert/omalauncher"
        const val CHECK_EVERY = 6 * 60 * 60_000L
        private const val STARS = "stars"
        private const val CHECKED_AT = "checked_at"

        fun parse(json: String): Int? = runCatching { JSONObject(json).optInt("stargazers_count", -1) }.getOrNull()?.takeIf { it >= 0 }

        fun label(count: Int): String = if (count < 1000) count.toString() else String.format(java.util.Locale.ROOT, "%.1fk", count / 1000.0).replace(".0k", "k")
    }
}
