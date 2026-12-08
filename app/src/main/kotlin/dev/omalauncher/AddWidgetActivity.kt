package dev.omalauncher

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class AddWidgetActivity : ComponentActivity() {
    private val runtime get() = (application as App).runtime
    private val catalog get() = runtime.appWidgets
    private var id = NO_ID
    private var page = 1
    private var callbackId = 0
    private var info: AppWidgetProviderInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = intent.getIntExtra(PAGE, 1)
        callbackId = intent.getIntExtra(CALLBACK, 0)
        @Suppress("DEPRECATION")
        val provider = intent.getParcelableExtra<ComponentName>(PROVIDER)
        info = provider?.let(catalog::provider)
        val info = info
        if (info == null) {
            deliver(null)
            finish()
            return
        }
        // Android may recreate this activity while its bind dialog or the widget's settings are open.
        id = savedInstanceState?.getInt(ID, NO_ID) ?: NO_ID
        if (id != NO_ID) return
        id = catalog.allocate()
        if (catalog.bind(id, info)) {
            configure(info)
        } else {
            @Suppress("DEPRECATION")
            startActivityForResult(catalog.bindIntent(id, info), BIND)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(ID, id)
    }

    @Deprecated("Android's AppWidgetHost starts widget configuration for an Activity requestCode")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val info = info
        if (info == null || id == NO_ID) {
            deliver(null)
            finish()
            return
        }
        if (resultCode != RESULT_OK) return cancel()
        when (requestCode) {
            BIND -> configure(info)
            CONFIGURE -> finishBound(info)
        }
    }

    private fun configure(info: AppWidgetProviderInfo) {
        if (!catalog.needsConfiguring(info)) return finishBound(info)
        // Android widgets whose configuration activity refuses to launch are placed as-is by stock launchers.
        if (!catalog.configure(this, id, CONFIGURE)) finishBound(info)
    }

    private fun finishBound(info: AppWidgetProviderInfo) {
        val boundId = id
        id = NO_ID
        if (callbackId != 0) {
            deliver(boundId to info)
        } else {
            val widgets = runtime.widgets
            widgets.androidWidgets.add(catalog.item(boundId, info, page, widgets.layout))
        }
        finish()
    }

    private fun cancel() {
        if (id != NO_ID) catalog.delete(id)
        id = NO_ID
        deliver(null)
        finish()
    }

    private fun deliver(result: Pair<Int, AppWidgetProviderInfo>?) {
        if (callbackId != 0) {
            callbacks.remove(callbackId)?.invoke(result)
            callbackId = 0
        }
    }

    companion object {
        private const val PROVIDER = "provider"
        private const val PAGE = "page"
        private const val CALLBACK = "callback"
        private const val ID = "id"
        private const val NO_ID = -1
        private const val BIND = 1
        private const val CONFIGURE = 2

        private val nextCallback = AtomicInteger(1)
        private val callbacks = ConcurrentHashMap<Int, (Pair<Int, AppWidgetProviderInfo>?) -> Unit>()

        fun start(
            context: Context,
            provider: ComponentName,
            page: Int,
        ) = context.startActivity(
            Intent(context, AddWidgetActivity::class.java)
                .putExtra(PROVIDER, provider)
                .putExtra(PAGE, page)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )

        fun bind(
            context: Context,
            provider: ComponentName,
            onResult: (Pair<Int, AppWidgetProviderInfo>?) -> Unit,
        ) {
            val token = nextCallback.getAndIncrement()
            callbacks[token] = onResult
            context.startActivity(
                Intent(context, AddWidgetActivity::class.java)
                    .putExtra(PROVIDER, provider)
                    .putExtra(CALLBACK, token)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
