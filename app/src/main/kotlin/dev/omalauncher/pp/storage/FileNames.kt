package dev.omalauncher.pp.storage

import android.webkit.MimeTypeMap

fun extension(name: String) = name.substringAfterLast('.', "").lowercase()

fun mimeOf(name: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension(name))
