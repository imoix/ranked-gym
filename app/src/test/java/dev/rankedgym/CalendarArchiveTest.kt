package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CalendarArchiveTest {
    @Test
    fun earlyStartAndHistoryEdits() {
        val today = LocalDate.parse("2026-12-20")
        val cal = GymCalendar().revise(today, mapOf(1 to "Push"))
        val view = CalendarView(cal, today, split, emptyMap())
        val next = view.next!!
        assertTrue(view.free(today))
        val early = cal.change(next.source, today)
        val t = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val session = Session(title = "Push", started = t, ended = t + 5000)
        fun nextDate(row: Session): LocalDate? {
            val done = State(listOf(row), emptyList(), emptyList()).finishedDays()
            return CalendarView(early, today, split, done).next?.date
        }
        assertEquals(today.plusDays(8), nextDate(session))
        assertEquals(today, nextDate(session.copy(deletedAt = t)))
        assertEquals(today, nextDate(session.copy(ended = null)))
        assertEquals(today, nextDate(session.copy(title = "Pull")))
        assertEquals(today, nextDate(session.copy(started = t - 86400000)))
        assertNull(CalendarView(early, today, listOf("Upper"), emptyMap()).next)
    }

    @Test
    fun restore() {
        val d = LocalDate.parse("2028-02-28")
        val c =
            GymCalendar()
                .revise(d, mapOf(1 to "Push", 5 to "Legs"))
                .change(d, d.plusDays(1))
                .change(d.plusDays(4), null)
        val a = Archive(settings = mapOf("schedule" to c.encodeCalendar()))
        assertEquals(
            c,
            decodeCalendar(ArchiveCodec.decode(ArchiveCodec.encode(a)).settings["schedule"]),
        )
        assertEquals(GymCalendar(), decodeCalendar(null))
        assertTrue(
            runCatching { Archive(settings = mapOf("schedule" to "{}")).validate() }.isFailure
        )
    }
}
