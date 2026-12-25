package dev.omalauncher.pp.linux

import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private const val TAG = "clipboard"

/** opencode and Claude Code attach a pasted image path as an image. */
class GuestImages(
    private val context: Context,
    val dir: File,
    private val guestPath: (File) -> String?,
    private val prefix: String = "clipboard",
) {
    fun save(
        uri: Uri,
        mime: String? = null,
    ): File? {
        val type = mime ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val ext = type?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType) ?: "img"
        val name = "$prefix-${LocalDateTime.now().format(NAME_TIME)}"
        val file = generateSequence(1) { it + 1 }.map { File(dir, if (it == 1) "$name.$ext" else "$name-$it.$ext") }.first { !it.exists() }
        try {
            dir.mkdirs()
            context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } ?: return null
        } catch (e: Exception) {
            Log.w(TAG, "saving the image failed", e)
            file.delete()
            return null
        }
        return file
    }

    fun guestPath(file: File) = guestPath.invoke(file)

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}
