package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class RecipeStorage21Test {
    private val p1=FoodProduct20(FoodSource20.USDA_SR_LEGACY,"123","First",sourceRelease="2018-04",
        nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS,FoodNutrients20(250.0,7.0,0.0,12.0)))
    private val p2=FoodProduct20(FoodSource20.CUSTOM,"test","Second",sourceRelease="local-3",
        nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS,FoodNutrients20(20.0,null,0.0,5.0)))
    private val recipe=RecipeVersion21("recipe-1",1,"Dish", listOf(
        MealPortionSnapshot20.capture(p1,FoodPortion20(200.0,FoodUnit20.GRAM))!!,
        MealPortionSnapshot20.capture(p2,FoodPortion20(100.0,FoodUnit20.GRAM))!!),
        cookedGrams=240.0,servingCount=3,writtenAtMs=1000)

    @Test fun loggedServingUsesOnlyHistoricalVersionAndPreservesFdcProvenance() {
        val one=recipe.captureMealPortion(1.0,FoodUnit20.PORTION)
        val updated=recipe.copy(version=2,cookedGrams=200.0,writtenAtMs=3000)
        val current=updated.captureMealPortion(100.0,FoodUnit20.GRAM)
        assertEquals("custom:recipe-recipe-1",one.productKey)
        assertEquals("recipe-v1",one.sourceRelease)
        assertEquals("recipe-v2",current.sourceRelease)
        assertEquals(80.0,one.grams!!,0.0)
        assertNull(one.macros.proteinG)
        assertEquals(520.0/3,one.macros.energyKcal!!,1e-9)
        assertEquals(260.0,current.macros.energyKcal!!,1e-9)
        val historical=ingredientsForPortion21(one,listOf(updated,recipe))!!
        assertEquals("fdc-sr-legacy:123",historical.first().productKey)
        assertEquals("2018-04",historical.first().sourceRelease)
        assertEquals(200.0/3,historical.first().grams!!,1e-9)
        assertNull(ingredientsForPortion21(one,listOf(updated)))
    }

    @Test fun archivedVersionsCopyAndSourceRemainExactAndCorruptionIsRejected() {
        val v2=recipe.copy(version=2,title="New dish",cookedGrams=360.0)
        val duplicate=recipe.copy(recipeId="copy",copiedFrom=RecipeOrigin21(recipe.recipeId,1))
        val archive=RecipeArchive21(listOf(recipe,v2,duplicate))
        assertEquals(archive,RecipeArchiveCodec21.decode(RecipeArchiveCodec21.encode(archive)))
        val r=RecipeRow21.from(recipe)
        assertEquals(recipe,r.revision())
        assertThrows(IllegalArgumentException::class.java) { r.copy(version=2).revision() }
        assertThrows(IllegalArgumentException::class.java) { RecipeArchive21(listOf(v2)).validate() }
        assertThrows(IllegalArgumentException::class.java) { recipe.copy(cookedGrams=0.0).validated(true) }
    }
}
