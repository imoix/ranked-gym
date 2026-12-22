package dev.rankedgym

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

private const val MAX_FOOD_MEASUREMENT20 = 1_000_000_000.0
internal const val LAST_FOOD_INSTANT20 = 253402300799999L
internal fun foodId20() = UUID.randomUUID().toString()
internal fun validFoodId20(value:String) =
    value.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,159}"))

internal fun validDay20(value:String):Boolean = runCatching {
    val day=LocalDate.parse(value)
    day.year in 1..9999 && day.toString()==value
}.getOrDefault(false)

private fun foodText20(value:String,limit:Int) =
    value.isNotBlank() && value.length<=limit && value.none(Char::isISOControl)

@Serializable
data class FoodMacrosSnapshot20(
    val energyKcal:Double?=null,val proteinG:Double?=null,val fatG:Double?=null,val carbsG:Double?=null,
) {
    fun validate() {
        require(listOf(energyKcal,proteinG,fatG,carbsG).all { it==null || it.isFinite() && it in 0.0..MAX_FOOD_MEASUREMENT20 })
    }

    internal fun scale(ratio:Double) = copy(energyKcal=energyKcal?.times(ratio),proteinG=proteinG?.times(ratio),
        fatG=fatG?.times(ratio),carbsG=carbsG?.times(ratio)).also { it.validate() }

    companion object {
        fun from(value:FoodNutrients20) = FoodMacrosSnapshot20(value.energyKcal,value.proteinG,value.fatG,value.carbsG)
    }
}

/** One portion's evidence. It remains valid even if a catalogue item is changed or removed. */
@Serializable
data class MealPortionSnapshot20(
    val id:String=foodId20(),
    val name:String,
    val source:String,
    val productKey:String?=null,
    val sourceRelease:String?=null,
    val basis:FoodBasis20?=null,
    val amount:Double?=null,
    val unit:FoodUnit20?=null,
    val measureId:String?=null,
    val grams:Double?=null,
    val milliliters:Double?=null,
    val macros:FoodMacrosSnapshot20=FoodMacrosSnapshot20(),
    val preparation:String?=null,
    val format:Int=1,
) {
    fun validate():MealPortionSnapshot20 {
        require(format==1 && validFoodId20(id) && foodText20(name,600))
        require(source in setOf("MANUAL","USDA_SR_LEGACY","CUSTOM"))
        require(sourceRelease==null || foodText20(sourceRelease,100))
        require(preparation==null || foodText20(preparation,80))
        if (source=="MANUAL") require(productKey==null && sourceRelease==null && basis==null &&
            unit==null && amount==null && measureId==null && grams==null && milliliters==null)
        else {
            require(productKey!=null && validFoodId20(productKey) && basis!=null && amount!=null && unit!=null)
            require(if(source=="CUSTOM") productKey.startsWith("custom:") else
                productKey.startsWith("fdc-sr-legacy:") && sourceRelease=="2018-04")
            FoodPortion20(amount,unit,measureId)
        }
        require(listOf(grams,milliliters).all { it==null || it.isFinite() && it>0.0 && it<=MAX_FOOD_MEASUREMENT20 })
        if(unit==FoodUnit20.GRAM) require(grams==amount)
        if(unit==FoodUnit20.MILLILITER) require(milliliters==amount)
        macros.validate()
        return this
    }

    /** Changing only the amount retains the source and all previous unknown values. */
    fun resize(amount:Double):MealPortionSnapshot20 {
        val original=requireNotNull(this.amount)
        require(amount.isFinite() && amount>0.0)
        val ratio=amount/original
        return copy(amount=amount,grams=if(unit==FoodUnit20.GRAM) amount else grams?.times(ratio),
            milliliters=if(unit==FoodUnit20.MILLILITER) amount else milliliters?.times(ratio),
            macros=macros.scale(ratio)).validate()
    }

    companion object {
        fun capture(product:FoodProduct20,input:FoodPortion20,english:Boolean=false,
            preparation:String?=null,allowUnknown:Boolean=false):MealPortionSnapshot20? {
            val scaled=scaleFoodPortion20(product,input)
            if(scaled==null && !allowUnknown) return null
            val material = when (input.unit) {
                FoodUnit20.PORTION -> product.measures.portion
                FoodUnit20.PIECE -> product.measures.piece
                FoodUnit20.HOUSEHOLD -> product.measures.household[input.measureId]
                FoodUnit20.PERSONAL_CONTAINER -> product.measures.personalContainers[input.measureId]
                else -> null
            }
            val knownGrams = input.amount.takeIf { input.unit==FoodUnit20.GRAM }
                ?: material?.grams?.times(input.amount)
            val knownMl = input.amount.takeIf { input.unit==FoodUnit20.MILLILITER }
                ?: material?.milliliters?.times(input.amount)
            val density = product.measures.densityGramsPerMl
            return MealPortionSnapshot20(name=product.label(english),source=product.source.name,
                productKey=product.key,sourceRelease=product.sourceRelease,basis=product.nutrition.basis,
                amount=input.amount,unit=input.unit,measureId=input.measureId,
                grams=scaled?.grams ?: knownGrams ?: knownMl?.let { ml -> density?.times(ml) },
                milliliters=scaled?.milliliters ?: knownMl ?: knownGrams?.let { g -> density?.let { g/it } },
                macros=scaled?.nutrients?.let(FoodMacrosSnapshot20::from) ?: FoodMacrosSnapshot20(),
                preparation=preparation).validate()
        }

        fun manual(name:String,macros:FoodMacrosSnapshot20) =
            MealPortionSnapshot20(name=name,source="MANUAL",macros=macros).validate()
    }
}

