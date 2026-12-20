package dev.omalauncher.pp.apps

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal suspend fun <T : Any> retrying(
    waitsMs: List<Long>,
    failed: (Exception) -> Unit,
    attempt: suspend () -> T,
): T? {
    for (wait in waitsMs + null) {
        try {
            return attempt()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
        if (wait != null) delay(wait)
    }
    return null
}
