package dev.omalauncher.pp.widgets.runtime

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.omalauncher.pp.widgets.lang.TurnLimit
import dev.omalauncher.pp.widgets.lang.WidgetStopped

/** Android offers to close an app whose main thread is busy for five seconds, and closing it ends Linux with it (#532). */
internal class MainTurnLimit(
    private val main: Thread,
    private val clock: () -> Long,
    private val cpuClock: () -> Long,
    private val afterThisTurn: (() -> Unit) -> Unit,
    private val onStop: () -> Unit,
    private val onRefused: () -> Unit,
) : TurnLimit {
    private var began = 0L
    private var spent = 0L
    private var watching = false
    private var cpuAtWatch = 0L
    private var sampledAt = Long.MIN_VALUE
    private var sampledCpu = 0L

    var stopped = false
        private set

    override fun enter() {
        if (Thread.currentThread() !== main) return
        if (stopped) {
            onRefused()
            throw WidgetStopped(MESSAGE)
        }
        began = clock()
        if (!watching && (sampledAt == Long.MIN_VALUE || began - sampledAt > SAMPLE_NANOS)) {
            sampledAt = began
            sampledCpu = cpuClock()
        }
    }

    override fun leave() {
        if (Thread.currentThread() !== main) return
        spent += clock() - began
        if (spent < WATCH_NANOS || stopped) return
        if (!watching) {
            watching = true
            cpuAtWatch = sampledCpu
            afterThisTurn(::endTurn)
        }
        if (spent >= LIMIT_NANOS && cpuClock() - cpuAtWatch >= LIMIT_NANOS / 2) {
            stopped = true
            onStop()
        }
    }

    fun resume() {
        stopped = false
        spent = 0
    }

    private fun endTurn() {
        watching = false
        spent = 0
    }

    companion object {
        const val MESSAGE = "too much work in one update (it held the launcher for over 2 seconds)"

        private const val LIMIT_NANOS = 2_000_000_000L

        private const val SAMPLE_NANOS = 100_000_000L

        private const val WATCH_NANOS = 250_000_000L

        fun of(
            onStop: () -> Unit,
            onRefused: () -> Unit,
        ): MainTurnLimit? {
            val looper: Looper = Looper.getMainLooper() ?: return null
            val handler = Handler(looper)
            return MainTurnLimit(
                looper.thread,
                System::nanoTime,
                { SystemClock.currentThreadTimeMillis() * 1_000_000 },
                { handler.postAtFrontOfQueue(it) },
                onStop,
                onRefused,
            )
        }
    }
}
