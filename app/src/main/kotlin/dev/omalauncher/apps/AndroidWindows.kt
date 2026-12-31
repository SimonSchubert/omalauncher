package dev.omalauncher.apps

import android.app.ActivityOptions
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect as AndroidRect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.ui.geometry.Rect
import dev.omalauncher.Runtime
import kotlin.math.roundToInt

object AndroidWindows {
    private const val TAG = "AndroidWindows"
    private const val ADJACENT_DELAY_MS = 450L
    private const val FLOAT_SHARE = 0.6f

    private val handler = Handler(Looper.getMainLooper())
    private var adjacent: Runnable? = null

    fun canSplit(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true

    fun canFloat(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)

    fun partnerOf(
        recent: List<String>,
        self: String,
    ): String? = recent.firstOrNull { it != self && it.startsWith("a:") && !it.substringAfter(':').contains('@') }

    fun partner(
        runtime: Runtime,
        app: AndroidApp,
    ): AndroidApp? = partnerOf(runtime.usage.recent, app.key)?.let { appOf(runtime, it) as? AppHit.Android }?.app

    fun split(
        context: Context,
        first: AndroidApp,
        second: AndroidApp?,
    ) {
        open(context, first.component)
        val task = Runnable { second?.let { open(context, it.component, flags = Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT) } }
        adjacent?.let(handler::removeCallbacks)
        adjacent = task
        handler.postDelayed(task, ADJACENT_DELAY_MS)
    }

    fun float(
        context: Context,
        app: AndroidApp,
    ) {
        val size = context.resources.displayMetrics
        val bounds = floatBounds(size.widthPixels.toFloat(), size.heightPixels.toFloat())
        val options = ActivityOptions.makeBasic().setLaunchBounds(bounds.toAndroidRect()).toBundle()
        open(context, app.component, options)
    }

    fun floatBounds(
        width: Float,
        height: Float,
    ): Rect {
        val upright = width <= height
        val w = width * (if (upright) FLOAT_SHARE else 1 - FLOAT_SHARE)
        val h = height * (if (upright) 1 - FLOAT_SHARE else FLOAT_SHARE)
        val left = (width - w) / 2
        val top = (height - h) / 2
        return Rect(left, top, left + w, top + h)
    }

    private fun open(
        context: Context,
        component: ComponentName,
        options: Bundle? = null,
        flags: Int = 0,
    ) {
        val intent =
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or flags)
        runCatching { context.startActivity(intent, options) }.onFailure { Log.w(TAG, "cannot open $component", it) }
    }

    private fun Rect.toAndroidRect() = AndroidRect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())
}
