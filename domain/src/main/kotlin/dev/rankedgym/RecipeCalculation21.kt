package dev.rankedgym

/** Macro facts are measured/supplied for the actual weighed ingredient, never a guessed amount. */
data class RecipeIngredientFacts21(val grams:Double,val nutrients:FoodNutrients20) {
    init { require(grams.isFinite() && grams>0.0 && grams<=1_000_000_000.0) }
}

data class RecipeKnownSubtotal21(val known:Double,val unknownIngredients:Int) {
    init { require(known.isFinite() && known>=0.0 && unknownIngredients>=0) }
    val exact:Double? get()=known.takeIf { unknownIngredients==0 }

    fun scale(factor:Double):RecipeKnownSubtotal21 {
        require(factor.isFinite() && factor>0.0)
        return copy(known=known*factor)
    }
}

data class RecipeMacroCoverage21(
    val energyKcal:RecipeKnownSubtotal21,
    val proteinG:RecipeKnownSubtotal21,
    val fatG:RecipeKnownSubtotal21,
    val carbsG:RecipeKnownSubtotal21,
) {
    fun scale(factor:Double) = RecipeMacroCoverage21(energyKcal.scale(factor),
        proteinG.scale(factor),fatG.scale(factor),carbsG.scale(factor))

    fun exactKnown()=FoodNutrients20(energyKcal.exact,proteinG.exact,fatG.exact,carbsG.exact)
}

data class RecipeCalculation21(
    val ingredientGrams:Double,
    val cookedGrams:Double,
    val servingCount:Int,
    val batch:RecipeMacroCoverage21,
) {
    init {
        require(ingredientGrams.isFinite() && ingredientGrams>0.0)
        require(cookedGrams.isFinite() && cookedGrams>0.0 && cookedGrams<=1_000_000_000.0)
        require(servingCount in 1..1000)
        val ratio=100.0/cookedGrams
        require(ratio.isFinite() && cookedGrams/servingCount>0.0)
        require(listOf(batch.energyKcal,batch.proteinG,batch.fatG,batch.carbsG)
            .all { (it.known*ratio).isFinite() })
    }

    val gramsPerServing get()=cookedGrams/servingCount
    val per100Grams get()=forWeightGrams(100.0)
    val perServing get()=forServings(1.0)

    fun forWeightGrams(grams:Double):RecipeMacroCoverage21 {
        require(grams.isFinite() && grams>0.0 && grams<=1_000_000_000.0)
        return batch.scale(grams/cookedGrams)
    }
    fun forServings(servings:Double):RecipeMacroCoverage21 {
        require(servings.isFinite() && servings>0.0 && servings<=1000.0)
        return batch.scale(servings/servingCount)
    }
}

/** Water loss/gain adjusts concentration and portion mass, not summed ingredient nutrition. */
fun calculateRecipe21(ingredients:List<RecipeIngredientFacts21>,cookedGrams:Double,
    servingCount:Int):RecipeCalculation21 {
    require(ingredients.size in 1..100)
    fun sum(f:(FoodNutrients20)->Double?):RecipeKnownSubtotal21 {
        val values=ingredients.map { f(it.nutrients) }
        return RecipeKnownSubtotal21(values.filterNotNull().sum(),values.count { it==null })
    }
    return RecipeCalculation21(ingredients.sumOf { it.grams },cookedGrams,servingCount,
        RecipeMacroCoverage21(sum { it.energyKcal },sum { it.proteinG },sum { it.fatG },sum { it.carbsG }))
}
