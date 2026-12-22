package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class StatsSpan22Test {
    private fun day(value: String) = LocalDate.parse(value)

    @Test fun inclusivePeriodsAcrossLeapAndNewYear() {
        val anchor = day("2024-03-03")
        val seven = StatsPreset22.LAST_7.span22(anchor)
        assertEquals(day("2024-02-26"), seven.from)
        assertTrue(day("2024-02-29") in seven)
        assertTrue(anchor in seven)
        assertFalse(day("2024-02-25") in seven)
        assertFalse(day("2024-03-04") in seven)
        assertEquals(day("2024-12-03"), StatsPreset22.LAST_30.span22(day("2025-01-01")).from)
        assertEquals(day("2024-02-29"), StatsSpan22.month(day("2024-02-01")).through)
        assertEquals(day("2024-12-30"), StatsSpan22.week(day("2025-01-01")).from)
        assertEquals(day("2024-01-01"), StatsSpan22.year(anchor).from)
        assertTrue(day("2024-02-29") in StatsPreset22.LAST_YEAR.span22(day("2025-02-27")))
        assertThrows(IllegalArgumentException::class.java) { StatsSpan22.custom(anchor, anchor.minusDays(1)) }
    }

    @Test fun recordedZoneDoesNotShiftWithDeviceTravel() {
        val t = Instant.parse("2025-01-01T00:30:00Z").toEpochMilli()
        val result = statsSessionDay22(t, "America/Los_Angeles", ZoneId.of("Asia/Tokyo"))
        assertEquals(day("2024-12-31"), result.date)
        assertFalse(result.usedLegacyZone)
        val legacy = statsSessionDay22(t, null, ZoneId.of("Asia/Tokyo"))
        assertEquals(day("2025-01-01"), legacy.date)
        assertTrue(legacy.usedLegacyZone)
    }
}
