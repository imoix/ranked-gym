package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TypedLoad15Test {
    private val pair = TypedLoad15(LoadKind15.EXTERNAL, mass = 44.0, massUnit = MassUnit15.LB,
        entry = MassEntry15.PAIR_TOTAL, reps = 10, arms = Arms.ALTERNATE)

    @Test fun convertBothWaysAndNeverDoubleAlternatingDumbbells() {
        val kg = pair.inMassUnit(MassUnit15.KG)
        assertEquals(19.95806428, kg.mass!!, 1e-8)
        assertEquals(9.97903214, pair.strengthKg()!!, 1e-8)
        val back = kg.inMassUnit(MassUnit15.LB)
        assertEquals(44.0, back.mass!!, 1e-8)
        assertEquals(pair.strengthKg()!!, back.strengthKg()!!, 1e-8)
        assertEquals(MassEntry15.PAIR_TOTAL, back.entry)
        assertEquals(Arms.ALTERNATE, back.arms)
        assertEquals(10, back.reps)
        assertEquals(22.0, pair.inMassEntry(MassEntry15.PER_DUMBBELL).mass!!, 1e-8)
        assertEquals(pair.strengthKg()!!, pair.inMassEntry(MassEntry15.PER_DUMBBELL).strengthKg()!!, 1e-8)
    }

    @Test fun countsAndMassAreNotInferredFromIncompatibleMeasurements() {
        val noStrength = listOf(
            TypedLoad15(LoadKind15.COUNTERWEIGHT, 15.0, MassUnit15.KG, MassEntry15.EQUIPMENT, 9),
            TypedLoad15(LoadKind15.BAND, reps = 12, band = "синяя"),
            TypedLoad15(LoadKind15.HOLD, seconds = 90),
            TypedLoad15(LoadKind15.DISTANCE, distance = .5, distanceUnit = DistanceUnit15.KM),
            TypedLoad15(LoadKind15.WEIGHT_AND_TIME, 20.0, MassUnit15.KG, MassEntry15.EQUIPMENT, seconds = 90),
            TypedLoad15(LoadKind15.WEIGHT_AND_DISTANCE, 30.0, MassUnit15.KG, MassEntry15.EQUIPMENT,
                distance = 30.0, distanceUnit = DistanceUnit15.M),
        )
        noStrength.forEach {
            it.validate()
            assertNull(it.strengthKg())
            assertFalse(it.canRankStrength())
        }
        assertEquals(500.0, noStrength[3].distanceMetres()!!, .00001)
        assertNull(noStrength[2].reps)
        assertNull(noStrength[4].reps)
        val body = TypedLoad15(LoadKind15.BODY_PLUS_EXTERNAL, 10.0, MassUnit15.KG,
            MassEntry15.EQUIPMENT, reps = 5)
        assertNull(body.strengthKg())
        assertTrue(body.canRankStrength()) // Only reps/endurance with historic coefficient, no 1RM.
    }

    @Test fun mismatchedDimensionsRejectInsteadOfMakingANewUnit() {
        val invalid = listOf(
            pair.copy(mass = Double.NaN),
            pair.copy(mass = 0.0),
            pair.copy(reps = 0),
            pair.copy(reps = null),
            pair.copy(seconds = 12),
            pair.copy(band = "black"),
            pair.copy(entry = MassEntry15.EQUIPMENT),
            TypedLoad15(LoadKind15.BODYWEIGHT, mass = 60.0, reps = 5),
            TypedLoad15(LoadKind15.HOLD, reps = 8, seconds = 30),
            TypedLoad15(LoadKind15.DISTANCE, distance = 10.0, distanceUnit = null),
        )
        invalid.forEach { assertThrows(IllegalArgumentException::class.java) { it.validate() } }
    }
}

