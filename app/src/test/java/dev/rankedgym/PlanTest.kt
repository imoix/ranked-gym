package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class PlanTest {
    @Test
    fun customSets() {
        val original = parsePlan(samplePlan).single()
        val t =
            original.items
                .first()
                .copy(sets = 1, steps = listOf(SetGoal(12, 20.0, true), SetGoal(8, 60.0)))
        val days = listOf(original.copy(items = listOf(t)))
        val raw = planJson(days)
        assertEquals(days, parsePlan(raw))
        assertTrue(runCatching { parsePlan(raw.replace("12", "0")) }.isFailure)
        assertTrue(parsePlan(samplePlan).single().items.first().steps.isEmpty())
    }

    @Test
    fun builderRoundTrip() {
        val book = ExerciseBook()
        val plan = templates(book).take(3)
        assertEquals(3, plan.size)
        val edited =
            plan.first().copy(items = plan.first().items.map { it.copy(kg = 22.5) }.moved(0, 1))
        val raw = planJson(listOf(edited))
        assertEquals(edited, parsePlan(raw).single())
        assertTrue(runCatching { parsePlan(raw.replace("22.5", "-1")) }.isFailure)
        assertTrue(runCatching { parsePlan(planJson(listOf(edited, edited))) }.isFailure)
        val excluded = book.copy(hidden = setOf("rg001"))
        assertFalse(plan.available(excluded))
        assertTrue(templates(excluded).available(excluded))
        val saved = ProgramShelf(mapOf("A" to raw), mapOf("B" to raw))
        val archive = Archive(settings = mapOf("programShelf" to saved.encode(book)))
        assertEquals(
            saved,
            readShelf(
                ArchiveCodec.decode(ArchiveCodec.encode(archive)).settings["programShelf"],
                book,
            ),
        )
    }

    @Test
    fun validPlan() {
        val day = parsePlan(samplePlan).single()
        assertEquals("Push", day.title)
        assertEquals("Жим штанги лёжа", day.items.single().name)
        assertEquals(8, day.items.single().reps)
    }

    @Test
    fun invalidData() {
        for (json in
            listOf(
                "{}",
                samplePlan.replace("Bench press", "Unknown"),
                samplePlan.replace(":3,", ":-2,"),
                samplePlan.replace(":8}", ":0}"),
                samplePlan.replace(":1,", ":2,"),
            )) {
            assertTrue(runCatching { parsePlan(json) }.isFailure)
        }
    }
}
