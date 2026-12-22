package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class ProgramTest {
    @Test
    fun ordering() {
        val source = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), source.moved(0, 2))
        assertEquals("a", source.first())
        assertEquals(source, source.moved(1, -1))
        assertEquals("Push 3", freshTitle("Push", listOf("Push", "Push 2")))
    }

    @Test
    fun limits() {
        val t = Target("X", 1, 200, 0.0)
        assertTrue(t.valid())
        assertFalse(t.copy(kg = Double.NaN).valid())
        assertFalse(t.copy(sets = 21).valid())
        assertFalse(t.copy(reps = 0).valid())
        assertNull(t.replaceWith("Y").kg)
    }
}
