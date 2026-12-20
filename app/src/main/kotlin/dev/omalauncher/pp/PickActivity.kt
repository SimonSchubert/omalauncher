package dev.omalauncher.pp

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import dev.omalauncher.pp.storage.showingStorage
import kotlinx.coroutines.CompletableDeferred

/** Android's file picker reaches any file, Download's included, which no folder grant does. */
class PickActivity : ComponentActivity() {
    private val pick =
        registerForActivityResult(
            object : ActivityResultContracts.OpenMultipleDocuments() {
                override fun createIntent(
                    context: Context,
                    input: Array<String>,
                ) = super.createIntent(context, input).showingStorage()
            },
        ) { uris ->
            answer(uris)
            finish()
        }

    private val photo =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            answer(listOfNotNull(uri))
            finish()
        }

    private val photos =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
            answer(uris)
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null && waiting == null) return finish()
        if (savedInstanceState == null) {
            val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            runCatching {
                when (intent.getStringExtra(EXTRA_PHOTOS)) {
                    PHOTO -> photo.launch(images)
                    PHOTOS -> photos.launch(images)
                    else -> pick.launch(arrayOf("*/*"))
                }
            }.onFailure {
                answer(emptyList())
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) answer(emptyList())
    }

    companion object {
        const val EXTRA_PHOTOS = "photos"
        const val PHOTO = "one"
        const val PHOTOS = "many"
        const val MAX_PHOTOS = 20

        @Volatile private var waiting: CompletableDeferred<List<Uri>>? = null

        fun picked(): CompletableDeferred<List<Uri>> = CompletableDeferred<List<Uri>>().also { waiting?.complete(emptyList()); waiting = it }

        private fun answer(uris: List<Uri>) {
            waiting?.complete(uris)
            waiting = null
        }
    }
}
