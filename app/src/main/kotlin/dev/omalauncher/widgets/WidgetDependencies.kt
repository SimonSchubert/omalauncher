package dev.omalauncher.widgets

import androidx.compose.runtime.mutableStateMapOf
import dev.omalauncher.Runtime
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.pacmanInstall
import dev.omalauncher.linux.runJob
import dev.omalauncher.linux.withPacman
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WidgetDependencies(
    private val proot: Proot,
    private val runtime: Runtime,
    private val engine: WidgetEngine,
    private val services: WidgetServices,
    private val checks: WidgetChecks,
    private val scope: CoroutineScope,
) {
    private val autoInstall = HashSet<String>()

    val missing = mutableStateMapOf<String, List<String>>()

    val installs = mutableStateMapOf<String, Install>()

    sealed interface Install {
        data object Running : Install

        data class Failed(
            val log: String,
        ) : Install
    }

    fun recheck() {
        scope.launch { check(engine.specs.toList()) }
    }

    suspend fun check(specs: List<WidgetSpec>) {
        if (!engine.linux) return
        val programs = specs.mapNotNull { it.program }
        val packages = programs.flatMap { it.requires["pacman"].orEmpty() }.distinct()
        val bins = programs.flatMap { it.programs }.distinct()
        if (packages.isEmpty() && bins.isEmpty()) {
            missing.clear()
            return
        }
        val out = runCatching { services.shells.run(DependencyCheck.script(packages, bins), 20).out }.getOrElse { return }
        val found = DependencyCheck.parse(out)
        val missingPkgs = found.packages
        val missingBins = found.programs
        for (spec in specs) {
            val p = spec.program ?: continue
            val need = p.requires["pacman"].orEmpty().filter { it in missingPkgs }
            if (need.isEmpty()) missing.remove(spec.file.name) else missing[spec.file.name] = need
            if (need.isNotEmpty() && autoInstall.remove(spec.file.name)) install(spec)
            val undeclared = if (need.isEmpty()) p.programs.filter { it in missingBins } else emptyList()
            for (bin in undeclared) {
                if (warned.add("${spec.file.name}:${spec.stamp}:$bin")) {
                    checks.error(spec.file, "warning: runs `$bin`, which isn't installed; add its package to requires { pacman: [...] }", append = true)
                }
            }
        }
    }

    private val warned = HashSet<String>()

    /** A full sync, as the bootstrap does, so no partial upgrades. */
    fun install(spec: WidgetSpec) {
        val name = spec.file.name
        val packages = missing[name].orEmpty()
        if (packages.isEmpty() || installs[name] == Install.Running) return
        installs[name] = Install.Running
        scope.launch {
            val (ok, tail) = runtime.pacman.lock.withLock { withContext(Dispatchers.IO) { proot.withPacman { proot.runJob(pacmanInstall(packages)) } } }
            if (ok) installs.remove(name) else installs[name] = Install.Failed(tail.toString())
            check(engine.specs.toList())
        }
    }

    fun installWhenLoaded(fileName: String) {
        autoInstall += fileName
    }

    fun clear() {
        missing.clear()
        installs.clear()
    }
}
