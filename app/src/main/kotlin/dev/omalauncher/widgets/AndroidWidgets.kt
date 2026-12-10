package dev.omalauncher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.runtime.mutableStateListOf

data class AndroidWidgetRecord(
    val appWidgetId: Int,
    val provider: ComponentName?,
    val onHome: Boolean = true,
)

class AndroidWidgets(
    context: Context,
    hostId: Int = DEFAULT_HOST_ID,
) {
    private val appContext = context.applicationContext
    private val host = AppWidgetHost(appContext, hostId)
    private val manager = AppWidgetManager.getInstance(appContext)
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val views = mutableMapOf<Int, AppWidgetHostView>()
    private val sizes = mutableMapOf<Int, Pair<Int, Int>>()
    val records = mutableStateListOf<AndroidWidgetRecord>()

    init {
        loadRecords()
    }

    fun allocateId(): Int = host.allocateAppWidgetId()

    fun add(appWidgetId: Int): Boolean {
        if (appWidgetId < 0) return false
        if (records.any { it.appWidgetId == appWidgetId }) return true
        val provider = manager.getAppWidgetInfo(appWidgetId)?.provider ?: return false
        records.add(AndroidWidgetRecord(appWidgetId, provider, onHome = true))
        persist()
        return true
    }

    fun setOnHome(appWidgetId: Int, onHome: Boolean) {
        val index = records.indexOfFirst { it.appWidgetId == appWidgetId }
        if (index < 0 || records[index].onHome == onHome) return
        records[index] = records[index].copy(onHome = onHome)
        persist()
    }

    fun remove(appWidgetId: Int) {
        if (records.removeAll { it.appWidgetId == appWidgetId }) persist()
        preferences.edit().remove(providerKey(appWidgetId)).remove(homeKey(appWidgetId)).apply()
        views.remove(appWidgetId)?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
        }
        host.deleteAppWidgetId(appWidgetId)
    }

    fun view(appWidgetId: Int): AppWidgetHostView {
        require(records.any { it.appWidgetId == appWidgetId }) {
            "Unknown app widget ID: $appWidgetId"
        }
        val info = requireNotNull(manager.getAppWidgetInfo(appWidgetId)) {
            "No provider metadata for app widget ID: $appWidgetId"
        }
        return views.getOrPut(appWidgetId) { host.createView(appContext, appWidgetId, info) }
    }

    fun updateSize(appWidgetId: Int, widthDp: Int, heightDp: Int) {
        if (records.none { it.appWidgetId == appWidgetId } || widthDp <= 0 || heightDp <= 0) return
        val size = widthDp to heightDp
        if (sizes[appWidgetId] == size) return
        sizes[appWidgetId] = size
        manager.updateAppWidgetOptions(
            appWidgetId,
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            },
        )
    }

    fun startListening() = host.startListening()

    fun stopListening() = host.stopListening()

    fun cleanup() {
        views.values.forEach { view ->
            (view.parent as? ViewGroup)?.removeView(view)
        }
        views.clear()
        host.stopListening()
    }

    private fun loadRecords() {
        val ids = preferences.getIntArray(KEY_IDS) ?: return
        ids.forEach { id ->
            if (id >= 0) {
                val flattened = preferences.getString(providerKey(id), null)
                records.add(
                    AndroidWidgetRecord(
                        id,
                        flattened?.let(ComponentName::unflattenFromString),
                        preferences.getBoolean(homeKey(id), true),
                    ),
                )
            }
        }
    }

    private fun persist() {
        preferences.edit().apply {
            putIntArray(KEY_IDS, records.map { it.appWidgetId }.toIntArray())
            records.forEach { record ->
                record.provider?.let { putString(providerKey(record.appWidgetId), it.flattenToString()) }
                    ?: remove(providerKey(record.appWidgetId))
                putBoolean(homeKey(record.appWidgetId), record.onHome)
            }
        }.apply()
    }

    private fun android.content.SharedPreferences.getIntArray(key: String): IntArray? =
        getString(key, null)?.split(',')?.mapNotNull(String::toIntOrNull)?.toIntArray()

    private fun android.content.SharedPreferences.Editor.putIntArray(key: String, values: IntArray) {
        putString(key, values.joinToString(","))
    }

    private fun providerKey(id: Int) = "$KEY_PROVIDER_PREFIX$id"
    private fun homeKey(id: Int) = "$KEY_HOME_PREFIX$id"

    companion object {
        private const val DEFAULT_HOST_ID = 0x4f4d
        private const val PREFERENCES = "android_app_widgets"
        private const val KEY_IDS = "ids"
        private const val KEY_PROVIDER_PREFIX = "provider_"
        private const val KEY_HOME_PREFIX = "home_"
    }
}
