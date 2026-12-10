package com.pingmee.app.ui.data

internal data class FocusClock(val boot: String?, val elapsedMs: Long, val wallMs: Long)
internal data class FocusRun(
    val id: String, val category: String, val durationMs: Long, val remainingMs: Long,
    val anchorBoot: String?, val anchorElapsedMs: Long?, val deadlineMs: Long?
) {
    val running: Boolean get() = deadlineMs != null
    private fun sameBoot(clock: FocusClock): Boolean =
        anchorBoot != null && anchorBoot == clock.boot &&
            anchorElapsedMs != null && clock.elapsedMs >= anchorElapsedMs

    fun remaining(clock: FocusClock): Long =
        if (running && sameBoot(clock)) {
            (remainingMs - (clock.elapsedMs - requireNotNull(anchorElapsedMs))).coerceAtLeast(0)
        } else remainingMs

    fun pause(clock: FocusClock) =
        copy(remainingMs = remaining(clock), anchorBoot = null, anchorElapsedMs = null, deadlineMs = null)

    fun resume(clock: FocusClock): FocusRun {
        require(clock.boot != null)
        return copy(anchorBoot = clock.boot, anchorElapsedMs = clock.elapsedMs, deadlineMs = clock.wallMs + remainingMs)
    }

    fun shouldPauseAfterBoot(clock: FocusClock) = running && !sameBoot(clock)
}

internal data class FocusResult(val id: String, val category: String, val durationMs: Long, val finishedAt: Long)
internal data class FocusSessionState(val active: FocusRun?, val history: List<FocusResult>) {
    fun advance(clock: FocusClock): FocusSessionState {
        val run = active?.takeIf { it.running } ?: return this
        // Wall time is only for history display, never for deciding when a session ended.
        if (run.shouldPauseAfterBoot(clock)) return copy(active = run.pause(clock))
        if (run.remaining(clock) > 0L) return this
        val overdue = (clock.elapsedMs - requireNotNull(run.anchorElapsedMs)) - run.remainingMs
        val finished = FocusResult(run.id, run.category, run.durationMs, (clock.wallMs - overdue).coerceAtLeast(0))
        return copy(active = null, history = if (history.any { it.id == run.id }) history else history + finished)
    }

    companion object {
        const val MAX_MINUTES = 1440
    }
}
