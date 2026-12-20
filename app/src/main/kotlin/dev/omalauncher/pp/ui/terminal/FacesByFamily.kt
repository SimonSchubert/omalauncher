package dev.omalauncher.pp.ui.terminal

import androidx.annotation.MainThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlin.coroutines.CoroutineContext

@MainThread
internal class FacesByFamily<T>(
    private val scope: CoroutineScope,
    private val context: CoroutineContext,
    private val load: (String) -> Loaded<T>,
) {
    class Loaded<T>(
        val faces: T,
        val answered: Boolean,
    )

    private var current: Pair<String, Deferred<Loaded<T>>>? = null

    suspend fun get(family: String): T {
        val known = current?.takeIf { it.first == family }
        val loading = known ?: (family to scope.async(context) { load(family) }).also { current = it }
        val loaded = loading.second.await()
        if (!loaded.answered && current === loading) current = null
        return loaded.faces
    }
}
