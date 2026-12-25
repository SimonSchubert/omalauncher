package dev.omalauncher.pp

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.pp.ui.files.FilesScreen

class FilesActivity : LauncherActivity() {
    private var startPath by mutableStateOf(DEFAULT_PATH)

    override fun create(savedInstanceState: Bundle?) {
        if (!runtime.bootstrap.wanted) {
            finishAndRemoveTask()
            return
        }
        startPath = intent.getStringExtra(EXTRA_PATH) ?: DEFAULT_PATH
        setInstantContent {
            FilesScreen(runtime, startPath, onExit = ::backInstantly)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_PATH)?.let { startPath = it }
    }

    companion object {
        const val EXTRA_PATH = "path"
        const val DEFAULT_PATH = "/root"
    }
}
