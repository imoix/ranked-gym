package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class MetricsTest {
    @Test
    fun epley() {
        assertEquals(80.0, Metrics.maxKg(60.0, 10)!!, 0.001)
        assertEquals(100.0, Metrics.maxKg(100.0, 1)!!, 0.001)
        assertEquals(140.0, Metrics.maxKg(100.0, 12)!!, 0.001)
        assertNull(Metrics.maxKg(80.0, 13))
        assertNull(Metrics.maxKg(0.0, 8))
    }

    @Test
    fun thresholds() {
        assertNull(Metrics.rank(null))
        assertEquals(Triple(0, 1, 0), Metrics.rank(0))
        assertEquals(Triple(0, 1, 99), Metrics.rank(99))
        assertEquals(Triple(0, 2, 0), Metrics.rank(100))
        assertEquals(Triple(0, 3, 99), Metrics.rank(299))
        assertEquals(Triple(1, 1, 0), Metrics.rank(300))
        assertEquals(Triple(6, 3, 100), Metrics.rank(2099))
    }

    @Test
    fun cumulative() {
        assertEquals(
            listOf(0, 1, 7, 9, 25, 28, 115, 119),
            listOf(14, 15, 21, 22, 30, 31, 60, 61).map(Metrics::penalty),
        )
        assertEquals(1099, Metrics.score(1500, 1500, 1500, 1500, 1100, 15))
        assertEquals(0, Metrics.score(0, 0, 0, 0, 100, 40))
    }

    @Test
    fun weights() {
        assertEquals(100, Metrics.strength(mapOf("bench" to 100)))
        assertEquals(85, Metrics.strength(mapOf("bench" to 100, "press" to 60)))
        assertEquals(
            72,
            Metrics.strength(mapOf("bench" to 100, "press" to 60, "fly" to 20, "other" to 10)),
        )
    }

    @Test
    fun note() {
        val p = Metrics.parse("12.05.2026\nЖим лёжа\n70х10\n82,5 кг × 8\nRow 10x8\n20*0")
        assertEquals(3, p.sets.size)
        assertEquals(2, p.skipped.size)
        assertEquals(82.5, p.sets[1].lift.kg, 0.0)
        assertEquals("Row", p.sets.last().name)
    }

    @Test
    fun anatomy() {
        assertEquals(Muscle.HAMS, Muscle.forMesh("Long head of left biceps femoris"))
        assertEquals(Muscle.CHEST, Muscle.forMesh("Clavicular part of left pectoralis major"))
        assertNull(Muscle.forMesh("Atlas"))
    }
}
