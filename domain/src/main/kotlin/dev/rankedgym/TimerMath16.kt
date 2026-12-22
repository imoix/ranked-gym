package dev.rankedgym

enum class TimerMode16 { REST, INTERVAL }

data class TimerNow16(val wallMs: Long, val elapsedMs: Long, val boot: Int)

data class Countdown16(
    val session: String, val token: String, val mode: TimerMode16,
    val deadlineElapsedMs: Long, val originElapsedMs: Long, val boot: Int, val pausedMs: Long,
) {
    companion object {
        const val MAX_MS = 4 * 60 * 60 * 1000L

        fun running(session: String, token: String, mode: TimerMode16, durationMs: Long, at: TimerNow16): Countdown16 =
            Countdown16(session, token, mode, at.elapsedMs + durationMs.coerceIn(0L, MAX_MS),
                at.elapsedMs, at.boot, 0L)
    }

    fun sameBoot(at: TimerNow16): Boolean =
        (boot < 0 || at.boot < 0 || boot == at.boot) && at.elapsedMs >= originElapsedMs

    fun remaining(at: TimerNow16): Long = if (pausedMs > 0) pausedMs
        else if (!sameBoot(at)) 0 else (deadlineElapsedMs - at.elapsedMs).coerceAtLeast(0)

    fun wallForDisplay(at: TimerNow16): Long = if (pausedMs == 0L) at.wallMs + remaining(at) else 0

    fun due(at: TimerNow16, session: String, token: String): Boolean =
        this.session == session && this.token == token && deadlineElapsedMs > 0L && pausedMs == 0L &&
            sameBoot(at) && at.elapsedMs >= deadlineElapsedMs

    fun pause(token: String, at: TimerNow16): Countdown16? = remaining(at).takeIf { it > 0L }
        ?.let { copy(token = token, deadlineElapsedMs = 0L, pausedMs = it) }

    fun resume(token: String, at: TimerNow16): Countdown16? = pausedMs.takeIf { it > 0L }
        ?.let { running(session, token, mode, it, at) }

    fun shift(token: String, seconds: Int, at: TimerNow16): Countdown16? {
        val old = remaining(at)
        if (old == 0L) return null
        return (old + seconds.coerceIn(-3600, 3600) * 1000L).coerceIn(0L, MAX_MS).takeIf { it > 0L }
            ?.let {
                if (pausedMs > 0L) copy(token = token, pausedMs = it)
                else running(session, token, mode, it, at)
            }
    }
}

data class BreakAnchor16(
    val session: String, val effortId: String, val recordedWallMs: Long, val elapsedMs: Long, val boot: Int,
) {
    fun seconds(session: String, id: String, recorded: Long, at: TimerNow16): Long? {
        if (session != this.session || id != effortId || recorded != recordedWallMs) return null
        return if ((boot < 0 || at.boot < 0 || boot == at.boot) && at.elapsedMs >= elapsedMs)
            JournalRules.elapsed(elapsedMs, at.elapsedMs)
        else JournalRules.elapsed(recordedWallMs, at.wallMs)
    }
}

