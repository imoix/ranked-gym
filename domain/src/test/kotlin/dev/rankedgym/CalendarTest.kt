package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CalendarTest {
    private val mon = LocalDate.parse("2025-12-29")
    private val titles = listOf("Push", "Pull", "Legs")
    private val cal = GymCalendar().revise(mon, mapOf(1 to "Push", 3 to "Pull", 5 to "Legs"))

    @Test
    fun nextAndHistory() {
        assertNull(cal.at(mon.minusWeeks(1)))
        assertEquals("Push", cal.next(mon, emptyMap())?.title)
        val done = mapOf(mon to setOf("Push"))
        assertEquals(mon.plusDays(2), cal.next(mon, done)?.date)
        assertEquals(mon, cal.next(mon, mapOf(mon to setOf("Other")))?.date)
        assertTrue(cal.compatible(titles))
        assertFalse(cal.compatible(listOf("A")))
    }

    @Test
    fun changeOneDate() {
        val tue = mon.plusDays(1)
        val moved = cal.change(mon, tue)
        assertNull(moved.at(mon))
        assertEquals(mon, moved.at(tue)?.source)
        assertEquals(tue, moved.next(mon, emptyMap())?.date)
        assertEquals(mon.plusWeeks(1), moved.at(mon.plusWeeks(1))?.date)
        assertEquals(cal, moved.undo(mon))
        assertTrue(runCatching { cal.change(mon, mon.plusDays(2)) }.isFailure)
        assertTrue(runCatching { moved.change(mon.plusDays(2), tue) }.isFailure)
        val skipped = cal.change(mon, null)
        assertEquals(mon.plusDays(2), skipped.next(mon, emptyMap())?.date)
        assertEquals(cal, skipped.undo(mon))
    }

    @Test
    fun revisions() {
        val jan = mon.plusDays(3)
        val revised = cal.revise(jan, mapOf(7 to "A"))
        assertEquals("Pull", revised.at(mon.plusDays(2))?.title)
        assertEquals("A", revised.next(jan, emptyMap())?.title)
        assertNull(revised.revise(jan, emptyMap()).next(jan, emptyMap()))
        assertTrue(runCatching { cal.revise(jan, mapOf(8 to "A")) }.isFailure)
    }
}
