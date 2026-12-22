package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class MaintenanceEer20Test {
    private val reference = MaintenanceInput20(
        22, EerSex20.FEMALE, 165.0, 63.0, EerActivity20.LOW_ACTIVE,
        optedIn = true, adultMaintenanceScope = true,
    )

    @Test fun matchesTwoPublishedAdultExamplesWithoutUsingTheirAdjustmentExamples() {
        assertEquals(2275.37, (MaintenanceEer20.preview(reference) as MaintenancePreview20.Estimate).kcal, .00001)
        val older = reference.copy(ageYears = 70, heightCm = 157.0, weightKg = 70.0, activity = EerActivity20.INACTIVE)
        assertEquals(1811.94, (MaintenanceEer20.preview(older) as MaintenancePreview20.Estimate).kcal, .00001)
        val adult = reference.copy(ageYears = 45, sex = EerSex20.MALE, heightCm = 175.0, weightKg = 100.0)
        assertEquals(3040.62, (MaintenanceEer20.preview(adult) as MaintenancePreview20.Estimate).kcal, .00001)
    }

    @Test fun eachAdultActivityCategoryHasItsOwnEquation() {
        val m = reference.copy(ageYears = 25, sex = EerSex20.MALE, heightCm = 175.0, weightKg = 70.0)
        val f = m.copy(sex = EerSex20.FEMALE)
        val male = listOf(2606.82, 2809.02, 2988.77, 3280.82)
        val female = listOf(2230.35, 2405.32, 2543.30, 2803.03)
        EerActivity20.entries.forEachIndexed { i, a ->
            assertEquals(male[i], (MaintenanceEer20.preview(m.copy(activity = a)) as MaintenancePreview20.Estimate).kcal, .00001)
            assertEquals(female[i], (MaintenanceEer20.preview(f.copy(activity = a)) as MaintenancePreview20.Estimate).kcal, .00001)
        }
    }

    @Test fun noEstimateWithoutConsentAdultScopeRealInputsAndActivityChoice() {
        fun reason(input: MaintenanceInput20) =
            (MaintenanceEer20.preview(input) as MaintenancePreview20.Unavailable).reason
        assertEquals(EerBlock20.CONSENT, reason(reference.copy(optedIn = false)))
        assertEquals(EerBlock20.SCOPE, reason(reference.copy(adultMaintenanceScope = false)))
        for (age in listOf(1, 13, 18)) assertEquals(EerBlock20.AGE, reason(reference.copy(ageYears = age)))
        assertTrue(MaintenanceEer20.preview(reference.copy(ageYears = 19)) is MaintenancePreview20.Estimate)
        assertEquals(EerBlock20.MISSING, reason(reference.copy(ageYears = null)))
        assertEquals(EerBlock20.MISSING, reason(reference.copy(activity = null)))
        assertEquals(EerBlock20.MISSING, reason(reference.copy(sex = null)))
        assertEquals(EerBlock20.MISSING, reason(reference.copy(weightKg = null)))
        assertEquals(EerBlock20.INPUT, reason(reference.copy(weightKg = Double.NaN)))
        assertEquals(EerBlock20.INPUT, reason(reference.copy(heightCm = 1.65))) // m entered instead of cm
        assertEquals(EerBlock20.INPUT, reason(reference.copy(weightKg = 900.0)))
    }
}
