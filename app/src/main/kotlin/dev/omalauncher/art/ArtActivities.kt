package dev.omalauncher.art

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import dev.omalauncher.App
import dev.omalauncher.R
import dev.omalauncher.system.AppLanguage
import dev.omalauncher.widgets.Cell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun refusalMessage(
    context: Context,
    error: Throwable,
): String {
    val res =
        when ((error as? ArtStore.Refused)?.reason) {
            ArtStore.RefusalReason.UNREADABLE -> R.string.art_refused_unreadable
            ArtStore.RefusalReason.EMPTY -> R.string.art_refused_empty
            ArtStore.RefusalReason.NOT_IMAGE -> R.string.art_refused_not_image
            ArtStore.RefusalReason.CORRUPT -> R.string.art_refused_corrupt
            ArtStore.RefusalReason.TOO_BIG -> R.string.art_refused_too_big
            ArtStore.RefusalReason.SAVE_FAILED, null -> R.string.art_refused_save_failed
        }
    return context.getString(res)
}

private fun importAndPlace(
    activity: ComponentActivity,
    uri: Uri,
    page: Int?,
    cell: Cell?,
    notifyOnSuccess: Boolean,
) {
    val runtime = (activity.application as? App)?.runtime
    if (runtime == null) {
        activity.finish()
        return
    }
    val app = activity.applicationContext
    activity.lifecycleScope.launch {
        val result = withContext(Dispatchers.IO) { runCatching { runtime.widgets.artStore.import(uri) } }
        result
            .onSuccess { id ->
                val targetPage = page ?: runtime.widgets.activePage.coerceAtLeast(1)
                runtime.widgets.addArt(id, targetPage, cell)
                if (notifyOnSuccess) Toast.makeText(app, R.string.art_added_to_home, Toast.LENGTH_SHORT).show()
            }
            .onFailure { Toast.makeText(app, refusalMessage(app, it), Toast.LENGTH_LONG).show() }
        activity.finish()
    }
}

class ArtShareActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val uri =
            if (intent.action == Intent.ACTION_SEND) {
                runCatching { IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) }.getOrNull()
            } else {
                null
            }
        if (uri == null) {
            finish()
            return
        }
        importAndPlace(this, uri, page = null, cell = null, notifyOnSuccess = true)
    }
}

class ArtPickActivity : ComponentActivity() {
    private val pick =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) {
                finish()
            } else {
                importAndPlace(this, uri, page = requestedPage(), cell = requestedCell(), notifyOnSuccess = false)
            }
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun requestedPage(): Int? = if (intent.hasExtra(EXTRA_PAGE)) intent.getIntExtra(EXTRA_PAGE, 1) else null

    private fun requestedCell(): Cell? {
        val raw = intent.getIntArrayExtra(EXTRA_CELL) ?: return null
        if (raw.size != 4) return null
        return Cell(raw[0], raw[1], raw[2], raw[3])
    }

    companion object {
        const val EXTRA_PAGE = "dev.omalauncher.art.PAGE"
        const val EXTRA_CELL = "dev.omalauncher.art.CELL"

        fun intent(
            context: Context,
            page: Int? = null,
            cell: Cell? = null,
        ): Intent =
            Intent(context, ArtPickActivity::class.java).apply {
                page?.let { putExtra(EXTRA_PAGE, it) }
                cell?.let { putExtra(EXTRA_CELL, intArrayOf(it.x, it.y, it.w, it.h)) }
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        fun open(
            context: Context,
            page: Int? = null,
            cell: Cell? = null,
        ) = context.startActivity(intent(context, page, cell))
    }
}
