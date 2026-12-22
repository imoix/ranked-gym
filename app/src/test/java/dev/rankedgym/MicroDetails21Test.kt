package dev.rankedgym

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MicroDetails21Test {
    private val day = "2026-12-21"
    private val catalog by lazy {
        sequenceOf(File("src/main/assets"), File("app/src/main/assets"), File("../app/src/main/assets"))
            .map { File(it, MICRO_ASSET21) }.first(File::isFile).inputStream().use { MicroCatalogue21.read(it) }
    }

    private fun banana() = MealPortionSnapshot20(
        name = "Bananas, raw", source = "USDA_SR_LEGACY", productKey = "fdc-sr-legacy:173944",
        sourceRelease = "2018-04", basis = FoodBasis20.PER_100_GRAMS, amount = 200.0,
        unit = FoodUnit20.GRAM, grams = 200.0,
    )

    @Test fun traceExactFrozenIdAndGramsAndDoNotLookUpByNameOrVolume() {
        val p = banana()
        assertEquals(17.4, microPortion21(p, catalog).value(MicroNutrient21.VIT_C).known!!, 1e-10)
        assertEquals(8.7, microPortion21(p.resize(100.0), catalog).value(MicroNutrient21.VIT_C).known!!, 1e-10)
        assertEquals(17.4, microPortion21(p.copy(name = "New name"), catalog).value(MicroNutrient21.VIT_C).known!!, 1e-10)
        assertEquals(MicroValue21(0.0, true), microPortion21(p, catalog).value(MicroNutrient21.CHOLESTEROL))
        val mlOnly = p.copy(unit = FoodUnit20.MILLILITER, grams = null, milliliters = 200.0)
        for (variant in listOf(mlOnly, p.copy(sourceRelease = "2024-01"), p.copy(productKey = "fdc-sr-legacy:9"),
            p.copy(source = "CUSTOM"), p.copy(productKey = null), p.copy(basis = null))) {
            assertEquals(MicroValue21.UNKNOWN, microPortion21(variant, catalog).value(MicroNutrient21.VIT_C))
        }
        assertTrue(microPortion21(p, null).values.isEmpty())
    }

    @Test fun historicalManualCountsButPlainWaterTrashAndOtherDatesDoNot() {
        val known = Meal20(day = day, category = "Breakfast", portions = listOf(banana()))
        val pureWater = Entry(day = day, water = 500)
        val mixedLegacy = Entry(day = day, water = 250, kcal = 77)
        val otherMeals = listOf(known.copy(day = "2026-12-20"), known.copy(deletedAtMs = known.createdAtMs))
        val rows = microDayPortions21(day, listOf(known) + otherMeals,
            listOf(pureWater, mixedLegacy, mixedLegacy.copy(day = "2026-12-20")), catalog, "Manual")
        assertEquals(listOf(MicroOrigin21.USDA, MicroOrigin21.LEGACY_MANUAL), rows.map { it.origin })
        assertEquals(MicroTotal21(17.4, 1, 0, 1), microTotal21(MicroNutrient21.VIT_C, rows))
    }

    @Test fun frozenRecipeContributionsAreAlreadyScaledAndPartialNeverBecomesFull() {
        val frozen = MealPortionSnapshot20(name = "Old recipe", source = "CUSTOM",
            productKey = "custom:recipe-r", sourceRelease = "recipe-v2", basis = FoodBasis20.PER_100_GRAMS,
            amount = 80.0, unit = FoodUnit20.GRAM, grams = 80.0)
        val meal = Meal20(day = day, category = "Lunch", portions = listOf(frozen))
        val manual = MealPortionSnapshot20.manual("No micro label", FoodMacrosSnapshot20())
        var calls = 0
        val rows = microDayPortions21(day, listOf(meal), emptyList(), catalog, "Manual") { p ->
            calls++
            assertEquals("recipe-v2", p.sourceRelease)
            assertEquals(80.0, p.grams!!, 0.0)
            listOf(banana().resize(50.0), manual)
        }
        assertEquals(1, calls)
        assertEquals(4.35, rows.single().value(MicroNutrient21.VIT_C).known!!, 1e-10)
        assertFalse(rows.single().value(MicroNutrient21.VIT_C).complete)
        assertEquals(2, rows.single().ingredients.size)
        val withoutVersion = microDayPortions21(day, listOf(meal), emptyList(), catalog, "Manual") { null }.single()
        assertEquals(MicroOrigin21.RECIPE_UNAVAILABLE, withoutVersion.origin)
        assertTrue(withoutVersion.values.isEmpty())
        val invalidRecipe = microDayPortions21(day, listOf(meal), emptyList(), catalog, "Manual") {
            throw IllegalArgumentException("invalid frozen ingredient")
        }.single()
        assertEquals(MicroOrigin21.RECIPE_UNAVAILABLE, invalidRecipe.origin)
        assertTrue(invalidRecipe.values.isEmpty())
        assertEquals("0", formatMicroAmount21(0.0, true))
        assertEquals("<0.001", formatMicroAmount21(0.0004, true))
        assertEquals("<0,001", formatMicroAmount21(0.0004, false))
    }
}