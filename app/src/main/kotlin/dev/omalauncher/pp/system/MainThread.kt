package dev.omalauncher.pp.system

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

fun <T> onMainThread(block: () -> T): T {
    val main = Looper.getMainLooper()
    return runAndWait(main.isCurrentThread, { Handler(main).post(it) }, block)
}

internal fun <T> runAndWait(
    alreadyThere: Boolean,
    post: (Runnable) -> Unit,
    block: () -> T,
): T {
    if (alreadyThere) return block()
    val task = FutureTask(block)
    post(task)
    return try {
        task.get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}
