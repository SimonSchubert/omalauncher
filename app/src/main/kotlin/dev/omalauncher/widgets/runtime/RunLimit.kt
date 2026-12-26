package dev.omalauncher.widgets.runtime

internal class RunLimit(
    size: Int,
    private val max: Int,
) {
    enum class Verdict { RUN, HELD, JUST_HELD }

    private val windows = LongArray(size)
    private val runs = IntArray(size)

    fun check(
        i: Int,
        nowMs: Long,
    ): Verdict {
        if (nowMs - windows[i] > 1000) {
            windows[i] = nowMs
            runs[i] = 0
        }
        return when {
            ++runs[i] <= max -> Verdict.RUN
            runs[i] == max + 1 -> Verdict.JUST_HELD
            else -> Verdict.HELD
        }
    }
}
