package dev.omalauncher.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import dev.omalauncher.R

fun <T> ActivityResultLauncher<T>.pick(
    context: Context,
    input: T,
) {
    try {
        launch(input)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.backup_no_picker), Toast.LENGTH_SHORT).show()
    }
}
