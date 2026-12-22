package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class OnboardingRankImportTest {
    val book=ExerciseBook()

    @Test fun stableNameAndIdResolveToTargetsOnly() {
        val rows=parseRankTargets14("""{"version":1,"references":[{"exercise":"Bench press","kg":100},{"exercise":"rg019","kg":45.5}]}""",book)
        assertEquals(listOf("rg001","rg019"),rows.map { it.movement.id })
        assertEquals(listOf(100.0,45.5),rows.map { it.kg })
    }

    @Test fun previewRejectsInvalidOrRepeatedMovesWithoutPartialResult() {
        listOf(
            """{"version":2,"references":[{"exercise":"Bench press","kg":100}]}""",
            """{"version":"1","references":[{"exercise":"Bench press","kg":100}]}""",
            """{"version":1,"references":[]}""",
            """{"version":1,"references":[{"exercise":"Bench press","kg":100},{"exercise":"rg001","kg":90}]}""",
            """{"version":1,"references":[{"exercise":"no movement","kg":12}]}""",
            """{"version":1,"references":[{"exercise":"Bench press","kg":"100"}]}""",
            """{"version":1,"references":[{"exercise":"Bench press","kg":0}]}""",
            """{"version":1,"references":[{"exercise":"Bench press","kg":100,"reps":1}]}"""
        ).forEach { raw -> assertTrue(raw,runCatching { parseRankTargets14(raw,book) }.isFailure) }
        assertTrue(runCatching {
            parseRankTargets14("""{"version":1,"references":[{"exercise":"rg001","kg":100}]}""",book.copy(hidden=setOf("rg001")))
        }.isFailure)
    }
}
