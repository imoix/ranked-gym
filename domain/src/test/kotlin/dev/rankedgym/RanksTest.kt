package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RanksTest {
    val today = LocalDate.of(2026, 6, 13)
    val press = Work("press", today, 60.0, 10, 2, mapOf(Muscle.CHEST to 1.0, Muscle.TRICEPS to .6))

    @Test
    fun clean() {
        assertNull(Ranks.calculate(emptyList(), today).body)
        assertNull(Ranks.calculate(listOf(press), today.minusDays(1)).body)
    }

    @Test
    fun load() {
        val s = Ranks.calculate(listOf(press, press), today)
        assertEquals(1.2, s.groups.getValue(Muscle.TRICEPS).load, 0.001)
        assertEquals(2.0, s.groups.getValue(Muscle.CHEST).load, 0.001)
        assertEquals(600, s.groups.getValue(Muscle.CHEST).strength)
        assertNull(s.groups[Muscle.LATS])
        assertEquals(76, s.groups.getValue(Muscle.CHEST).recovery)
        assertEquals(
            100,
            Ranks.calculate(listOf(press), today.plusDays(3)).groups.getValue(Muscle.CHEST).recovery,
        )
    }

    @Test
    fun bounded() {
        val s = Ranks.calculate(List(90) { press.copy(kg = 0.0, reps = 100) }, today)
        assertTrue(s.body!! < 900)
        assertEquals(0, Ranks.calculate(listOf(press), today.plusYears(2)).body)
        assertEquals(
            1200,
            Ranks.calculate(listOf(press.copy(reference = 100.0)), today)
                .groups
                .getValue(Muscle.CHEST)
                .strength,
        )
    }
}
