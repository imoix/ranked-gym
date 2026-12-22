package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class LoadTest {
    @Test
    fun symmetric() {
        val rack = Rack(20.0, mapOf(20.0 to 2, 2.5 to 1))
        val load = rack.options(105.0).first()
        assertEquals(42.5, load.side.sum(), 0.0)
        assertEquals(105.0, load.total, 0.0)
        assertEquals(105.0, rack.options(180.0).single().total, 0.0)
        assertEquals(20.0, Rack(20.0, emptyMap()).options(90.0).single().total, 0.0)
    }

    @Test
    fun limited() {
        val rack = Rack(15.0, mapOf(15.0 to 1, 10.0 to 2))
        assertEquals(listOf(10.0, 10.0), rack.options(55.0).single().side)
        assertEquals(listOf(45.0, 55.0), rack.options(50.0).map { it.total })
        assertEquals(15.0, rack.options(5.0).single().total, 0.0)
        assertEquals(listOf(40.0, 60.0, 80.0), Rack().warmups(100.0, listOf(40, 60, 80)))
    }

    @Test
    fun progress() {
        val t =
            Target(
                "A",
                2,
                8,
                70.0,
                listOf(SetGoal(10, 20.0, true), SetGoal(8, 70.0), SetGoal(5, 80.0)),
            )
        assertTrue(t.valid())
        assertEquals(0, t.nextIndex(0, 0))
        assertEquals(1, t.nextIndex(1, 0))
        assertEquals(2, t.nextIndex(0, 1))
        assertEquals(3, t.nextIndex(1, 2))
        assertTrue(t.replaceWith("B").steps.all { it.kg == null })
        assertFalse(t.copy(steps = t.steps.reversed()).valid())
    }
}
