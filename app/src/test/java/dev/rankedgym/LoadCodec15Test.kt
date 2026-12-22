package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class LoadCodec15Test {
    private val session = Session(id = "s", title = "Fixture", started = 1000L, ended = 2000L)
    private fun base(id: String, movement: String = id) =
        Effort(id = id, session = session.id, name = movement, muscle = Muscle.CHEST,
            kg = 25.0, reps = 12, recorded = 1200L, movementId = movement)
    private val pounds = TypedLoad15(LoadKind15.EXTERNAL, 44.0, MassUnit15.LB,
        MassEntry15.PAIR_TOTAL, 9, arms = Arms.ALTERNATE)

    @Test fun physicalValueUnitAndEntrySurviveCodecAndReuse() {
        val parsed = decodeTypedLoad15(encodeTypedLoad15(pounds))
        assertEquals(pounds, parsed)
        val set = base("x").withLoad15(parsed)
        assertEquals(9.97903214, set.kg, 1e-8)
        assertEquals(9, set.rankReps15())
        assertEquals(Arms.ALTERNATE, set.arms)
        assertEquals(parsed, set.copy(id = "y", session = "new-session").typedLoad15())
        assertTrue(set.hasValidLoad15())
        assertFalse(set.copy(kg = 44.0).hasValidLoad15())
        assertFalse(set.copy(typedLoadJson = set.typedLoadJson!!.replace("\"version\":1", "\"version\":2")).hasValidLoad15())
    }

    @Test fun holdsShowActualSecondsAndNoRepsWhileOtherTimedRecordsAreNotHolds() {
        val hold = base("hold").withLoad15(TypedLoad15(LoadKind15.HOLD, seconds = 90))
        val timed = base("timed").withLoad15(TypedLoad15(LoadKind15.WEIGHT_AND_TIME, 10.0,
            MassUnit15.KG, MassEntry15.EQUIPMENT, seconds = 120))
        val distance = base("run").withLoad15(TypedLoad15(LoadKind15.DISTANCE, distance = 5.0, distanceUnit = DistanceUnit15.KM))
        assertEquals(0, hold.rankReps15())
        assertEquals(0, timed.rankReps15())
        assertEquals(0, distance.rankReps15())
        assertEquals(90, hold.holdSeconds15())
        assertNull(timed.holdSeconds15())
        assertTrue(hold.hasValidLoad15())
        val result = State(listOf(session), listOf(hold, timed, distance), emptyList())
            .achievements(ExerciseBook(), null)
        assertEquals(listOf(Best.SECONDS), result.map { it.result.type })
        assertEquals(90.0, result.single().result.value, .0)
    }

    @Test fun assistanceAndBandsDoNotEarnWeightRepsOrOneRepMax() {
        val assistance = base("assist").withLoad15(TypedLoad15(LoadKind15.COUNTERWEIGHT, 40.0, MassUnit15.KG,
            MassEntry15.EQUIPMENT, reps = 8))
        val band = base("band").withLoad15(TypedLoad15(LoadKind15.BAND, reps = 10, band = "blue"))
        val body = base("body").withLoad15(TypedLoad15(LoadKind15.BODY_PLUS_EXTERNAL, 10.0, MassUnit15.KG,
            MassEntry15.EQUIPMENT, reps = 9))
        val result = State(listOf(session), listOf(assistance, band, body), emptyList())
            .achievements(ExerciseBook(), null)
        assertEquals(listOf(Best.REPS), result.map { it.result.type })
        assertEquals("body", result.single().name)
        assertEquals(9.0, result.single().result.value, .0)
        assertEquals(0.0, assistance.rankKg15(), 0.0)
        assertFalse(assistance.loadStrength15())
    }
}

