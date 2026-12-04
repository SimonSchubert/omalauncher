package dev.omalauncher.apps

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.math.pow

class AppUsage(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("app_usage", Context.MODE_PRIVATE)

    private val scores = mutableStateMapOf<String, Pair<Double, Long>>()

    init {
        for ((key, value) in prefs.all) {
            val (score, at) = (value as? String)?.split(',') ?: continue
            scores[key] = (score.toDoubleOrNull() ?: continue) to (at.toLongOrNull() ?: continue)
        }
    }

    var recent by mutableStateOf(order())
        private set

    private fun order() = scores.entries.sortedByDescending { it.value.second }.map { it.key }

    var settled by mutableIntStateOf(0)
        private set

    fun settle() {
        recent = order()
        settled++
    }

    fun record(key: String) {
        val now = System.currentTimeMillis()
        val score = score(key, now) + 1
        scores[key] = score to now
        prefs.edit { putString(key, "$score,$now") }
    }

    fun score(
        key: String,
        now: Long = System.currentTimeMillis(),
    ): Double {
        val (score, at) = scores[key] ?: return 0.0
        return score * 0.5.pow((now - at).coerceAtLeast(0) / HALF_LIFE)
    }

    fun last(key: String): Long? = scores[key]?.second

    private companion object {
        const val HALF_LIFE = 14 * 24 * 60 * 60 * 1000.0
    }
}
