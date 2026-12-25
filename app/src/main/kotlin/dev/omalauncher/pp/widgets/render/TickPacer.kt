package dev.omalauncher.pp.widgets.render

internal class TickPacer(
    private var due: Long,
) {
    fun restart(now: Long) {
        due = now
    }

    fun ticks(
        now: Long,
        tick: Long,
    ): Boolean {
        val mostEarly = tick / 4
        if (due - now > tick + mostEarly) due = now
        if (now < due - mostEarly) return false
        due = if (now - due > tick) now + tick else due + tick
        return true
    }
}
