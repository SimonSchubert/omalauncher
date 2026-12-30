package dev.omalauncher.widgets

import dev.omalauncher.widgets.lang.OwlKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

internal const val PARALLEL_COMPILES = 2

internal val OwlKind.loadsAfterHome: Boolean
    get() =
        when (this) {
            OwlKind.App, OwlKind.Panel, OwlKind.Keybar -> true
            OwlKind.Widget, OwlKind.Face, OwlKind.Strip, OwlKind.Wallpaper -> false
        }

internal suspend fun <T, R> List<T>.mapCompiling(compile: (T) -> R): List<R> =
    withContext(Dispatchers.IO.limitedParallelism(PARALLEL_COMPILES)) {
        map { async { compile(it) } }.awaitAll()
    }
