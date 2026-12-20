package dev.omalauncher.pp.widgets

import androidx.annotation.MainThread
import androidx.annotation.WorkerThread
import dev.omalauncher.pp.widgets.lang.Program
import dev.omalauncher.pp.widgets.runtime.Services
import dev.omalauncher.pp.widgets.runtime.WidgetInstance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class WidgetStateFiles(
    private val stateDir: File,
    private val pickedDir: File,
    private val scope: CoroutineScope,
) {
    val writer = Dispatchers.IO.limitedParallelism(1)

    fun saved(name: String) = File(stateDir, "$name.json")

    fun sealed(name: String) = File(stateDir, "$name.secret")

    fun picked(name: String) = File(pickedDir, name)

    @WorkerThread
    fun kept(
        program: Program,
        services: Services,
        name: String,
    ) = WidgetInstance.kept(program, services, saved(name), sealed(name))

    suspend fun settled() = withContext(writer) {}

    @MainThread
    fun stop(instance: WidgetInstance) {
        val write = instance.stop()
        scope.launch(writer) { write() }
    }

    @MainThread
    fun forget(name: String) {
        scope.launch(writer) {
            saved(name).delete()
            sealed(name).delete()
            picked(name).deleteRecursively()
        }
    }
}
