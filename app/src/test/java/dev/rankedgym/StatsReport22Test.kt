package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class StatsReport22Test {
    private val utc = ZoneId.of("UTC")
    private val feb29 = LocalDate.parse("2024-02-29")
    private val feb28 = feb29.minusDays(1)
    private val month = StatsSpan22.month(feb29)

    private fun epoch(date: String) = Instant.parse(date).toEpochMilli()

    private fun workout(id: String, start: String, zone: String?, name: String = "Title-$id"): Session {
        val at = epoch(start)
        return Session(id, name, at, at + 900_000L, note = "never-export-note-$id", diaryZone = zone)
    }

    private fun effort(id: String, parent: String, reps: Int = 5) =
        Effort(id, parent, "synthetic exercise", Muscle.CHEST, 20.0, reps,
            recorded = epoch("2024-02-29T00:00:00Z"), movementId = null)

    @Test fun exactFinishedDiaryTotalsAndDiaryZonePrecedenceForLeapMonth() {
        val a = workout("private-uuid-a", "2024-02-29T01:00:00Z", "America/New_York")
        // Tokyo places this UTC February 28 session on February 29.
        val b = workout("private-uuid-b", "2024-02-28T16:00:00Z", "Asia/Tokyo")
        val legacyKnown = workout("migrated", "2024-02-29T02:00:00Z", null)
        val legacyInferred = workout("just-finished", "2024-02-29T11:00:00Z", null)
        val trash = workout("trashed", "2024-02-29T03:00:00Z", "UTC").copy(deletedAt = a.ended)
        val active = workout("draft", "2024-02-29T04:00:00Z", "UTC").copy(ended = null)
        val out = workout("out", "2024-02-29T22:00:00Z", "Asia/Tokyo")
        val staged = effort("staged", a.id).withStructure16(null, ComplexWorkoutSet16(
            ComplexKind16.DROP_SET, listOf(StrengthStage16("one", 20.0, StageMass16.KG, 4),
                StrengthStage16("two", 10.0, StageMass16.KG, 6)),
        ))
        val hold = effort("hold", a.id).withLoad15(TypedLoad15(LoadKind15.HOLD, seconds = 35))
        val distance = effort("distance", b.id).withLoad15(TypedLoad15(LoadKind15.DISTANCE,
            distance = .25, distanceUnit = DistanceUnit15.KM))
        val recoveredZone = effort("migrated-set", legacyKnown.id, reps = 8).copy(rankZone = "America/New_York")
        val all = State(listOf(a, b, legacyKnown, legacyInferred, trash, active, out), listOf(staged, hold,
            distance, effort("regular", b.id, reps = 7), recoveredZone, effort("warmup", a.id).copy(warmup = true),
            effort("other-warmup", b.id).copy(kind = SetKind.WARMUP), effort("bad", b.id).copy(typedLoadJson = "{}"),
            effort("trash", trash.id), effort("active", active.id), effort("outside", out.id)), emptyList())
        val report = buildStatsReport22(all, emptyList(), StatsReportPeriod22.MONTH, month, utc, true, StatsReportFilter22())
        assertEquals(listOf(feb28, feb29), report.diary.map { it.day })
        assertEquals(listOf(2, 2), report.diary.map { it.workouts })
        assertEquals(listOf(3, 2), report.diary.map { it.sets })
        assertEquals(listOf(18L, 7L), report.diary.map { it.reps })
        assertEquals(35L, report.diary.first().seconds)
        assertNull(report.diary.last().seconds)
        assertEquals(250.0, requireNotNull(report.diary.last().metres), 0.0)
        assertNull(report.diary.first().metres)
        assertEquals(StatsDiaryReportRow22(month.from!!, 4, 5, 25, 35, 250.0), report.total)
        assertTrue(report.usesLegacyDate)
        assertEquals(listOf(false, true), report.diary.map { it.legacyDate })
        assertEquals("UTC", report.legacyZoneName)
        assertTrue(report.diary.all { it.names.isEmpty() })
        val html = statsReportHtml22(report)
        assertTrue(html.contains("Feb 28, 2024"))
        assertTrue(html.contains("Feb 29, 2024 (fallback zone)"))
        assertTrue(html.contains("<li>Work sets: 5</li>"))
        assertTrue(html.contains("<li>Recorded repetitions: 25</li>"))
        assertFalse(html.contains("private-uuid"))
        assertFalse(html.contains("never-export-note"))
        assertFalse(html.contains("Mar 1, 2024"))
        assertEquals("text/html", statsReportFile22(report).mimeType)
        assertEquals(html, statsReportFile22(report).bytes.toString(Charsets.UTF_8))
    }

    @Test fun defaultsAndOptInDoNotLeakNotesFoodLabelsOrIdentifiers() {
        val long = "x".repeat(5300) + "<img src='https://not-a-resource.invalid'>&\""
        val session = workout("opaque-private-key", "2024-02-29T10:00:00Z", "UTC", long)
        val e = effort("opaque-effort-key", session.id).copy(name = "Private <exercise>", note = "raw effort note")
        val measure = BodyMeasurement14("body-id", "WEIGHT", null, feb29.toString(), 63.75,
            "KG", "MANUAL", "MANUAL", 1, 1L)
        val food = Entry("meal-id", feb29.toString(), "hidden-meal-name", kcal = 122, protein = 9.0, water = 330)
        val state = State(listOf(session), listOf(e), listOf(food), bodyMeasurements = listOf(measure))
        val default = StatsReportFilter22(training = StatsReportTraining22.LOAD)
        val initial = buildStatsReport22(state, emptyList(), StatsReportPeriod22.MONTH, month, utc, true, default)
        val hidden = statsReportHtml22(initial)
        for (forbidden in listOf("opaque", "Private", "hidden", "raw effort", "body-id", "meal-id", "63.75", "Nutrition"))
            assertFalse(forbidden, hidden.contains(forbidden))
        assertTrue(hidden.contains("Repetitions · Series"))
        val chosen = buildStatsReport22(state, emptyList(), StatsReportPeriod22.MONTH, month, utc, true,
            default.copy(names = true, body = true, nutrition = true))
        val withNames = statsReportHtml22(chosen)
        assertTrue(withNames.contains(reportEscape22(long)))
        assertTrue(withNames.contains("Private &lt;exercise&gt;"))
        assertTrue(withNames.contains("63.75"))
        assertTrue(withNames.contains(">122<"))
        assertTrue(withNames.contains(">330<"))
        assertTrue(withNames.contains("overflow-wrap:anywhere"))
        assertTrue(withNames.contains("default-src 'none'"))
        for (forbidden in listOf("opaque-private-key", "opaque-effort-key", "hidden-meal-name", "raw effort note",
            "never-export-note", "body-id", "meal-id", "<img", "<script", "<a ", "<form", "</th scope="))
            assertFalse(forbidden, withNames.contains(forbidden))
    }

    @Test fun projectionPreservesPartialUnknownAndSingleObservationRatherThanInventingTrend() {
        val source = StatsSource22(StatsSourceKind22.SUPPLEMENT, "supplement-private-id", feb29,
            "Private supplier", "Private label", "private notes", "private notes")
        val first = StatsPoint22("first-private-id", feb28, 12.0, true, listOf(source.copy(day = feb28)))
        val last = StatsPoint22("last-private-id", feb29, null, true, listOf(source))
        val track = StatsTrack22("source-private-track", StatsMetric22.NUTRITION, StatsUnit22.KCAL,
            "Энергия", "Energy", listOf(first, last))
        val filter = StatsReportFilter22(diary = false, nutrition = true)
        val charts = statsReportCharts22(listOf(track), month, filter, true)
        assertEquals(1, charts.size)
        val points = charts.single().points
        val plot = statsReportPlot22(points, month)!!
        assertEquals(1, plot.dots.size)
        assertTrue(plot.dots.single().partial)
        assertEquals("12 · partial", statsReportValue22(points.first(), true))
        assertEquals("Not recorded", statsReportValue22(points.last(), true))
        val report = StatsReport22(StatsReportPeriod22.MONTH, month, true, filter, emptyList(), charts, false, null)
        val html = statsReportHtml22(report)
        assertEquals(1, "<circle ".toRegex().findAll(html).count())
        assertTrue(html.contains("class=\"partial\"/>"))
        assertFalse(html.contains("private"))
        assertFalse(html.contains("<polyline"))
    }

    @Test fun localePeriodPickerAndEmptyReport() {
        assertEquals(LocalDate.parse("2024-02-26"), StatsReportPeriod22.WEEK.resolve(feb29, "", "")?.from)
        assertEquals(LocalDate.parse("2024-03-03"), StatsReportPeriod22.WEEK.resolve(feb29, "", "")?.through)
        assertEquals(feb29, StatsReportPeriod22.MONTH.resolve(feb29, "", "")?.through)
        assertEquals(LocalDate.parse("2024-12-31"), StatsReportPeriod22.YEAR.resolve(feb29, "", "")?.through)
        assertEquals(StatsSpan22(feb29, feb29), StatsReportPeriod22.CUSTOM.resolve(feb29, "2024-02-29", "2024-02-29"))
        assertNull(StatsReportPeriod22.CUSTOM.resolve(feb29, "2023-02-29", "2024-02-29"))
        assertNull(StatsReportPeriod22.CUSTOM.resolve(feb29, "2024-03-01", "2024-02-29"))
        assertNull(StatsReportPeriod22.CUSTOM.resolve(feb29, "2020-01-01", "2025-01-01"))
        val empty = buildStatsReport22(State(emptyList(), emptyList(), emptyList()), emptyList(), StatsReportPeriod22.MONTH,
            month, utc, false, StatsReportFilter22())
        assertTrue(statsReportHtml22(empty).contains("Для этой выборки нет записанных данных."))
        assertTrue(statsReportHtml22(empty).contains("<html lang=\"ru\">"))
        assertFalse(statsReportHtml22(empty).contains("<svg"))
    }
}
