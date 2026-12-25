package dev.omalauncher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import dev.omalauncher.voice.Speech

/** Some speech apps (FUTO Voice Input) have no recognizer other apps can use, only their own "speak now" screen. */
class SpeakNowActivity : ComponentActivity() {
    private val speakNow =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val heard =
                result.data
                    ?.takeIf { result.resultCode == Activity.RESULT_OK }
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()
            Speech.spoken(heard)
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val ask =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .apply { intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) } }
        runCatching { speakNow.launch(ask) }.onFailure {
            Speech.spoken(null)
            finish()
        }
    }
}
