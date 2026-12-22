package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class Motivation23PolicyTest {
    private val utc = ZoneId.of("UTC")
    private val zone = ZoneId.of("Europe/Berlin")
    private val d = LocalDate.parse("2026-06-01")
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test fun quietHoursSuppressConfiguredAndDelayedTimesIncludingMidnight() {
        val quiet = Motivation23Quiet(22*60, 7*60)
        assertTrue(quiet.includes(0))
        assertTrue(quiet.includes(22*60))
        assertFalse(quiet.includes(7*60))
        assertFalse(Motivation23Quiet(60,150).includes(150))
        assertNull(motivation23NextSlot(22*60,ms("2026-06-01T10:00:00Z"),utc,quiet))
        val slot = motivation23DailySlot(d, 21*60+50,utc)!!
        assertTrue(motivation23MayPost(slot,21*60+50,slot.atMs,utc,quiet,null,true,false))
        assertFalse(motivation23MayPost(slot,21*60+50,slot.atMs+10*60*1000,utc,quiet,null,true,false))
    }

    @Test fun retriesRevocationOldEventsAndWorkoutNeverPost() {
        val minute=12*60
        val slot=motivation23DailySlot(d,minute,utc)!!
        fun allowed(at:Long=slot.atMs,last:LocalDate?=null,granted:Boolean=true,open:Boolean=false, z:ZoneId=utc)=
            motivation23MayPost(slot,minute,at,z,null,last,granted,open)
        assertTrue(allowed())
        assertFalse(allowed(last=d))
        assertFalse(allowed(at=slot.atMs-1))
        assertFalse(allowed(at=slot.atMs+MOTIVATION_23_RECENT_MS+1))
        assertFalse(allowed(granted=false))
        assertFalse(allowed(open=true))
        assertFalse(allowed(z=zone))
        assertFalse(motivation23MayPost(slot,minute+1,slot.atMs,utc,null,null,true,false))
        assertEquals(d.plusDays(1), motivation23NextSlot(minute,slot.atMs-1,utc,null,lastConsumed=d)?.day)
    }

    @Test fun springGapIsSkippedAndAutumnOverlapDoesNotRepeat() {
        val spring = LocalDate.parse("2026-03-29")
        assertNull(motivation23DailySlot(spring,150,zone))
        val at=motivation23NextSlot(150,ms("2026-03-28T23:30:00Z"),zone,null)!!
        assertEquals(spring.plusDays(1),at.day)
        val autumn = LocalDate.parse("2026-10-25")
        val first = motivation23DailySlot(autumn,150,zone)!!
        assertEquals(ms("2026-10-25T00:30:00Z"),first.atMs)
        assertEquals(autumn.plusDays(1),motivation23NextSlot(150,first.atMs,zone,null)?.day)
    }

    @Test fun clockTimeParserRejectsInvalidOrAmbiguousInputs() {
        assertEquals(7*60+8,motivation23ParseTime("7:08"))
        assertEquals(23*60+59,motivation23ParseTime("23:59"))
        listOf("24:00","07:8","18:60","7.08"," 07:08","-2:10").forEach { assertNull(motivation23ParseTime(it)) }
    }
}
