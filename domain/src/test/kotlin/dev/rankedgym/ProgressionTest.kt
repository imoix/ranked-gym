package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class ProgressionTest {
    @Test
    fun fraction() {
        val rows = listOf(row(100.0, 10), row(180.0, 13), row(200.0, 1, SetKind.WARMUP))
        val basis = reference(rows)!!
        assertEquals(100.0, basis.kg, 0.0)
        assertEquals(100.0, percentLoad(basis, 75, 2.5, Rack())!!, 0.0)
        assertEquals(92.5, percentLoad(basis, 70, 2.5, null)!!, 0.0)
        assertNull(percentLoad(basis, 10, 2.5, Rack()))
        assertNull(reference(listOf(row(100.0, 13))))
        val next = percentage(target, basis, 70, 2.5, Rack()).target!!
        assertEquals(92.5, next.kg)
        assertNull(percentage(next, basis, 70, 2.5, Rack()).target)
    }

    @Test
    fun weekly() {
        assertEquals(null, cycleIndex(99, 100, 3))
        assertEquals(0, cycleIndex(106, 100, 3))
        assertEquals(1, cycleIndex(107, 100, 3))
        assertEquals(0, cycleIndex(121, 100, 3))
    }

    @Test
    fun effort() {
        val high = row(60.0).copy(rir = 4)
        val hard = row(60.0).copy(rpe = 9)
        val rows = listOf(high, hard)
        val next = regulate(target, rows, 2, 2.5, Rack()).target!!
        assertEquals(57.5, next.kg)
        assertNull(regulate(next, rows, 2, 2.5, Rack()).target)
        assertEquals(Block.RATING, regulate(target, listOf(high, row(60.0)), 2, 2.5, null).reason)
        assertEquals(Block.HOLD, regulate(target, rows, 1, 2.5, null).reason)
        assertEquals(Block.LOAD, regulate(target, rows, 2, 1.0, Rack()).reason)
        assertEquals(62.5, regulate(target, listOf(high, high), 2, 2.5, null).target!!.kg)
        assertEquals(
            57.5,
            regulate(target, listOf(high, high.copy(reps = 7)), 2, 2.5, null).target!!.kg,
        )
        assertEquals(5, high.copy(rir = null, rpe = 1).reserve())
    }

    @Test
    fun growRepsThenLoad() {
        val rows = listOf(row(60.0, 9), row(60.0, 10))
        val up = propose(target, rows, 2.5, Rack(pairs = emptyMap()), 8..10).target!!
        assertEquals(target.copy(reps = 10), up)
        assertNull(propose(up, rows, 2.5, Rack(), 8..10).target)
        val complete = List(2) { row(60.0, 10) }
        assertEquals(target.copy(kg = 62.5), propose(up, complete, 2.5, Rack(), 8..10).target)
        assertEquals(Block.LOAD, propose(up, complete, 1.0, Rack(), 8..10).reason)
    }

    @Test
    fun mixedWeightsAndWarmup() {
        val warm = SetGoal(5, 20.0, true)
        val t = target.copy(steps = listOf(warm, SetGoal(8, 60.0), SetGoal(8, 55.0)))
        val rows = listOf(row(60.0, 8), row(55.0, 12))
        val result = propose(t, rows, 2.5, range = 8..12).target!!
        assertEquals(listOf(warm, SetGoal(9, 60.0), SetGoal(12, 55.0)), result.steps)
        assertNull(propose(t, rows, 2.5, range = 12..12).target)
        assertNull(propose(t, rows, 2.5, range = 0..8).target)
        assertNull(propose(t, rows, 2.5, range = 8..201).target)
    }

    private fun row(w: Double, r: Int = 8, k: SetKind = SetKind.WORK) = Attempt(w, r, k)

    private val target = Target("Press", 2, 8, 60.0)

    @Test
    fun strictBests() {
        val log =
            records(
                listOf(
                    listOf(row(50.0), row(60.0), row(90.0, 5, SetKind.WARMUP)),
                    listOf(row(60.0)),
                    listOf(row(55.0, 13)),
                )
            )
        assertEquals(4, log.size)
        assertEquals(60.0, log.first { it.type == Best.WEIGHT }.value, 0.0)
        assertEquals(8.0, log.last().previous)
        assertEquals(2, log.last().index)
    }

    @Test
    fun secondsAndBody() {
        val log =
            records(
                listOf(listOf(row(0.0, 45, SetKind.HOLD), row(0.0, 20), row(80.0, 3, SetKind.DROP)))
            )
        assertEquals(setOf(Best.SECONDS, Best.REPS), log.map { it.type }.toSet())
    }

    @Test
    fun incomplete() {
        for (rows in
            listOf(
                listOf(row(60.0)),
                listOf(row(60.0), row(60.0, 7)),
                listOf(row(59.0), row(60.0)),
                listOf(row(60.0), row(60.0, 8, SetKind.FAILURE)),
            )) {
            assertNull(propose(target, rows, 2.5).target)
        }
    }

    @Test
    fun once() {
        val rows = List(2) { row(60.0) }
        val next = propose(target, rows, 2.5, Rack()).target!!
        assertEquals(target.copy(kg = 62.5), next)
        assertNull(propose(next, rows, 2.5).target)
        assertNull(propose(target, rows, 1.0, Rack()).target)
        assertNull(propose(target, rows, Double.NaN).target)
    }

    @Test
    fun ramp() {
        val warm = SetGoal(5, 20.0, true)
        val t = target.copy(steps = listOf(warm, SetGoal(8, 60.0), SetGoal(6)))
        val next =
            propose(t, listOf(row(20.0, 5, SetKind.WARMUP), row(60.0), row(65.0, 6)), 2.5).target!!
        assertEquals(listOf(warm, SetGoal(8, 62.5), SetGoal(6, 67.5)), next.steps)
        assertEquals(62.5, next.kg)
    }
}