@Serializable
data class Meal20(
    val id:String=foodId20(), val day:String, val category:String,
    val portions:List<MealPortionSnapshot20>, val createdAtMs:Long=now(),
    val revision:Int=0, val deletedAtMs:Long?=null,
) {
    fun validate():Meal20 {
        require(validFoodId20(id) && validDay20(day) && foodText20(category,80))
        require(createdAtMs in 0..LAST_FOOD_INSTANT20 && revision>=0)
        require(deletedAtMs==null || deletedAtMs in createdAtMs..LAST_FOOD_INSTANT20)
        checkMealPortions20(portions)
        return this
    }
}

@Serializable
data class MealTemplate20(
    val id:String=foodId20(), val name:String,val category:String,
    val portions:List<MealPortionSnapshot20>,val createdAtMs:Long=now(),
) {
    fun validate():MealTemplate20 {
        require(validFoodId20(id) && foodText20(name,80) && foodText20(category,80))
        require(createdAtMs in 0..LAST_FOOD_INSTANT20)
        checkMealPortions20(portions)
        return this
    }
}

private fun checkMealPortions20(rows:List<MealPortionSnapshot20>) {
    require(rows.size in 1..100 && rows.distinctBy { it.id }.size==rows.size)
    rows.forEach { it.validate() }
}

@Serializable
data class ManualFoodGoal20(
    val id:String=foodId20(), val day:String, val macros:FoodMacrosSnapshot20,
    val createdAtMs:Long=now(),val version:Int=0,
) {
    fun validate():ManualFoodGoal20 {
        require(validFoodId20(id) && validDay20(day) && version>=0 && createdAtMs in 0..LAST_FOOD_INSTANT20)
        macros.validate()
        return this
    }
}

fun foodGoalForDay20(goals:List<ManualFoodGoal20>,day:String):ManualFoodGoal20? =
    goals.filter { it.day<=day }.maxWithOrNull(compareBy<ManualFoodGoal20>({it.day},{it.version},{it.id}))

data class FoodNutrientTotal20(val known:Double,val unknownCount:Int) {
    val complete get()=unknownCount==0
    val exact:Double? get()=known.takeIf { complete }
}

data class FoodDayTotals20(
    val energyKcal:FoodNutrientTotal20,val proteinG:FoodNutrientTotal20,
    val fatG:FoodNutrientTotal20,val carbsG:FoodNutrientTotal20,
    val legacyWaterMl:Long,val legacyEntryCount:Int,val mealCount:Int,
)

/** Manual aggregate rows remain the original measured facts; they are not converted to meals. */
fun dailyFood20(day:String,meals:List<Meal20>,legacyEntries:List<Entry>):FoodDayTotals20 {
    require(validDay20(day))
    val legacy=legacyEntries.filter { it.day==day }
    val active=meals.filter { it.day==day && it.deletedAtMs==null }
    val nutrients=legacy.map { FoodMacrosSnapshot20(it.kcal.toDouble(),it.protein,it.fat,it.carbs) }+
        active.flatMap { meal -> meal.portions.map { it.macros } }
    fun sum(f:(FoodMacrosSnapshot20)->Double?):FoodNutrientTotal20 {
        val partial=nutrients.map(f)
        return FoodNutrientTotal20(partial.filterNotNull().sum(),partial.count { it==null })
    }
    return FoodDayTotals20(sum { it.energyKcal },sum { it.proteinG },sum { it.fatG },sum { it.carbsG },
        legacy.sumOf { it.water.toLong() },legacy.size,active.size)
}
