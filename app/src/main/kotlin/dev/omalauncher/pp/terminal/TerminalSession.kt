package dev.omalauncher.pp.terminal

import dev.omalauncher.pp.linux.Proot
import dev.omalauncher.pp.linux.shellQuote
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

class TerminalSession(
    argv: List<String>,
    env: List<String>,
    cwd: String,
    cols: Int,
    rows: Int,
    cellWidth: Int = 0,
    cellHeight: Int = 0,
    leader: Boolean = true,
    @Volatile var onOutput: () -> Unit = {},
    private val onExit: (Int) -> Unit = {},
) : AutoCloseable {
    @Volatile var onEvent: (VtEvent) -> Unit = {}

    val vt = Vt(cols, rows, cellWidth, cellHeight)

    private val fd: Int
    private val pid: Int
    private val wakeRead: Int
    private val wakeWrite: Int

    /** Guards [fd] and [wakeWrite]: once the reading thread closes them, their numbers may belong to other files. */
    private val lock = Any()

    @Volatile private var open = true
    private var closed = false

    private val outbox = LinkedBlockingQueue<ByteArray>()
    private val writer: Thread

    @Volatile var hasOutput = false
        private set

    @Volatile var exitCode: Int? = null
        private set

    init {
        val wake = PtyNative.wakePipe()
        val started = wake?.let { PtyNative.start(argv.toTypedArray(), env.toTypedArray(), cwd, rows, cols, leader) }
        if (wake == null || started == null) {
            wake?.forEach(PtyNative::close)
            vt.close()
            throw IOException("can't start ${argv.firstOrNull()} on a terminal")
        }
        fd = started[0]
        pid = started[1]
        wakeRead = wake[0]
        wakeWrite = wake[1]
        if (cellWidth > 0 && cellHeight > 0) PtyNative.resize(fd, rows, cols, cols * cellWidth, rows * cellHeight)
        writer = thread(name = "terminal-$pid-keys", isDaemon = true) { write() }
        thread(name = "terminal-$pid", isDaemon = true) { pump() }
    }

    private fun write() {
        while (true) {
            val bytes = outbox.take()
            if (bytes === END || !PtyNative.write(fd, wakeRead, bytes, 0, bytes.size)) break
        }
    }

    private fun pump() {
        val buf = ByteArray(BUFFER)
        while (true) {
            val n = PtyNative.read(fd, wakeRead, buf)
            if (n <= 0) break
            val left = vt.write(buf, n)
            if (left and Vt.REPLIES != 0) vt.replies()?.let(::send)
            if (left and Vt.EVENTS != 0) for (e in vt.events()) onEvent(e)
            hasOutput = true
            onOutput()
        }
        open = false
        outbox.put(END)
        synchronized(lock) { PtyNative.wake(wakeWrite) }
        writer.join()
        // Closing the master hangs the terminal up: its session leader gets SIGHUP, as when foot's window closes.
        synchronized(lock) {
            PtyNative.close(fd)
            PtyNative.close(wakeWrite)
            closed = true
        }
        PtyNative.close(wakeRead)
        val code = PtyNative.waitFor(pid)
        exitCode = code
        onExit(code)
    }

    fun send(bytes: ByteArray): Boolean {
        if (!open) return false
        outbox.put(bytes)
        return true
    }

    fun type(text: String) = send(text.encodeToByteArray())

    fun press(
        key: VtKey,
        mods: Int = 0,
        text: String? = null,
        unshifted: Int = 0,
    ): Boolean = vt.key(key, mods, text, unshifted)?.let(::send) ?: false

    fun paste(text: String) = vt.paste(text)?.let(::send) ?: false

    /** Grok asks for focus reports. */
    fun focus(gained: Boolean) = vt.focus(gained)?.let(::send) ?: false

    /** The program gets SIGWINCH. */
    fun resize(
        cols: Int,
        rows: Int,
        cellWidth: Int = 0,
        cellHeight: Int = 0,
    ) {
        vt.resize(cols, rows, cellWidth, cellHeight)
        synchronized(lock) { if (!closed) PtyNative.resize(fd, rows, cols, cols * cellWidth, rows * cellHeight) }
    }

    /** The shell gets SIGHUP and passes it on to its jobs; what ignores it (nohup) runs on, as after closing foot. */
    fun hangUp() {
        synchronized(lock) { if (!closed) PtyNative.wake(wakeWrite) }
    }

    override fun close() {
        hangUp()
        vt.close()
    }

    companion object {
        private const val BUFFER = 64 * 1024
        private val END = ByteArray(0)

        /**
         * The shell leads the terminal's session (`setsid -c`), not proot: proot ignores the hangup that ends a
         * shell when its terminal closes.
         */
        fun guest(
            proot: Proot,
            command: String?,
            cols: Int,
            rows: Int,
            cellWidth: Int = 0,
            cellHeight: Int = 0,
            onOutput: () -> Unit = {},
            onExit: (Int) -> Unit = {},
        ): TerminalSession {
            if (!TerminalLibrary.available) throw IOException("no built-in terminal in this build")
            val (argv, env) = proot.ptyCommand(guestScript(command))
            return TerminalSession(argv, env, proot.filesDir.path, cols, rows, cellWidth, cellHeight, false, onOutput, onExit)
        }

        /** foot also sets COLORTERM. */
        fun guestScript(command: String?): String {
            val program = command?.let { "bash -c ${shellQuote(it)}" } ?: "\"\${shell:-/bin/bash}\""
            return "shell=\$(getent passwd \"\$(id -u)\" | cut -d: -f7); exec env COLORTERM=truecolor setsid -c $program"
        }
    }
}
