package dev.omalauncher.pp.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.edit
import dev.omalauncher.pp.R

@Composable
fun rememberAskPermission(
    permission: String,
    settings: Intent? = null,
    then: (Boolean) -> Unit = {},
): () -> Unit = rememberAskPermissions(listOf(permission), settings, then)

@Composable
fun rememberAskPermissions(
    permissions: List<String>,
    settings: Intent? = null,
    then: (Boolean) -> Unit = {},
): () -> Unit {
    val activity = LocalActivity.current
    val refusals = remember(permissions, activity) { activity?.let { a -> permissions.map { Refusals(a, it) { settings ?: appDetails(a) } } }.orEmpty() }
    val answered by rememberUpdatedState(then)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            answered(permissions.all { results[it] == true })
            refusals.firstOrNull { results[it.permission] != true }?.answered(false)
        }
    return {
        refusals.forEach { it.asking() }
        launcher.launch(permissions.toTypedArray())
    }
}

fun appDetails(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal class Refusals(
    private val activity: Activity,
    val permission: String,
    /** Made only when needed: the activity has no package name yet when this is made. */
    private val settings: () -> Intent?,
) {
    /** Whether Android would explain itself as it asked: true after one refusal, false again after the second. */
    private var refusedOnce = false

    /**
     * Whether it was ever refused: Android says false for "explain" both before the first ask and once it won't ask
     * any more, and a dialog backed out of says no without a refusal.
     */
    private val refused get() = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun asking() {
        refusedOnce = activity.shouldShowRequestPermissionRationale(permission)
    }

    fun answered(granted: Boolean) {
        val explain = activity.shouldShowRequestPermissionRationale(permission)
        val noDialog = !granted && !refusedOnce && !explain && !refused.getBoolean(permission, false)
        if (noDialog && RestrictedSettings.blocks(permission, Build.VERSION.SDK_INT, RestrictedSettings.source(activity))) {
            runCatching { activity.startActivity(appDetails(activity)) }
            Toast.makeText(activity, activity.getString(R.string.permissions_restricted_settings), Toast.LENGTH_LONG).show()
            return
        }
        if (!granted && explain) refused.edit { putBoolean(permission, true) }
        // After two refusals Android stops showing the dialog and answers no at once. False before and after, once
        // refused: no dialog came, whereas a second refusal just now was true before, and the user has said no.
        if (!granted && !refusedOnce && !explain && refused.getBoolean(permission, false)) {
            settings()?.let { runCatching { activity.startActivity(it) } }
        }
    }

    private companion object {
        const val PREFS = "permissions_refused"
    }
}
