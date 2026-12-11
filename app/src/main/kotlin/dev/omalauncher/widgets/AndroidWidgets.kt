package dev.omalauncher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.SparseIntArray
import androidx.compose.runtime.mutableStateListOf

data class AndroidWidgetRecord(
    val appWidgetId: Int,
    val provider: ComponentName,
    val onHome: Boolean = true,
)

data class AndroidWidgetCellSize(
    val minimum: Pair<Int, Int>,
    val target: Pair<Int, Int>,
    val maximum: Pair<Int, Int>,
)

class AndroidWidgets(
    context: Context,
    hostId: Int = DEFAULT_HOST_ID,
) {
    private val appContext = context.applicationContext
    private val host = AppWidgetHost(appContext, hostId)
    private val manager = AppWidgetManager.getInstance(appContext)
    private val legacy = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val sizes = mutableMapOf<Int, Pair<Int, Int>>()
    private val pendingIds = mutableSetOf<Int>()
    val records = mutableStateListOf<AndroidWidgetRecord>()

    init {
        importLegacy()
    }

    fun allocateId(): Int = host.allocateAppWidgetId().also(pendingIds::add)

    fun keepPendingId(appWidgetId: Int?) {
        if (appWidgetId != null && appWidgetId in host.appWidgetIds) pendingIds.add(appWidgetId)
    }

    fun add(appWidgetId: Int): Boolean {
        if (appWidgetId < 0) return false
        val provider = manager.getAppWidgetInfo(appWidgetId)?.provider ?: return false
        val existing = records.indexOfFirst { it.appWidgetId == appWidgetId }
        val record = AndroidWidgetRecord(appWidgetId, provider)
        pendingIds.remove(appWidgetId)
        if (existing < 0) records.add(record) else records[existing] = record
        return true
    }

    fun registerFromLayout(appWidgetId: Int, provider: ComponentName): Boolean {
        if (appWidgetId !in host.appWidgetIds || manager.getAppWidgetInfo(appWidgetId)?.provider != provider) return false
        val index = records.indexOfFirst { it.appWidgetId == appWidgetId }
        val record = AndroidWidgetRecord(appWidgetId, provider)
        if (index < 0) records.add(record) else records[index] = record
        return true
    }

    fun reconcile(placed: Map<Int, ComponentName>) {
        val validIds = host.appWidgetIds.toSet()
        val active = placed.filter { (id, provider) ->
            id in validIds && manager.getAppWidgetInfo(id)?.provider == provider
        }
        records.clear()
        records.addAll(active.map { AndroidWidgetRecord(it.key, it.value) })
        (validIds - active.keys - pendingIds).forEach(host::deleteAppWidgetId)
    }

    fun view(context: Context, appWidgetId: Int, colors: Map<String, Int>): AppWidgetHostView? {
        val record = records.firstOrNull { it.appWidgetId == appWidgetId } ?: return null
        val info = manager.getAppWidgetInfo(appWidgetId) ?: return null
        if (info.provider != record.provider) return null
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>()
            .firstOrNull() ?: return null
        val view = try {
            host.createView(activity, appWidgetId, info)
        } catch (_: IllegalArgumentException) {
            return null
        }
        view.setPadding(0, 0, 0, 0)
        updateColors(activity, view, colors)
        return view
    }

    fun updateColors(context: Context, view: AppWidgetHostView, colors: Map<String, Int>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val resources = context.resources
            val overrides = SparseIntArray()
            colors.forEach { (name, color) ->
                val id = resources.getIdentifier(name, "color", "android")
                if (id != 0) overrides.put(id, color)
            }
            if (overrides.size() > 0) view.setColorResources(overrides)
        }
    }

    fun updateSize(appWidgetId: Int, widthDp: Int, heightDp: Int) {
        if (records.none { it.appWidgetId == appWidgetId } || widthDp <= 0 || heightDp <= 0) return
        val size = widthDp to heightDp
        if (sizes[appWidgetId] == size) return
        sizes[appWidgetId] = size
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(widthDp.toFloat(), heightDp.toFloat())))
            }
        }
        manager.updateAppWidgetOptions(appWidgetId, options)
    }

    fun providerSize(appWidgetId: Int, columns: Int): AndroidWidgetCellSize {
        val info = manager.getAppWidgetInfo(appWidgetId) ?: return AndroidWidgetCellSize(1 to 1, 2 to 2, columns to Int.MAX_VALUE)
        val min = dpCells(info.minWidth, columns).coerceAtLeast(dpCells(info.minResizeWidth, columns)) to
            dpCells(info.minHeight, columns).coerceAtLeast(dpCells(info.minResizeHeight, columns))
        val target = if (Build.VERSION.SDK_INT >= 31) {
            (info.targetCellWidth.takeIf { it > 0 } ?: min.first).coerceAtLeast(min.first).coerceAtMost(columns) to
                (info.targetCellHeight.takeIf { it > 0 } ?: min.second).coerceAtLeast(min.second)
        } else min
        val max = if (Build.VERSION.SDK_INT >= 31) {
            (info.maxResizeWidth.takeIf { it > 0 }?.let { dpCells(it, columns) } ?: columns)
                .coerceAtLeast(min.first).coerceAtMost(columns) to
                (info.maxResizeHeight.takeIf { it > 0 }?.let(::dpHeightCells) ?: Int.MAX_VALUE).coerceAtLeast(min.second)
        } else {
            columns to Int.MAX_VALUE
        }
        return AndroidWidgetCellSize(min, target, max)
    }

    fun remove(appWidgetId: Int) {
        pendingIds.remove(appWidgetId)
        records.removeAll { it.appWidgetId == appWidgetId }
        sizes.remove(appWidgetId)
        host.deleteAppWidgetId(appWidgetId)
    }

    fun startListening() = host.startListening()
    fun stopListening() = host.stopListening()
    fun cleanup() = host.stopListening()

    fun canonicalLayoutWritten() {
        legacy.edit().clear().apply()
    }

    fun importLegacyHomeOnly() {
        val placed = records.filter { it.onHome }.associate { it.appWidgetId to it.provider }
        reconcile(placed)
    }

    private fun importLegacy() {
        val ids = legacy.getString(KEY_IDS, null)?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty()
        val live = host.appWidgetIds.toSet()
        for (id in ids) {
            if (id !in live) continue
            val info = manager.getAppWidgetInfo(id) ?: continue
            val oldProvider = legacy.getString("$KEY_PROVIDER_PREFIX$id", null)?.let(ComponentName::unflattenFromString)
            if (oldProvider == null || oldProvider == info.provider) {
                records.add(AndroidWidgetRecord(id, info.provider, legacy.getBoolean("$KEY_HOME_PREFIX$id", true)))
            }
        }
    }

    private fun dpCells(dp: Int, columns: Int) = ((dp + CELL_GAP_DP) / CELL_DP).coerceIn(1, columns)
    private fun dpHeightCells(dp: Int) = ((dp + CELL_GAP_DP) / CELL_DP).coerceAtLeast(1)

    companion object {
        private const val DEFAULT_HOST_ID = 0x4f4d
        private const val PREFERENCES = "android_app_widgets"
        private const val KEY_IDS = "ids"
        private const val KEY_PROVIDER_PREFIX = "provider_"
        private const val KEY_HOME_PREFIX = "home_"
        private const val CELL_DP = 72
        private const val CELL_GAP_DP = 8
    }
}
