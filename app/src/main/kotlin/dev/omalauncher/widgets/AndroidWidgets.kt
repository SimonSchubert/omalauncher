package dev.omalauncher.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateListOf
import dev.omalauncher.upgrade.Versioned
import dev.omalauncher.upgrade.mapObjects
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.max

/**
 * Custom [AppWidgetHostView] for home tiles: while [editing] is true (tile selected in edit mode),
 * intercepts touches so [dev.omalauncher.ui.home.HomeGrid] handles drags and resizes without
 * triggering the widget's own click targets.
 */
class TileAppWidgetHostView(
    context: Context,
) : AppWidgetHostView(context) {
    var editing: Boolean = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = editing || super.onInterceptTouchEvent(ev)

    override fun onTouchEvent(event: MotionEvent): Boolean = if (editing) false else super.onTouchEvent(event)

    /** Notifies the widget provider of its current tile size in dp so responsive widgets adapt. */
    fun updateSizeDp(
        widthDp: Int,
        heightDp: Int,
    ) {
        if (widthDp <= 0 || heightDp <= 0) return
        val w = widthDp.toFloat()
        val h = heightDp.toFloat()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                updateAppWidgetSize(Bundle.EMPTY, listOf(SizeF(w, h)))
            } else {
                @Suppress("DEPRECATION")
                updateAppWidgetSize(Bundle.EMPTY, widthDp, heightDp, widthDp, heightDp)
            }
        }
    }
}

private class TileAppWidgetHost(
    context: Context,
    hostId: Int,
) : AppWidgetHost(context, hostId) {
    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = TileAppWidgetHostView(context)
}

/** One available native Android widget shown in the picker, grouped under its owning app. */
data class AndroidWidgetOption(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appLabel: String,
    val packageName: String,
    val cells: Pair<Int, Int>,
)

/**
 * Hosts and persists native Android AppWidgets on the home grid.
 *
 * Uses [AppWidgetHost] to allocate/bind/configure widget IDs and caches [TileAppWidgetHostView]
 * instances so swiping between home pages reattaches existing views instead of recreating them.
 * Persisted in SharedPreferences via [Versioned], mirroring [Shortcuts]. Main thread.
 */
