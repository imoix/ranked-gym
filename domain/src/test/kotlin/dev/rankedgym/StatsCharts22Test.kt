package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class StatsCharts22Test {
    private val d = LocalDate.of(2024, 2, 28)
    private fun p(day: LocalDate, id: String, value: Double?, partial: Boolean = false) =
        StatsPoint22(id, day, value, partial, listOf(StatsSource22(StatsSourceKind22.MEAL_PORTION, id, day, id, id)))
    private fun track(points: List<StatsPoint22>) = StatsTrack22("a", StatsMetric22.NUTRITION, StatsUnit22.G, "A", "A", points)

    @Test fun chartsDoNotInventUnknownValuesOrConnectUnobservedDates() {
        val points = listOf(p(d, "a", 0.0), p(d.plusDays(1), "b", null),
            p(d.plusDays(2), "c", 2.0), p(d.plusDays(3), "d", 4.0),
            p(d.plusDays(4), "e", 3.0, partial = true))
        val data = statsPlot22(track(points), StatsSpan22.custom(d, d.plusDays(4)))!!
        assertEquals(listOf("a", "c", "d", "e"), data.marks.map { it.point.id })
        assertEquals(listOf(0f,.5f,.75f,1f), data.marks.map { it.x })
        assertEquals(listOf("c" to "d"), data.segments.map { (a,b) -> a.point.id to b.point.id })
        assertNull(statsPlot22(track(listOf(p(d, "u", null))), StatsSpan22(null,null)))
        assertNull(statsPlot22(track(emptyList()), StatsSpan22(null,null)))
    }

    @Test fun onePointAndRepeatedDaysDoNotTurnIntoTrend() {
        val single = statsPlot22(track(listOf(p(d, "only", 0.0))), StatsSpan22.custom(d,d))!!
        assertEquals(.5f, single.marks.single().x, 0f)
        assertTrue(single.segments.isEmpty())
        val duplicateDay = statsPlot22(track(listOf(p(d, "a", 3.0), p(d, "b", 4.0), p(d.plusDays(1), "c", 3.0))),
            StatsSpan22(null,null))!!
        assertTrue(duplicateDay.segments.isEmpty())
        assertEquals(3, duplicateDay.marks.size)
    }

    @Test fun historicalCompatibleEvidenceSeedsPrAndTiesNeverMakeARecord() {
        val rows = listOf(
            StatsOrderedResult22(p(d, "old", 50.0), 10),
            StatsOrderedResult22(p(d.plusDays(1), "lower", 25.0), 11),
            StatsOrderedResult22(p(d.plusDays(2), "tie", 50.0), 12),
            StatsOrderedResult22(p(d.plusDays(2), "unconfirmed", 500.0, partial = true), 12),
            StatsOrderedResult22(p(d.plusDays(3), "new", 50.5), 13),
            StatsOrderedResult22(p(d.plusDays(4), "future", 51.0), 14),
        ).reversed()
        val selected = StatsSpan22.custom(d.plusDays(1), d.plusDays(3))
        assertEquals(listOf("new"), statsRecordHighs22(rows, selected).map { it.id })
    }
}