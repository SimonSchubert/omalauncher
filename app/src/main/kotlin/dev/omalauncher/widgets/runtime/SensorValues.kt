package dev.omalauncher.widgets.runtime

fun FloatArray.startsFinite(count: Int): Boolean = (0 until minOf(count, size)).all { this[it].isFinite() }
