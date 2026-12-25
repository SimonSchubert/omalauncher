package dev.omalauncher.pp.ui

interface KeyTarget {
    fun key(
        code: Int,
        pressed: Boolean,
    )

    fun typeCodePoint(cp: Int)

    fun paste(text: String)

    fun composing(text: CharSequence) = Unit
}
