package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class FoodStorage20Test {
    private val day="2026-12-20"
    private val stamp=1_797_720_000_000L
    private val product=FoodProduct20(FoodSource20.CUSTOM,"test","Test food","Тестовый продукт",
        nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS,FoodNutrients20(220.0,12.0,null,17.0)),
        sourceRelease="local-1")

    @Test fun oldManualFactsStayUnchangedAndUnknownIsNotZero() {
        val legacy=listOf(Entry("food",day,"Old food",300,10.0,5.0,12.0),
            Entry("water",day,water=275),Entry("other","2026-12-19",kcal=950))
        val prior=dailyFood20(day,emptyList(),legacy)
        assertEquals(300.0,prior.energyKcal.exact!!,0.0)
        assertEquals(275L,prior.legacyWaterMl)
        val original=MealPortionSnapshot20.capture(product,FoodPortion20(75.0,FoodUnit20.GRAM),
            preparation="dry")!!
        val meal=Meal20(id="one",day=day,category="Meals",portions=listOf(original),createdAtMs=stamp)
        val editedProduct=product.copy(sourceRelease="local-2",
            nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS,FoodNutrients20(900.0,0.0,3.0,2.0)))
        val after=MealPortionSnapshot20.capture(editedProduct,FoodPortion20(75.0,FoodUnit20.GRAM))!!
        assertEquals(165.0,meal.portions.single().macros.energyKcal!!,0.0)
        assertEquals(675.0,after.macros.energyKcal!!,0.0)
        val sum=dailyFood20(day,listOf(meal),legacy)
        assertEquals(465.0,sum.energyKcal.exact!!,0.0)
        assertEquals(5.0,sum.fatG.known,0.0)
        assertEquals(1,sum.fatG.unknownCount)
        assertNull(sum.fatG.exact)
        assertEquals(275L,sum.legacyWaterMl)
        assertEquals(330.0,original.resize(150.0).macros.energyKcal!!,0.0)
        assertNull(original.resize(150.0).macros.fatG)
    }

    @Test fun missingDensityKeepsExplicitVolumeAndIndependentFacts() {
        val input=FoodPortion20(300.0,FoodUnit20.MILLILITER)
        assertNull(MealPortionSnapshot20.capture(product,input))
        val uncertain=MealPortionSnapshot20.capture(product,input,allowUnknown=true)!!
        assertNull(uncertain.grams)
        assertEquals(300.0,uncertain.milliliters!!,0.0)
        assertNull(uncertain.macros.energyKcal)
        val measured=product.copy(nutrition=FoodNutrition20(FoodBasis20.PER_100_MILLILITERS,
            FoodNutrients20(20.0)),measures=FoodMeasures20(household=mapOf("spoon" to MeasuredFoodUnit20(15.0))))
        val spoon=MealPortionSnapshot20.capture(measured,FoodPortion20(2.0,FoodUnit20.HOUSEHOLD,"spoon"),
            allowUnknown=true)!!
        assertEquals(30.0,spoon.grams!!,0.0)
        assertNull(spoon.milliliters)
        assertNull(spoon.macros.energyKcal)
    }

    @Test fun portableFactsIncludeUndoTemplatesAndVersionedGoalsWithoutFabricatedIngredients() {
        val manual=MealPortionSnapshot20.manual("Manual",FoodMacrosSnapshot20(123.0,6.0,0.0,5.0))
        val first=Meal20(id="saved",day=day,category="Lunch",portions=listOf(manual),createdAtMs=stamp)
        val moved=first.copy(day="2026-12-21",revision=1)
        val op=FoodOperation20.make("operation","move:saved:2026-12-21",stamp+1,listOf(first),listOf(moved))
        val old=ManualFoodGoal20("goal-v1",day,FoodMacrosSnapshot20(1500.0),stamp,1)
        val change=ManualFoodGoal20("goal-v2","2026-12-21",FoodMacrosSnapshot20(null,20.0),stamp,2)
        val template=MealTemplate20("template","Lunch template","Lunch",listOf(manual),stamp)
        val archive=FoodArchive20(listOf(moved),listOf(template),listOf(old,change),listOf(op))
        val restored=FoodBackupCodec20.decode(FoodBackupCodec20.encode(archive))
        assertEquals(archive,restored)
        assertEquals(1500.0,foodGoalForDay20(restored.goals,day)!!.macros.energyKcal!!,0.0)
        assertNull(foodGoalForDay20(restored.goals,"2026-12-21")!!.macros.energyKcal)
        assertNull(restored.meals.single().portions.single().grams)
        assertThrows(IllegalArgumentException::class.java) { archive.copy(meals=emptyList()).validate() }
    }

    @Test fun personalShelfRetainsMeasuresFavoritesAndRecentsWithoutRewritingMealHistory() {
        val v1 = product.copy(sourceRelease="local-1", aliasesRu=listOf("еда"),
            measures=FoodMeasures20(personalContainers=mapOf("cup" to MeasuredFoodUnit20(200.0,250.0))))
        val captured=MealPortionSnapshot20.capture(v1,FoodPortion20(0.5,FoodUnit20.PERSONAL_CONTAINER,"cup"))!!
        val v2=v1.copy(nameRu="Новое имя",sourceRelease="local-2",measures=FoodMeasures20())
        val state=FoodCatalogueState20(listOf(v2),setOf(v2.key,"fdc-sr-legacy:123"),
            listOf(v2.key))
        val round=FoodShelfCodec20.decode(FoodShelfCodec20.encode(state))
        assertEquals(state,round)
        assertEquals("local-1",captured.sourceRelease)
        assertEquals(100.0,captured.grams!!,0.0)
        assertEquals(125.0,captured.milliliters!!,0.0)
        assertEquals(state,FoodBackupCodec20.decode(FoodBackupCodec20.encode(FoodArchive20(
            catalogue=FoodShelf20.from(state)))).catalogue!!.state())
        assertThrows(IllegalArgumentException::class.java) {
            FoodShelfCodec20.encode(state.copy(favoriteKeys=state.favoriteKeys+"custom:absent"))
        }
    }
}
