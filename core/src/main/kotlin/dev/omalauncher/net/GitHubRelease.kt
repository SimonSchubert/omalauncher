package dev.omalauncher.net

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.BuildConfig
import dev.omalauncher.system.installerOf
import dev.omalauncher.system.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** An install an F-Droid client made never asks GitHub: F-Droid ships each release some days later and updates it itself. */
class GitHubRelease(
    private val context: Context,
    private val tagPrefix: String,
) {
    private val fromFdroid = installerOf(context) in FDROID_CLIENTS
    private val scope = MainScope()
    private var checkedAt = 0L

    private var page: String? = null

    var newer by mutableStateOf<String?>(null)
        private set

    var checking by mutableStateOf(false)
        private set

    fun check(force: Boolean = false) {
        if (fromFdroid || checking) return
        if (!force && System.currentTimeMillis() - checkedAt < CHECK_EVERY) return
        checking = true
        scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { String(httpGet(RELEASES)) }
                val found = newerRelease(json, tagPrefix, BuildConfig.VERSION_NAME)
                page = found?.second
                newer = found?.first
                checkedAt = System.currentTimeMillis()
            } catch (e: Exception) {
                Log.w(TAG, "checking GitHub for a release failed", e)
            } finally {
                checking = false
            }
        }
    }

    fun open() {
        val page = page ?: return
        if (!context.openUrl(page)) Log.w(TAG, "no app opens $page")
    }

    internal companion object {
        const val TAG = "GitHubRelease"
        const val RELEASES = "https://api.github.com/repos/SimonSchubert/omalauncher/releases?per_page=100"
        const val CHECK_EVERY = 60 * 60_000L

        val FDROID_CLIENTS = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid")

        private val VERSION = Regex("""\d+(?:\.\d+)*""")

        /** GitHub releases also hold drafts, pre-releases and other tags, like mesa-zink-…; Omalauncher's are like v1.5.0, Omaracle's like omaracle-v1.0.0. */
        fun newerRelease(
            json: String,
            tagPrefix: String,
            current: String,
        ): Pair<String, String>? {
            val releases = JSONArray(json)
            val versions =
                (0 until releases.length()).mapNotNull { i ->
                    val r = releases.getJSONObject(i)
                    if (r.optBoolean("draft") || r.optBoolean("prerelease")) return@mapNotNull null
                    val tag = r.optString("tag_name")
                    val version = tag.removePrefix(tagPrefix)
                    if (!tag.startsWith(tagPrefix) || !VERSION.matches(version)) return@mapNotNull null
                    version to r.optString("html_url")
                }
            return versions.filter { compareVersions(it.first, current) > 0 }.maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
        }

        fun compareVersions(
            a: String,
            b: String,
        ): Int {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
