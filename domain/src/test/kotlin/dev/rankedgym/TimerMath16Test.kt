package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TimerMath16Test {
    private val start = TimerNow16(100_000L, 30_000L, 2)
    private val timer = Countdown16.running("s", "old", TimerMode16.REST, 30_000L, start)

    @Test fun restoredCountdownIgnoresWallClockChangesOnSameBoot() {
        val changedWall = TimerNow16(500_000L, 38_250L, 2)
        assertEquals(21_750L, timer.remaining(changedWall))
        assertEquals(521_750L, timer.wallForDisplay(changedWall))
        assertFalse(timer.due(changedWall, "s", "old"))
        assertTrue(timer.due(changedWall.copy(elapsedMs = 60_000L), "s", "old"))
    }

    @Test fun pauseAdjustResumeDoesNotResurrectOldAlarm() {
        val later = start.copy(elapsedMs = 37_000L)
        val paused = timer.pause("paused", later)!!
        assertEquals(23_000L, paused.remaining(later.copy(elapsedMs = 100_000L)))
        assertFalse(paused.due(later.copy(elapsedMs = 100_000L), "s", "paused"))
        val moved = paused.shift("adjusted", 15, later)!!
        val resumed = moved.resume("resumed", later)!!
        assertEquals(38_000L, resumed.remaining(later))
        val due = later.copy(elapsedMs = 75_000L)
        assertFalse(resumed.due(due, "s", "old"))
        assertFalse(resumed.due(due, "other", "resumed"))
        assertTrue(resumed.due(due, "s", "resumed"))
    }

    @Test fun skipUnderflowAndRebootDoNotRingAndCapsAreBounded() {
        val nearEnd = start.copy(elapsedMs = 50_000L)
        assertNull(timer.shift("minus", -15, nearEnd))
        assertFalse(timer.due(start.copy(elapsedMs = 70_000L, boot = 3), "s", "old"))
        assertEquals(0L, timer.remaining(start.copy(boot = 3)))
        assertEquals(Countdown16.MAX_MS, Countdown16.running("s", "long", TimerMode16.INTERVAL,
            Long.MAX_VALUE, start).remaining(start))
    }

    @Test fun measuredBreakIncludesEverythingAndUsesMonotonicClockAfterProcessRecreation() {
        val anchor = BreakAnchor16("s", "set", 100_000L, 30_000L, 2)
        assertEquals(12L, anchor.seconds("s", "set", 100_000L, TimerNow16(50_000L, 42_000L, 2)))
        assertNull(anchor.seconds("s", "other", 100_000L, start))
        assertNull(anchor.seconds("s", "set", 100_000L, TimerNow16(90_000L, 50_000L, 3)))
        assertEquals(13L, anchor.seconds("s", "set", 100_000L, TimerNow16(113_900L, 50_000L, 3)))
    }
}

