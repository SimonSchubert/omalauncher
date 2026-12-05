package dev.omalauncher

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import dev.omalauncher.system.installerOf

/** Only an install Play made can take Play's updates. */
class LauncherUpdates(
    context: Context,
) {
    private val fromPlay = installerOf(context) == PLAY_STORE
    private val manager by lazy { AppUpdateManagerFactory.create(context) }

    /** Play's AppUpdateInfo starts only one update screen. */
    private var info: AppUpdateInfo? = null

    var available by mutableStateOf(false)
        private set

    var checking by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    /** Play doesn't say the newer version's name. */
    val version: String? = null

    /** Play answers from its own cache. */
    @Suppress("UNUSED_PARAMETER")
    fun check(force: Boolean = false) {
        if (!fromPlay || checking) return
        checking = true
        manager.appUpdateInfo
            .addOnSuccessListener {
                val availability = it.updateAvailability()
                // Play's update screen picks up an update it started earlier and hasn't finished.
                val usable =
                    (availability == UpdateAvailability.UPDATE_AVAILABLE || availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) &&
                        it.isUpdateTypeAllowed(IMMEDIATE)
                info = it.takeIf { usable }
                available = usable
            }
            .addOnFailureListener { Log.w(TAG, "checking Google Play for an update failed", it) }
            .addOnCompleteListener { checking = false }
    }

    fun start(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val info = info ?: return check()
        this.info = null
        failed = false
        if (!manager.startUpdateFlowForResult(info, launcher, IMMEDIATE)) check()
    }

    /** Play's update screen returns here only when it didn't restart the launcher: canceled, or failed. */
    fun onResult(resultCode: Int) {
        failed = resultCode == ActivityResult.RESULT_IN_APP_UPDATE_FAILED
        check()
    }

    private companion object {
        const val TAG = "LauncherUpdates"
        const val PLAY_STORE = "com.android.vending"
        val IMMEDIATE: AppUpdateOptions = AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE)
    }
}
