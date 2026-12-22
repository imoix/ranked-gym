package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PeriodTest {
    @Test
    fun boundaries() {
        assertNull(weekSlot(9, 10, 2, true))
        assertEquals(0, weekSlot(16, 10, 2, false))
        assertEquals(1, weekSlot(17, 10, 2, false))
        assertNull(weekSlot(24, 10, 2, false))
        assertEquals(0, weekSlot(24, 10, 2, true))
    }

    @Test
    fun unload() {
        val t =
            Target(
                "A",
                3,
                10,
                40.0,
                listOf(
                    SetGoal(4, 20.0, true),
                    SetGoal(10, 40.0),
                    SetGoal(8, 45.0),
                    SetGoal(6, 50.0),
                ),
            )
        val light = listOf(PlanDay("X", listOf(t, Target("B", 1, 5)))).deload().single()
        assertEquals(t.steps.take(3), light.items.first().steps)
        assertEquals(2, light.items.first().sets)
        assertEquals(1, light.items.last().sets)
        assertTrue(light.items.all { it.valid() })
    }

    @Test
    fun misses() {
        val today = LocalDate.of(2027, 1, 4)
        val old = today.minusWeeks(2)
        val cal = GymCalendar(mapOf(old to mapOf(1 to "A")))
        val done = mapOf(old to setOf("A"), today.plusDays(1) to setOf("B"))
        val hit = cal.missed(today, done).single()
        assertEquals(today.minusWeeks(1), hit.date)
        val next = cal.openDate(today, done)!!
        assertEquals(today.plusDays(2), next)
        val moved = cal.change(hit.source, next)
        assertTrue(moved.missed(today, done).isEmpty())
        assertEquals(hit.source, moved.at(next)!!.source)
        assertEquals(hit, moved.undo(hit.source).missed(today, done).single())
        assertTrue(cal.change(hit.source, null).missed(today, done).isEmpty())
    }
}
