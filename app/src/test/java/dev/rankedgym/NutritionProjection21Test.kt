package dev.rankedgym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class NutritionProjection21Test {
    @Test fun supplementEnergyIsIncludedOnceAndDoesNotAlterFoodMacroFacts() {
        val complete = FoodNutrientTotal20(12.0, 0)
        val unknown = FoodNutrientTotal20(0.0, 1)
        val original = FoodDayTotals20(FoodNutrientTotal20(100.0, 0), complete, unknown, complete, 300, 1, 2)
        val projected = original.withSupplementEnergy21(FoodNutrientTotal20(25.0, 1))
        assertEquals(125.0, projected.energyKcal.known, 0.0)
        assertFalse(projected.energyKcal.complete)
        assertNull(projected.energyKcal.exact)
        assertEquals(original, projected.copy(energyKcal = original.energyKcal))
        assertEquals(original, original.withSupplementEnergy21(FoodNutrientTotal20(0.0, 0)))
    }
}