class AndroidWidgets(
    private val context: Context,
    private val layout: WidgetLayout,
) {
    private val appContext = context.applicationContext
    private val manager: AppWidgetManager? = runCatching { AppWidgetManager.getInstance(appContext) }.getOrNull()
    private val host: TileAppWidgetHost? = runCatching { TileAppWidgetHost(appContext, HOST_ID) }.getOrNull()
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val items = mutableStateListOf<AndroidWidgetItem>()
    private val views = HashMap<Int, TileAppWidgetHostView>()
    private var listening = false

    /** Pending widget placement waiting on system bind or configuration activity result. */
    private data class Pending(
        val appWidgetId: Int,
        val info: AppWidgetProviderInfo,
        val page: Int,
    )

    private var pending: Pending? = null

    /** Launches [AppWidgetManager.ACTION_APPWIDGET_BIND] from the foreground home activity. */
    var launchBind: ((Intent) -> Unit)? = null

    /** Launches a widget's configuration activity from the foreground home activity. */
    var launchConfigure: ((AppWidgetHost, Int) -> Unit)? = null

    /** Called after every save; [HomeStore] writes layout.toml then. */
    var onSave: () -> Unit = {}

    init {
        (Versioned.read(prefs.getString(ITEMS, null), VERSION) as? JSONArray)?.let { array ->
            items += array.mapObjects(::parse)
        }
    }

    fun startListening() {
        if (listening) return
        listening = true
        runCatching { host?.startListening() }.onFailure { Log.w(TAG, "startListening failed", it) }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        runCatching { host?.stopListening() }.onFailure { Log.w(TAG, "stopListening failed", it) }
    }

    /** Native widgets on the grid of [screen], with screen-specific page overrides when not [Screen.MAIN]. */
    fun onGrid(screen: Screen = layout.screen): List<HomeItem> {
        if (screen == Screen.MAIN) return items.toList()
        layout.pageStamp
        return items.map { item ->
            item.copy(page = layout.page(item.key, screen) ?: screen.fromMain(item.page))
        }
    }

    /** Provider info for a placed widget, or null if its app was uninstalled or ID is invalid. */
    fun infoOf(appWidgetId: Int): AppWidgetProviderInfo? = runCatching { manager?.getAppWidgetInfo(appWidgetId) }.getOrNull()

    /** Whether [item]'s provider declares a configuration activity (so the edit bar offers "configure"). */
    fun isConfigurable(item: AndroidWidgetItem): Boolean = infoOf(item.appWidgetId)?.configure != null

    /** Opens the configuration activity for an already-placed widget. */
    fun reconfigure(item: AndroidWidgetItem) {
        val h = host ?: return
        if (infoOf(item.appWidgetId)?.configure == null) return
        launchConfigure?.invoke(h, item.appWidgetId)
    }

    /** Returns the cached [TileAppWidgetHostView] for [appWidgetId], creating it if its provider exists. */
    fun viewFor(appWidgetId: Int): TileAppWidgetHostView? {
        views[appWidgetId]?.let { return it }
        val h = host ?: return null
        val info = infoOf(appWidgetId) ?: return null
        val created =
            runCatching { h.createView(appContext, appWidgetId, info) as? TileAppWidgetHostView }
                .onFailure { Log.w(TAG, "createView failed for $appWidgetId", it) }
                .getOrNull() ?: return null
        created.setAppWidget(appWidgetId, info)
        views[appWidgetId] = created
        return created
    }

    /**
     * Begins placing [info] on [page]: allocates a widget ID, binds it (asking Android for permission
     * if not already allowed), runs its configuration activity if required, and then adds it to home.
     */
    fun addWidget(
        info: AppWidgetProviderInfo,
        page: Int,
    ) {
        val h = host ?: return
        val m = manager ?: return
        cancelPending()
        val id = runCatching { h.allocateAppWidgetId() }.getOrNull() ?: return
        val bound = runCatching { m.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) {
            onBound(Pending(id, info, page))
        } else {
            val ask = launchBind
            if (ask == null) {
                runCatching { h.deleteAppWidgetId(id) }
                return
            }
            pending = Pending(id, info, page)
            val intent =
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
                }
            ask(intent)
        }
    }

    /** Result callback from [MainActivity] after [AppWidgetManager.ACTION_APPWIDGET_BIND]. */
    fun onBindResult(ok: Boolean) {
        val p = pending ?: return
        pending = null
        if (ok) {
            onBound(p)
        } else {
            runCatching { host?.deleteAppWidgetId(p.appWidgetId) }
        }
    }

    /** Result callback from [MainActivity] after a widget's configuration activity finishes. */
    fun onConfigureResult(ok: Boolean) {
        val p = pending ?: return
        pending = null
        if (ok) {
            finishAdd(p)
        } else {
            runCatching { host?.deleteAppWidgetId(p.appWidgetId) }
        }
    }

    private fun onBound(p: Pending) {
        val h = host ?: return
        val needsConfig = p.info.configure != null && !isConfigOptional(p.info)
        if (needsConfig) {
            val configure = launchConfigure
            if (configure == null) {
                runCatching { h.deleteAppWidgetId(p.appWidgetId) }
                return
            }
            pending = p
            configure(h, p.appWidgetId)
        } else {
            finishAdd(p)
        }
    }

    private fun isConfigOptional(info: AppWidgetProviderInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        } else {
            false
        }

    private fun finishAdd(p: Pending) {
        val cols = layout.columns
        val size = defaultCells(p.info, cols)
        val minSize = minCells(p.info, cols)
        val label = runCatching { p.info.loadLabel(appContext.packageManager) }.getOrNull().orEmpty().ifBlank { p.info.provider.shortClassName }
        val item =
            AndroidWidgetItem(
                appWidgetId = p.appWidgetId,
                page = if (layout.screen == Screen.MAIN) p.page else 1,
                provider = p.info.provider,
                label = label,
                size = size,
                minSize = minSize,
                resizable = p.info.resizeMode != AppWidgetProviderInfo.RESIZE_NONE,
            )
        items.removeAll { it.appWidgetId == p.appWidgetId }
        items += item
        if (layout.screen != Screen.MAIN) layout.setPage(item.key, p.page)
        save()
    }

    private fun cancelPending() {
        val p = pending ?: return
        pending = null
        runCatching { host?.deleteAppWidgetId(p.appWidgetId) }
    }

    /** Moves an Android widget to [page] on [screen]. */
    fun move(
        key: String,
        page: Int,
        screen: Screen = layout.screen,
    ) {
        if (screen != Screen.MAIN) {
            layout.setPage(key, page, screen)
            return
        }
        val i = items.indexOfFirst { it.key == key }
        if (i < 0) return
        if (items[i].page == page) return
        items[i] = items[i].copy(page = page)
        save()
    }

    /** Removes an Android widget from home and releases its system AppWidget ID. */
    fun remove(key: String) {
        val i = items.indexOfFirst { it.key == key }
        if (i < 0) return
        val removed = items.removeAt(i)
        views.remove(removed.appWidgetId)
        runCatching { host?.deleteAppWidgetId(removed.appWidgetId) }
        layout.remove(key)
        save()
    }

    /** Lists all installed Android AppWidget providers grouped by app name, sorted alphabetically. */
    fun availableWidgets(columns: Int = layout.columns): List<Pair<String, List<AndroidWidgetOption>>> {
        val pm = appContext.packageManager
        val providers = runCatching { manager?.installedProviders.orEmpty() }.getOrDefault(emptyList())
        val options =
            providers.mapNotNull { info ->
                val pkg = info.provider.packageName
                val appLabel =
                    runCatching {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo).toString()
                    }.getOrDefault(pkg)
                val label = runCatching { info.loadLabel(pm) }.getOrNull().orEmpty().ifBlank { info.provider.shortClassName }
                AndroidWidgetOption(
                    info = info,
                    label = label,
                    appLabel = appLabel,
                    packageName = pkg,
                    cells = defaultCells(info, columns),
                )
            }
        return options
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, { it.appLabel }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .groupBy { it.appLabel }
            .entries
            .map { it.key to it.value }
    }

    /** Loads a preview bitmap (or icon fallback) for a picker option; call off the main thread. */
    fun loadPreview(info: AppWidgetProviderInfo): Bitmap? {
        val density = appContext.resources.displayMetrics.densityDpi
        val drawable =
            runCatching { info.loadPreviewImage(appContext, density) }.getOrNull()
                ?: runCatching { info.loadIcon(appContext, density) }.getOrNull()
                ?: return null
        return drawableToBitmap(drawable, maxPx = 360)
    }

    /** Loads the owning app's icon for a picker group header; call off the main thread. */
    fun loadAppIcon(packageName: String): Bitmap? {
        val drawable = runCatching { appContext.packageManager.getApplicationIcon(packageName) }.getOrNull() ?: return null
        return drawableToBitmap(drawable, maxPx = 96)
    }

    private fun drawableToBitmap(
        drawable: Drawable,
        maxPx: Int,
    ): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && drawable.bitmap.width <= maxPx && drawable.bitmap.height <= maxPx) {
            return drawable.bitmap
        }
        val rawW = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
        val rawH = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
        val scale = minOf(1f, maxPx.toFloat() / max(rawW, rawH))
        val w = (rawW * scale).toInt().coerceAtLeast(1)
        val h = (rawH * scale).toInt().coerceAtLeast(1)
        return runCatching {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bmp
        }.getOrNull()
    }

    private fun defaultCells(
        info: AppWidgetProviderInfo,
        columns: Int,
    ): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            return info.targetCellWidth.coerceIn(1, columns) to info.targetCellHeight.coerceIn(1, 8)
        }
        val w = dpToCells(info.minWidth).coerceIn(1, columns)
        val h = dpToCells(info.minHeight).coerceIn(1, 8)
        return w to h
    }

    private fun minCells(
        info: AppWidgetProviderInfo,
        columns: Int,
    ): Pair<Int, Int> {
        val rw = info.minResizeWidth.takeIf { it > 0 } ?: info.minWidth
        val rh = info.minResizeHeight.takeIf { it > 0 } ?: info.minHeight
        return dpToCells(rw).coerceIn(1, columns) to dpToCells(rh).coerceIn(1, 8)
    }

    private fun dpToCells(dp: Int): Int {
        if (dp <= 0) return 1
        // Standard Android formula: cells = ceil((dp + 30) / 70), clamped to at least 1.
        return ceil((dp + 30.0) / 70.0).toInt().coerceAtLeast(1)
    }

    private fun parse(o: JSONObject): AndroidWidgetItem {
        val provider = ComponentName.unflattenFromString(o.optString("provider")) ?: ComponentName("", "")
        return AndroidWidgetItem(
            appWidgetId = o.getInt("id"),
            page = o.optInt("page", 1),
            provider = provider,
            label = o.optString("label"),
            size = o.optInt("w", 4).coerceAtLeast(1) to o.optInt("h", 2).coerceAtLeast(1),
            minSize = o.optInt("minW", 1).coerceAtLeast(1) to o.optInt("minH", 1).coerceAtLeast(1),
            resizable = o.optBoolean("resizable", true),
        )
    }

    private fun save() {
        val array = JSONArray()
        for (w in items) {
            array.put(
                JSONObject()
                    .put("id", w.appWidgetId)
                    .put("page", w.page)
                    .put("provider", w.provider.flattenToString())
                    .put("label", w.label)
                    .put("w", w.size.first)
                    .put("h", w.size.second)
                    .put("minW", w.minSize.first)
                    .put("minH", w.minSize.second)
                    .put("resizable", w.resizable),
            )
        }
        prefs.edit().putString(ITEMS, Versioned.write(VERSION, array)).apply()
        onSave()
    }

    companion object {
        private const val TAG = "AndroidWidgets"
        private const val HOST_ID = 0x4F4D4157 // "OMAW"
        private const val PREFS = "android_widgets"
        private const val ITEMS = "items"
        private const val VERSION = 1
    }
}
