package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class BodyFat14Test {
    private fun valid(method: BodyFatMethod14, input: BodyFatInput14) =
        BodyFat14.estimate(method, input) as BodyFatResult14.Valid

    private fun invalid(method: BodyFatMethod14, input: BodyFatInput14, issue: BodyFatIssue14) =
        (BodyFat14.estimate(method, input) as BodyFatResult14.Invalid).also {
            assertEquals(issue, it.issue)
        }

    @Test
    fun manualPreservesEnteredPercentAndRequiresNoFormulaInputs() {
        val entry = valid(BodyFatMethod14.MANUAL, BodyFatInput14(manualPercent = 23.125))
        assertEquals(23.125, entry.percent, 0.0)
        assertEquals(1, entry.version)
        assertEquals(BodyFatMethod14.MANUAL, entry.method)
        assertFalse(entry.method.estimated)
        invalid(BodyFatMethod14.MANUAL, BodyFatInput14(), BodyFatIssue14.MISSING_FIELDS)
    }

    @Test
    fun deurenbergAdultTable5CoefficientsUseKgMetersAndMaleCodeOne() {
        // Synthetic 180 cm / 81 kg / age 40: BMI=25, Table 5 gives 23.00 or 33.80.
        val input = BodyFatInput14(40, BodyFatSex14.MALE, heightCm = 180.0, weightKg = 81.0)
        assertEquals(23.0, valid(BodyFatMethod14.DEURENBERG, input).percent, 1e-9)
        val female = valid(BodyFatMethod14.DEURENBERG, input.copy(sex = BodyFatSex14.FEMALE))
        assertEquals(33.8, female.percent, 1e-9)
        assertEquals(1, female.version)
        assertTrue(female.method.estimated)
    }

    @Test
    fun rfmTable1AnthropometryUsesHeightToWaistRatioAndFemaleCodeOne() {
        // Held-out column means are arithmetic test inputs, not people or mean RFM estimates.
        val male = valid(BodyFatMethod14.RFM, BodyFatInput14(42, BodyFatSex14.MALE,
            heightCm = 176.6, waistCm = 100.8))
        val female = valid(BodyFatMethod14.RFM, BodyFatInput14(43, BodyFatSex14.FEMALE,
            heightCm = 162.6, waistCm = 93.9))
        assertEquals(28.96031746031746, male.percent, 1e-9)
        assertEquals(41.36741214057508, female.percent, 1e-9)
        assertEquals(BodyFatMethod14.RFM, female.method)
    }

    @Test
    fun noFormulaForUnknownSexMissingAdultDataOrIneligibleAge() {
        val base = BodyFatInput14(heightCm = 180.0, weightKg = 81.0, waistCm = 90.0)
        val blank = invalid(BodyFatMethod14.DEURENBERG, BodyFatInput14(), BodyFatIssue14.MISSING_FIELDS)
        assertEquals(setOf(BodyFatField14.AGE, BodyFatField14.SEX, BodyFatField14.HEIGHT, BodyFatField14.WEIGHT), blank.fields)
        val rfm = invalid(BodyFatMethod14.RFM, base.copy(ageYears = 20, waistCm = null), BodyFatIssue14.MISSING_FIELDS)
        assertEquals(setOf(BodyFatField14.SEX, BodyFatField14.WAIST), rfm.fields)
        for ((method, range) in listOf(BodyFatMethod14.DEURENBERG to 18..83, BodyFatMethod14.RFM to 20..69)) {
            for (age in listOf(range.first - 1, range.last + 1, 12)) {
                assertEquals(setOf(BodyFatField14.AGE), invalid(method,
                    base.copy(ageYears = age, sex = BodyFatSex14.MALE), BodyFatIssue14.UNSUPPORTED_AGE).fields)
            }
            for (age in listOf(range.first, range.last))
                valid(method, base.copy(ageYears = age, sex = BodyFatSex14.MALE))
        }
    }

    @Test
    fun rejectsImpossibleInputsAndDoesNotClampInvalidEstimates() {
        val input = BodyFatInput14(25, BodyFatSex14.MALE, 180.0, 80.0, 90.0)
        for (value in listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, -1.0, 0.0, 100.0, 101.0))
            invalid(BodyFatMethod14.MANUAL, BodyFatInput14(manualPercent = value), BodyFatIssue14.INVALID_INPUT)
        assertEquals(setOf(BodyFatField14.HEIGHT, BodyFatField14.WEIGHT), invalid(BodyFatMethod14.DEURENBERG,
            input.copy(heightCm = 1.8, weightKg = Double.NaN), BodyFatIssue14.INVALID_INPUT).fields)
        for (kg in listOf(20.0, 200.0)) invalid(BodyFatMethod14.DEURENBERG,
            input.copy(weightKg = kg), BodyFatIssue14.OUTSIDE_MODEL_RANGE)
        invalid(BodyFatMethod14.RFM, input.copy(waistCm = 0.0), BodyFatIssue14.INVALID_INPUT)
        invalid(BodyFatMethod14.RFM, input.copy(waistCm = 40.0), BodyFatIssue14.OUTSIDE_MODEL_RANGE)
    }

    @Test
    fun eachModeUsesOnlyItsOwnConfirmedMeasurements() {
        val input = BodyFatInput14(42, BodyFatSex14.FEMALE, 170.0, 70.0, 92.0, 23.0)
        assertEquals(valid(BodyFatMethod14.RFM, input), valid(BodyFatMethod14.RFM,
            input.copy(weightKg = null, manualPercent = Double.NaN, ageYears = 65)))
        assertEquals(valid(BodyFatMethod14.DEURENBERG, input), valid(BodyFatMethod14.DEURENBERG,
            input.copy(waistCm = null, manualPercent = Double.NaN)))
        assertEquals(valid(BodyFatMethod14.MANUAL, input), valid(BodyFatMethod14.MANUAL,
            BodyFatInput14(manualPercent = input.manualPercent)))
    }
}
