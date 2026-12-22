package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Motivation23ScheduleTest {
    private val monday = LocalDate.parse("2026-06-01")
    private val tuesday = monday.plusDays(1)
    private val old = GymCalendar(weeks = mapOf(monday to mapOf(1 to "A")))
    private fun available(calendar: GymCalendar, day: LocalDate, rows: List<Session> = emptyList()) =
        motivation23HasAppointment(day,null,calendar,listOf("A"),rows)

    @Test fun canceledMovedAndCompletedAppointmentsDoNotPostOnOriginalDay() {
        assertTrue(available(old,monday))
        assertFalse(available(old,tuesday))
        assertFalse(available(old.change(monday,null),monday))
        val moved = old.change(monday,tuesday)
        assertFalse(available(moved,monday))
        assertTrue(available(moved,tuesday))
        val start = Instant.parse("2026-06-02T10:00:00Z").toEpochMilli()
        val done = Session(id="qa-only",title="A",started=start,ended=start+1000,diaryZone="UTC")
        assertFalse(available(moved,tuesday,listOf(done)))
        assertTrue(available(moved,tuesday,listOf(done.copy(deletedAt=start+2000))))
    }

    @Test fun replacedIncompatibleLegacyScheduleAndEmptyScheduleStaySilent() {
        assertFalse(motivation23HasAppointment(monday,null,old,listOf("B"),emptyList()))
        assertFalse(available(GymCalendar(),monday))
    }

    @Test fun anAlarmIdentityCannotBeRecreatedFromInvalidStoredData() {
        val good = Motivation23Ticket(Motivation23Slot(monday,123456L),"51401574-c1e4-491e-8a33-8096195540f2")
        assertEquals(good,Motivation23Ticket.parse(good.wire()))
        assertNull(Motivation23Ticket.parse("2026-06-01@123456@invalid-token"))
        assertNull(Motivation23Ticket.parse("2026-06-01@123456@51401574-c1e4-491e-8a33-8096195540f2@dupe"))
    }
}
