package dev.omalauncher.storage

import android.content.res.Resources
import androidx.annotation.StringRes
import dev.omalauncher.R
import java.io.IOException

enum class FileFault(
    @StringRes val text: Int,
    val english: String,
) {
    Exists(R.string.files_exists, "%s already exists"),
    InvalidName(R.string.files_invalid_name, "invalid name"),
    IntoItself(R.string.files_into_itself, "can't put a folder inside itself"),
    PhoneFolderItself(R.string.files_phone_folder_itself, "a phone folder itself is added and removed in settings (permissions)"),
    PhoneFolderNeeded(R.string.files_phone_folder_needed, "add phone folders in settings (permissions); files go in them"),
    CantCreate(R.string.files_cant_create, "cannot create %s"),
    CantDelete(R.string.files_cant_delete, "cannot delete %s"),
    OutsideLinux(R.string.files_outside_linux, "outside Linux: %s"),
    Gone(R.string.files_gone, "no %s"),
    NotCopyable(R.string.files_not_copyable, "%s isn't a file or folder"),
}

class FileFailure(
    val fault: FileFault,
    val name: String = "",
) : IOException(fault.english.replace("%s", name))

fun Resources.fileError(error: Throwable): String =
    if (error is FileFailure) getString(error.fault.text, error.name) else error.message ?: getString(R.string.files_failed)
