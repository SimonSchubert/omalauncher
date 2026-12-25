package dev.omalauncher.pp.widgets

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

internal const val PARALLEL_COMPILES = 2

internal suspend fun <T, R> List<T>.mapCompiling(compile: (T) -> R): List<R> =
    withContext(Dispatchers.IO.limitedParallelism(PARALLEL_COMPILES)) {
        map { async { compile(it) } }.awaitAll()
    }
