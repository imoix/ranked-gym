package dev.rankedgym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodCatalogue20Test {
    private val complete = FoodNutrients20(123.5, 3.25, 0.0, 17.8)

    private fun item(
        id: String = "qa-custom",
        name: String = "Apple",
        ru: String? = null,
        basis: FoodBasis20 = FoodBasis20.PER_100_GRAMS,
        macros: FoodNutrients20 = complete,
        measures: FoodMeasures20 = FoodMeasures20(),
    ) = FoodProduct20(FoodSource20.CUSTOM,id,name,ru,nutrition = FoodNutrition20(basis,macros),measures = measures)

    @Test
    fun doesNotConfuseMissingMacroWithKnownZeroAndDoublesKnownAmounts() {
        val product = item(macros = FoodNutrients20(126.376, null, 0.0, 19.12))
        val a = scaleFoodPortion20(product, FoodPortion20(63.5,FoodUnit20.GRAM))!!
        val b = scaleFoodPortion20(product, FoodPortion20(127.0,FoodUnit20.GRAM))!!
        assertEquals(a.nutrients.energyKcal!! * 2.0, b.nutrients.energyKcal!!, 1e-10)
        assertEquals(19.12 * 1.27, b.nutrients.carbsG!!, 1e-10)
        assertNull(b.nutrients.proteinG)
        assertEquals(0.0,b.nutrients.fatG!!,0.0)
        assertNull(b.milliliters)
        assertEquals(a.nutrients + a.nutrients, sumFoodNutrients20(listOf(a.nutrients,a.nutrients)))
        assertNull(sumFoodNutrients20(listOf(a.nutrients,complete)).proteinG)
        assertEquals(FoodNutrients20.ZERO,sumFoodNutrients20(emptyList()))
    }

    @Test
    fun massAndVolumeNeedAnExplicitBridgeButVolumeLabelDoesNot() {
        assertNull(scaleFoodPortion20(item(), FoodPortion20(250.0,FoodUnit20.MILLILITER)))
        val liquid = item(
            basis = FoodBasis20.PER_100_MILLILITERS,
            measures = FoodMeasures20(personalContainers = mapOf("my-bottle" to MeasuredFoodUnit20(milliliters = 330.0))),
        )
        assertNull(scaleFoodPortion20(liquid, FoodPortion20(250.0,FoodUnit20.GRAM)))
        val volume = scaleFoodPortion20(liquid,FoodPortion20(150.0,FoodUnit20.MILLILITER))!!
        assertEquals(185.25,volume.nutrients.energyKcal!!,1e-12)
        assertNull(volume.grams)
        val bottle = scaleFoodPortion20(liquid,FoodPortion20(2.0,FoodUnit20.PERSONAL_CONTAINER,"my-bottle"))!!
        assertEquals(660.0,bottle.milliliters!!,0.0)
        assertNull(bottle.grams)
        val massBased = item(measures = liquid.measures.copy(densityGramsPerMl = 0.8))
        val converted = scaleFoodPortion20(massBased,
            FoodPortion20(2.0,FoodUnit20.PERSONAL_CONTAINER,"my-bottle"))!!
        assertEquals(528.0,converted.grams!!,0.0)
        assertEquals((123.5 * 5.28) ,converted.nutrients.energyKcal!!,1e-10)
    }

    @Test
    fun portionPieceAndHouseholdUseTheirExplicitMeasuresOnly() {
        val portionFood = item(basis = FoodBasis20.PER_PORTION)
        val counted = scaleFoodPortion20(portionFood,FoodPortion20(2.0,FoodUnit20.PORTION))!!
        assertEquals(247.0,counted.nutrients.energyKcal!!,0.0)
        assertNull(counted.grams)
        assertNull(scaleFoodPortion20(portionFood,FoodPortion20(10.0,FoodUnit20.PIECE)))
        val calibrated = portionFood.copy(measures = FoodMeasures20(
            portion = MeasuredFoodUnit20(grams = 50.0,milliliters = 55.0),
            piece = MeasuredFoodUnit20(grams = 25.0),
            household = mapOf("my-spoon" to MeasuredFoodUnit20(grams = 10.0),
                "inconsistent" to MeasuredFoodUnit20(grams = 100.0,milliliters = 160.0)),
        ))
        assertEquals(2.0,scaleFoodPortion20(calibrated,FoodPortion20(4.0,FoodUnit20.PIECE))!!.scale,0.0)
        assertEquals(0.6,scaleFoodPortion20(calibrated,
            FoodPortion20(3.0,FoodUnit20.HOUSEHOLD,"my-spoon"))!!.scale,1e-12)
        assertNull(scaleFoodPortion20(calibrated, FoodPortion20(1.0,FoodUnit20.HOUSEHOLD,"unknown")))
        assertNull(scaleFoodPortion20(calibrated, FoodPortion20(1.0,FoodUnit20.HOUSEHOLD,"inconsistent")))
    }

    @Test
    fun searchesBilinguallyAndKeepsSourcesFavoritesAndRecentsDistinct() {
        val russianName = "Зелёное яблоко"
        val usda = FoodProduct20(FoodSource20.USDA_SR_LEGACY,"123","Green apple",russianName,
            aliasesEn = listOf("orchard fruit"),aliasesRu = listOf("яблочко"),
            nutrition = FoodNutrition20(FoodBasis20.PER_100_GRAMS,complete),sourceRelease = "2018-04")
        val homemade = item("123","Green apple",russianName)
        val older = item("other","Pear","Груша")
        val state = FoodCatalogueState20().putCustom(homemade).putCustom(older)
            .setFavorite(homemade.key,true).rememberUse(homemade.key).rememberUse(older.key)
            .rememberUse(homemade.key)
        val catalog = FoodCatalogue20(listOf(usda),state)
        assertEquals(listOf(homemade.key,usda.key),catalog.search("Green apple").map(FoodProduct20::key))
        assertEquals(2,catalog.search("зеленое яблоко").size)
        assertEquals(usda.key,catalog.search("яблочко").single().key)
        assertEquals(usda.key,catalog.search("ORCHARD fruit").single().key)
        assertEquals(older.key,catalog.search("груш").single().key)
        assertEquals(listOf(homemade.key,older.key),catalog.recent().map(FoodProduct20::key))
        assertTrue(catalog.search("unmatched").isEmpty())
        assertEquals(homemade,catalog.favorites().single())
        assertEquals(1,state.putCustom(homemade.copy(nameEn="Renamed")).custom.count { it.key == homemade.key })
    }
}
