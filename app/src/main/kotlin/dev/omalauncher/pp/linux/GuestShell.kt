package dev.omalauncher.pp.linux

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.Writer

/** What a guest command printed, kept apart, and how it exited (124: timed out). */
data class ShellResult(
    val out: String,
    val err: String,
    val code: Int,
) {
    val timedOut get() = code == 124
}

class GuestShell(
    private val proot: Proot,
) {
    private val mutex = Mutex()
    private var process: Process? = null
    private var stdin: Writer? = null
    private var stdout: BufferedReader? = null
    private var counter = 0

    /**
     * Runs [command]. If the shell died, it restarts; with [retry] the command
     * then runs again, which is only safe for commands without side effects.
     */
    suspend fun run(
        command: String,
        timeoutSeconds: Int = 10,
        retry: Boolean = true,
    ): ShellResult =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching { exec(command, timeoutSeconds) }.getOrElse {
                    stop()
                    if (!retry) throw it
                    exec(command, timeoutSeconds)
                }
            }
        }

    private fun exec(
        command: String,
        timeoutSeconds: Int,
    ): ShellResult {
        ensureStarted()
        val marker = "__omarchy_done_${counter++}__"
        stdin!!.apply {
            write(guestScript(command, timeoutSeconds, marker))
            flush()
        }
        val out = StringBuilder()
        var code: Int
        while (true) {
            val line = readLine()
            if (line.startsWith("$marker ")) {
                code = line.substringAfter(' ').toIntOrNull() ?: -1
                break
            }
            out.appendLine(line)
        }
        val err = StringBuilder()
        while (true) {
            val line = readLine()
            if (line == marker) break
            err.appendLine(line)
        }
        return ShellResult(out.toString().trimEnd(), err.toString().trim(), code)
    }

    private fun readLine() = stdout!!.readLine() ?: error("guest shell exited")

    private fun ensureStarted() {
        if (process?.isAlive == true) return
        val p = proot.process("exec bash --noprofile --norc").start()
        process = p
        stdin = p.outputStream.bufferedWriter()
        stdout = p.inputStream.bufferedReader()
        stdin!!.apply {
            write("__err=/tmp/.guest-shell-err-\$\$ __out=/tmp/.guest-shell-out-\$\$\n")
            flush()
        }
    }

    private fun stop() {
        process?.let(::killTree)
        process = null
    }
}

private const val MAX_OUT_KB = 4096

private const val BACKGROUND_WAIT_S = 1

/**
 * bash: a process [command] leaves in the background keeps the pipe to cat open, so only [BACKGROUND_WAIT_S] is waited for
 * its end. head and dd would hold back or cut off small writes. Files such a process still writes to are replaced.
 */
internal fun guestScript(
    command: String,
    timeoutSeconds: Int,
    marker: String,
): String =
    "exec 3< <({ { timeout $timeoutSeconds bash -c ${shellQuote(command)} </dev/null 2>\"\$__err\" 4>&-; printf '%d\\n' \"\$?\" >&4; } | " +
        "(trap '' XFSZ; ulimit -f $MAX_OUT_KB; exec cat >\"\$__out\"); } 4>&1 2>/dev/null); " +
        "read -r __code <&3; read -t $BACKGROUND_WAIT_S -r _ <&3; __left=\$?; exec 3<&-; " +
        "cat \"\$__out\"; printf '\\n%s %d\\n' $marker \"\${__code:--1}\"; " +
        "head -c 8192 \"\$__err\"; printf '\\n%s\\n' $marker; " +
        "[ \$__left -gt 128 ] && rm -f \"\$__out\" \"\$__err\"\n"

class ShellPool(
    proot: Proot,
    size: Int,
) {
    private val idle = Channel<GuestShell>(size).apply { repeat(size) { trySend(GuestShell(proot)) } }

    suspend fun run(
        command: String,
        timeoutSeconds: Int = 10,
        retry: Boolean = true,
    ): ShellResult {
        val shell = idle.receive()
        try {
            return shell.run(command, timeoutSeconds, retry)
        } finally {
            idle.trySend(shell)
        }
    }
}
