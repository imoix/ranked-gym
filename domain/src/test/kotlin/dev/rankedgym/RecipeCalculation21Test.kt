package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class RecipeCalculation21Test {
    private val ingredients=listOf(
        RecipeIngredientFacts21(250.0,FoodNutrients20(700.0,12.0,0.0,110.0)),
        RecipeIngredientFacts21(100.0,FoodNutrients20(20.0,null,1.0,6.0)),
    )

    @Test fun reducingYieldChangesConcentrationWithoutChangingIngredientSum() {
        val original=calculateRecipe21(ingredients,300.0,3)
        val reduced=calculateRecipe21(ingredients,240.0,3)
        assertEquals(original.batch,reduced.batch)
        assertEquals(350.0,original.ingredientGrams,0.0)
        assertEquals(720.0,original.batch.energyKcal.exact!!,0.0)
        assertEquals(240.0,original.per100Grams.energyKcal.exact!!,1e-10)
        assertEquals(300.0,reduced.per100Grams.energyKcal.exact!!,1e-10)
        assertEquals(240.0,reduced.perServing.energyKcal.exact!!,1e-10)
        assertEquals(80.0,reduced.gramsPerServing,0.0)
        assertEquals(120.0,reduced.forWeightGrams(40.0).energyKcal.exact!!,1e-10)
    }

    @Test fun unknownAndMeasuredZeroRemainDifferentAfterScaling() {
        val result=calculateRecipe21(ingredients,240.0,2).forServings(.5)
        assertEquals(3.0,result.proteinG.known,0.0)
        assertEquals(1,result.proteinG.unknownIngredients)
        assertNull(result.proteinG.exact)
        assertEquals(.25,result.fatG.exact!!,0.0)
        assertEquals(0,result.fatG.unknownIngredients)
        val knownZero=calculateRecipe21(ingredients.take(1),240.0,2).perServing.fatG
        assertEquals(0.0,knownZero.exact!!,0.0)
    }

    @Test fun zeroOrInvalidYieldAndPortionCountAreRejected() {
        for(weight in listOf(0.0,-1.0,Double.MIN_VALUE,Double.NaN,Double.POSITIVE_INFINITY))
            assertThrows(IllegalArgumentException::class.java) { calculateRecipe21(ingredients,weight,2) }
        assertThrows(IllegalArgumentException::class.java) { calculateRecipe21(ingredients,200.0,0) }
        assertThrows(IllegalArgumentException::class.java) { calculateRecipe21(emptyList(),200.0,2) }
    }
}
