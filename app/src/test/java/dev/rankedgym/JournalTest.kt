package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    @Test
    fun historyChangesRebuildRecords() {
        val m = exercise("Bench press")!!
        val first = Session(title = "Push", started = 10, ended = 12)
        val second = Session(title = "Push", started = 20, ended = 22)
        val draft = Session(title = "Push", started = 30)
        val e = Effort(session = first.id, name = m.name, muscle = m.muscle, kg = 75.0, reps = 10)
        val rows =
            listOf(
                e,
                e.copy(kg = 200.0, warmup = true, kind = SetKind.WARMUP),
                e.copy(session = second.id, kg = 100.0),
                e.copy(session = draft.id, kg = 150.0),
            )
        assertEquals(10, rows.take(2).workRepetitions())
        fun values(s: Session) =
            State(listOf(first, s, draft), rows, emptyList())
                .achievements(ExerciseBook(), m)
                .filter { it.result.type == Best.WEIGHT }
                .map { it.result.value }
        assertEquals(listOf(100.0, 75.0), values(second))
        assertEquals(listOf(75.0), values(second.copy(deletedAt = 33)))
        assertEquals(listOf(100.0), values(second.copy(started = 5)))
    }

    @Test
    fun proposedWeightsSurviveJson() {
        val day = parsePlan(samplePlan).single()
        val t = day.items.single()
        val rows = List(t.sets) { Attempt(60.0 + it * 2.5, 8, SetKind.WORK) }
        val target = propose(t, rows, 2.5, Rack()).target!!
        val next = listOf(day.copy(items = listOf(target)))
        assertEquals(next, parsePlan(planJson(next)))
        assertEquals(listOf(62.5, 65.0, 67.5), target.steps.map { it.kg })
    }

    @Test
    fun excludeDraftWarmupAndUnrelatedNutrition() {
        val s = Session(title = "Push", ended = now())
        val draft = Session(title = "Pull")
        val press =
            Effort(
                session = s.id,
                name = "Жим штанги лёжа",
                muscle = Muscle.CHEST,
                kg = 60.0,
                reps = 10,
            )
        val state =
            State(
                listOf(s, draft),
                listOf(press, press.copy(warmup = true), press.copy(session = draft.id)),
                listOf(Entry(water = 250)),
            )
        assertEquals(55, state.xp)
        assertEquals(1, state.complete.size)
        assertEquals(.6, state.weekly(s.started.day())[Muscle.TRICEPS]!!, 0.001)
        assertTrue(state.weekly(s.started.day().plusDays(7)).isEmpty())
    }
}
