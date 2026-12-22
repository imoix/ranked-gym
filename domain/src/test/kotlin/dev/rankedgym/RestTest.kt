package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class RestTest {
    @Test
    fun types() {
        assertEquals(12, SetKind.entries.size)
        assertFalse(SetKind.WARMUP.strength)
        assertFalse(SetKind.HOLD.strength)
        val day = java.time.LocalDate.now()
        val lift = Work("x", day, 10.0, 10, null, mapOf(Muscle.BICEPS to 1.0))
        val result =
            Ranks.calculate(
                listOf(lift.copy(date = day.minusDays(60)), lift.copy(strengthEligible = false)),
                day,
            )
        assertEquals(0, result.groups.getValue(Muscle.BICEPS).strength)
    }

    @Test
    fun repeatOrder() {
        val plan = listOf("A", "B", "A", "C")
        assertEquals(listOf(1, 2, 3), JournalRules.remaining(plan, listOf("A", "extra")))
        assertEquals(listOf(2, 3), JournalRules.remaining(plan, listOf("B", "A")))
        assertTrue(JournalRules.remaining(plan, plan).isEmpty())
    }

    @Test
    fun journalRules() {
        assertEquals(97L, JournalRules.elapsed(2000L, 99999L))
        assertNull(JournalRules.elapsed(5000, 4000))
        assertTrue(JournalRules.valid(null, null))
        assertTrue(JournalRules.valid(5, null))
        assertTrue(JournalRules.valid(null, 10))
        assertFalse(JournalRules.valid(2, 8))
        assertFalse(JournalRules.valid(null, 0))
        assertFalse(JournalRules.valid(null, 11))
    }

    @Test
    fun controls() {
        val start = 1_000_000L
        assertEquals(90, Rest.remaining(start + 90000, start))
        assertEquals(1, Rest.remaining(start + 1, start))
        assertEquals(0, Rest.remaining(start - 5000, start))
        assertEquals(0L, Rest.shift(start + 5000, -15, start))
        assertEquals(start + 105000, Rest.shift(start + 90000, 15, start))
        assertFalse(Rest.matches("A", start, "B", start))
        assertFalse(Rest.matches("A", start, "A", start + 1))
        assertTrue(Rest.matches("A", start, "A", start))
        assertFalse(Rest.matches("A", 0, "A", 0))
    }
}
