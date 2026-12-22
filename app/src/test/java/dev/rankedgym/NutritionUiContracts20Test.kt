package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class NutritionUiContracts20Test {
    @Test fun macroCaptureAlwaysUsesVisibleTextNotLastKeyboardCallback() {
        val original = FoodMacrosSnapshot20(42.0, 2.0, 3.0, 4.0)
        // Same pure parser that both food editors call on every composition. This is not an
        // Android recreation test; the manual procedure verifies the saveable UI state.
        val restoredText = listOf("125,5", "0", "", "10.25")
        val captured = requireNotNull(parsedMacro20(restoredText))
        assertNotEquals(original, captured)
        assertEquals(125.5, captured.energyKcal!!, 0.0)
        assertEquals(0.0, captured.proteinG!!, 0.0)
        assertNull(captured.fatG)
        assertEquals(10.25, captured.carbsG!!, 0.0)
        assertNull(parsedMacro20(listOf("bad", "", "", "")))
        assertNull(parsedMacro20(listOf("60000", "", "", "")))
    }

    @Test fun copyIncludesFoodInMixedLegacyEntryButNotItsWaterOrPureWaterRows() {
        val source = "2026-12-20"
        val dest = "2026-12-21"
        val mixed = Entry(day = source, name = "Mixed archive fixture", kcal = 150,
            protein = 7.0, fat = 4.0, carbs = 12.0, water = 250)
        val waterOnly = Entry(day = source, water = 300)
        val proteinOnlyFood = Entry(day = source, protein = 1.0, water = 10)
        assertTrue(legacyFoodForUi20(mixed))
        assertFalse(legacyFoodForUi20(waterOnly))
        assertTrue(legacyFoodForUi20(proteinOnlyFood))
        assertTrue(legacyFoodForUi20(Entry(day = source, name = "Explicit zero")))
        assertNull(legacyFoodPortionForCopy20(waterOnly, "Unnamed"))
        val portions = listOf(mixed, waterOnly, proteinOnlyFood).mapNotNull { legacyFoodPortionForCopy20(it, "Unnamed") }
        assertEquals(listOf("Mixed archive fixture", "Unnamed"), portions.map { it.name })
        assertTrue(portions.all { it.source == "MANUAL" && it.productKey == null && it.milliliters == null })
        val original = dailyFood20(source, emptyList(), listOf(mixed, waterOnly, proteinOnlyFood))
        val copied = dailyFood20(dest, listOf(Meal20(day = dest, category = "Copied facts", portions = portions)), emptyList())
        assertEquals(original.energyKcal.exact, copied.energyKcal.exact)
        assertEquals(original.proteinG.exact, copied.proteinG.exact)
        assertEquals(original.fatG.exact, copied.fatG.exact)
        assertEquals(original.carbsG.exact, copied.carbsG.exact)
        assertEquals(560L, original.legacyWaterMl)
        assertEquals(0L, copied.legacyWaterMl)
    }
}
