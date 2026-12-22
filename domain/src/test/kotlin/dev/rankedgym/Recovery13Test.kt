package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Recovery13Test {
    private val day = LocalDate.of(2026, 3, 28)
    private fun fact(id: String = "set", days: Long = 0, share: Double = 1.0, rir: Int? = null) =
        RecoverySet13(id, day.minusDays(days), share, rir = rir)
    private fun estimate(vararg rows: RecoverySet13) =
        requireNotNull(Recovery13.estimate(rows.toList(), day))

    // Empty is different from 0 (depleted) and 100 (previously trained and recovered).
    @Test fun distinctEmptyFullAndZero() {
        assertNull(Recovery13.estimate(emptyList(), day))
        assertNull(Recovery13.estimate(listOf(fact(days = -1), fact().copy(warmup = true)), day))
        assertNull(Recovery13.estimate(listOf(fact(share = Double.NaN), fact(share = 0.0)), day))
        assertEquals(100, estimate(fact(days = 3)).score)
        assertEquals(0, estimate(*Array(10) { fact("s$it") }).score)
    }

    @Test fun effortConversionsAndAbsentMeasurements() {
        assertEquals(88, estimate(fact()).score)
        assertEquals(84, estimate(fact(rir = 0)).score)
        assertEquals(84, estimate(fact().copy(rpe = 10)).score)
        assertEquals(91, estimate(fact(rir = 4)).score)
        assertEquals(94, estimate(fact().copy(rpe = 3)).score)
        assertEquals(94, estimate(fact(share = .5)).score)
        assertEquals(88, estimate(fact().copy(rir = 20, rpe = -1)).score)
    }

    @Test fun documentedTimeCurveAndFactorReconciliation() {
        assertEquals(92, estimate(fact(days = 1)).score)
        assertEquals(96, estimate(fact(days = 2)).score)
        val result = estimate(fact("a", days = 1, rir = 0).copy(kg = 40.0, reps = 8), fact("b", share = .5))
        val f = result.factors
        assertEquals(2, f.weeklyWorkingSets)
        assertEquals(1.5, f.weeklyWeightedSets, .0001)
        assertEquals(320.0, f.knownWeeklyKgReps!!, .0001)
        assertEquals(1, f.knownLoadSets)
        assertEquals(83, result.score)
        assertEquals(result.score.toDouble(), 100.0 - f.setCost - f.effortCost + f.timeCredit, .5)
        assertEquals(day, f.lastStimulus)
        assertEquals(1, f.setsWithEffort)
        assertNull(f.context.sleepMinutes)
    }

    @Test fun replayOrderAndPeriodEdges() {
        val a = fact("a", days = 6)
        val b = fact("b", days = 7)
        assertEquals(1, estimate(a, b).factors.weeklyWorkingSets)
        assertEquals(estimate(a, b), estimate(b, a, a))
        assertEquals(76, estimate(fact(""), fact("")).score) // Legacy rows without IDs are distinct.
        assertNull(Recovery13.estimate(listOf(fact(), fact().copy(share = .2)), day)) // Conflicting key.
    }

    @Test fun bandsAtEveryBoundary() {
        val ends = listOf(0, 25, 26, 50, 51, 75, 76, 100)
        val expected = listOf(0, 0, 26, 26, 51, 51, 76, 76)
        assertEquals(expected, ends.map { RecoveryBand13.forScore(it).min })
    }

    @Test fun personalCalibrationIsExplicitAndObservationsNotInvented() {
        val data = listOf(fact())
        val context = RecoveryContext13(trainingMonths = 8, sleepMinutes = 450, selfRating = 60)
        val noPolicy = Recovery13.estimate(data, day, context)!!
        assertEquals(88, noPolicy.score)
        assertEquals(context, noPolicy.factors.context)
        assertTrue(noPolicy.factors.contextAdjustments.isEmpty())
        val fixtureOnly = RecoveryCalibration13 { kind, _ ->
            when (kind) {
                RecoveryInput13.SLEEP_MINUTES -> -4
                RecoveryInput13.SELF_RATING -> 1
                else -> null
            }
        }
        val personal = Recovery13.estimate(data, day, context, fixtureOnly)!!
        assertEquals(85, personal.score)
        assertEquals(2, personal.factors.contextAdjustments.size)
        assertEquals(88, Recovery13.estimate(data, day, calibration = fixtureOnly)!!.score)
    }
}
