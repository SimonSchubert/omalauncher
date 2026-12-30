package dev.omalauncher.ui.store

import android.content.Context
import android.widget.Toast
import dev.omalauncher.R
import dev.omalauncher.storage.fileError
import java.io.IOException

internal suspend fun <T : Any> Context.orToast(
    failed: (IOException) -> String = { resources.getString(R.string.store_install_failed, resources.fileError(it)) },
    work: suspend () -> T,
): T? =
    try {
        work()
    } catch (e: IOException) {
        Toast.makeText(this, failed(e), Toast.LENGTH_LONG).show()
        null
    }
