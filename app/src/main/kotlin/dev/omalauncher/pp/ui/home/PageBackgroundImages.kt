package dev.omalauncher.pp.ui.home

import android.content.Context
import androidx.annotation.MainThread
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.omalauncher.pp.graphics.decodeForScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PageBackgroundImages(private val context: Context) {
    private val decoded = mutableStateMapOf<File, ImageBitmap>()

    @MainThread
    fun get(file: File): ImageBitmap? = decoded[file]

    @MainThread
    fun has(file: File): Boolean = file in decoded

    @MainThread
    suspend fun keep(files: Set<File>) {
        decoded.keys.retainAll(files)
        for (file in files) {
            if (file in decoded) continue
            val image = withContext(Dispatchers.IO) { decodeForScreen(file, context)?.asImageBitmap() } ?: continue
            decoded[file] = image
        }
    }
}
