package dev.rankedgym

import kotlinx.serialization.Serializable

internal fun recipeId21() = foodId20()
private val recipeLabelId21=Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")

@Serializable
data class RecipeOrigin21(val recipeId:String,val version:Int) {
    fun validate() {
        require(recipeLabelId21.matches(recipeId) && version in 1..1_000_000)
    }
}

/** Immutable recipe revision. The ingredient list stores weighed source portions, not a live
 * pointer to an editable product card. No cooked weight or servings are guessed. */
@Serializable
data class RecipeVersion21(
    val recipeId:String = recipeId21(),
    val version:Int = 0,
    val title:String,
    val ingredients:List<MealPortionSnapshot20>,
    val cookedGrams:Double,
    val servingCount:Int,
    val writtenAtMs:Long = now(),
    val copiedFrom:RecipeOrigin21? = null,
) {
    fun validated(requireStored:Boolean=false):RecipeVersion21 {
        require(recipeLabelId21.matches(recipeId))
        require(version in (if(requireStored) 1 else 0)..1_000_000)
        require(title.isNotBlank() && title.length<=120 && title.none(Char::isISOControl))
        require(writtenAtMs in 0..LAST_FOOD_INSTANT20)
        require(ingredients.size in 1..100 && ingredients.distinctBy { it.id }.size==ingredients.size)
        ingredients.forEach {
            it.validate()
            require(it.grams!=null && it.source!="MANUAL" && it.productKey?.startsWith("custom:recipe-")!=true)
        }
        copiedFrom?.let { it.validate();require(it.recipeId!=recipeId) }
        calculation()
        return this
    }

    fun calculation():RecipeCalculation21 =
        calculateRecipe21(ingredients.map { ingredient ->
            val n=ingredient.macros
            RecipeIngredientFacts21(requireNotNull(ingredient.grams),
                FoodNutrients20(n.energyKcal,n.proteinG,n.fatG,n.carbsG))
        },cookedGrams,servingCount)

    /** Frozen meal total for one explicit amount, linked to this exact immutable revision. */
    fun captureMealPortion(amount:Double,unit:FoodUnit20):MealPortionSnapshot20 {
        validated(requireStored=true)
        val calc=calculation()
        val grams:Double
        val macro:RecipeMacroCoverage21
        when(unit) {
            FoodUnit20.GRAM -> { grams=amount;macro=calc.forWeightGrams(amount) }
            FoodUnit20.PORTION -> {
                grams=calc.gramsPerServing*amount
                macro=calc.forServings(amount)
            }
            else -> error("Use cooked grams or number of servings")
        }
        return MealPortionSnapshot20(name=title,source="CUSTOM",productKey="custom:recipe-"+recipeId,
            sourceRelease="recipe-v"+version,basis=FoodBasis20.PER_100_GRAMS,amount=amount,unit=unit,
            grams=grams,macros=FoodMacrosSnapshot20.from(macro.exactKnown())).validate()
    }
}

fun recipeRevisionOfPortion21(portion:MealPortionSnapshot20):RecipeOrigin21? {
    if(portion.source!="CUSTOM")return null
    val key=portion.productKey?.takeIf { it.startsWith("custom:recipe-") } ?: return null
    val revision=portion.sourceRelease?.takeIf { it.startsWith("recipe-v") }
        ?.removePrefix("recipe-v")?.toIntOrNull() ?: return null
    return RecipeOrigin21(key.removePrefix("custom:recipe-"),revision)
        .takeIf { runCatching { it.validate() }.isSuccess }
}

/** Resolve *only* the saved historical version. Missing source data is left unknown, not borrowed
 * from the newest product/recipe. This supplies a frozen ingredient list for micronutrient detail. */
fun ingredientsForPortion21(
    portion:MealPortionSnapshot20,versions:List<RecipeVersion21>,
):List<MealPortionSnapshot20>? {
    val origin=recipeRevisionOfPortion21(portion) ?: return null
    val source=versions.singleOrNull { it.recipeId==origin.recipeId && it.version==origin.version } ?: return null
    val grams=portion.grams ?: return null
    return runCatching {
        source.validated(requireStored=true)
        val fraction=grams/source.cookedGrams
        source.ingredients.map { it.resize(requireNotNull(it.amount)*fraction) }
    }.getOrNull()
}

@Serializable
data class RecipeArchive21(val versions:List<RecipeVersion21> = emptyList(),val format:Int=1) {
    fun validate():RecipeArchive21 {
        require(format==1 && versions.size<=20_000)
        require(versions.distinctBy { it.recipeId to it.version }.size==versions.size)
        versions.forEach { it.validated(requireStored=true) }
        // Every saved revision is kept. Restoring a gap would lose historical ingredient evidence.
        for ((_,list) in versions.groupBy { it.recipeId }) {
            val ordered=list.sortedBy { it.version }
            require(ordered.map { it.version }==(1..ordered.size).toList())
            require(ordered.all { it.copiedFrom==ordered.first().copiedFrom })
        }
        return this
    }
}
