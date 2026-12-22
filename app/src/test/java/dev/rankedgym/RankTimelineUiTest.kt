package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RankTimelineUiTest {
    private val day = LocalDate.of(2026, 12, 21)
    private val chest = Muscle.CHEST

    @Test fun selectedDayHasDailyAndWorkoutHistoryWithNoFutureOrDuplicatePoints() {
        val old = day.minusDays(20)
        val listed = listOf(old, day.plusDays(1), day.minusDays(2), old)
        val (dates, more) = rankTimelineDates(listed, day, 8)
        assertEquals((0L..7L).map { day.minusDays(it) }, dates)
        assertTrue(more)
        assertEquals(old, rankTimelineDates(listed, day, 12).first.last())
    }

    @Test fun recoveryUsesGroupAndKnownLoadWithoutTurningAssistanceIntoExternalLoad() {
        val facts = listOf(
            Work("press", day, 25.0, 10, 2, mapOf(chest to 1.0), eventId = "a"),
            Work("assist", day, 20.0, 10, 0, mapOf(chest to .5), eventId = "b", assisted = true),
            Work("other", day, 30.0, 10, null, mapOf(Muscle.BICEPS to 1.0), eventId = "c"),
        )
        val sets = rankRecoverySets(facts, chest)
        assertEquals(listOf("a", "b"), sets.map { it.eventId })
        assertEquals(25.0, sets.first().kg!!, .0)
        assertNull(sets.last().kg)
        assertEquals(2, Recovery13.estimate(sets, day)!!.factors.weeklyWorkingSets)
        assertNull(Recovery13.estimate(emptyList(), day))
        assertEquals(100, Recovery13.estimate(sets, day.plusDays(7))!!.score)
    }

    @Test fun renderUsesSameSelectedScoresAndKeepsUnratedDistinctFromZero() {
        val score = Grade(0, 0, 0, 0, 0, 100, 0, .5)
        val recovery = Recovery13.estimate(listOf(RecoverySet13("a", day, 1.0)), day)!!
        val stats = Scores(mapOf(chest to score), 0)
        val snapshot = RankUiSnapshot(stats, listOf(day to stats), false, mapOf(chest to recovery),
            emptyMap(), emptyMap(), null, day, 1)
        val timeline = RankUiTimeline(day, day, snapshot, {}, {})
        val render = timeline.paint(0, chest)
        assertSame(timeline.scores.groups, render.scores)
        assertSame(snapshot.recovery, render.recovery)
        assertNotEquals(rankTint(null), rankTint(0))
        assertNull(parseRankDate("2026-02-31"))
        assertEquals(day, parseRankDate(" 2026-12-21 "))
    }
}
