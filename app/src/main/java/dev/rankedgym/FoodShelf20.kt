package dev.rankedgym

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
data class PantryMeasure20(val grams:Double?=null,val milliliters:Double?=null) {
    internal fun domain()=MeasuredFoodUnit20(grams,milliliters)
    companion object {
        internal fun from(value:MeasuredFoodUnit20)=PantryMeasure20(value.grams,value.milliliters)
    }
}

@Serializable
data class PantryProduct20(
    val id:String,val nameEn:String,val nameRu:String?=null,
    val aliasesEn:List<String> = emptyList(),val aliasesRu:List<String> = emptyList(),
    val basis:FoodBasis20,val macros:FoodMacrosSnapshot20,
    val densityGramsPerMl:Double?=null,val portion:PantryMeasure20?=null,val piece:PantryMeasure20?=null,
    val household:Map<String,PantryMeasure20> = emptyMap(),
    val personalContainers:Map<String,PantryMeasure20> = emptyMap(),
    val sourceRelease:String?=null,
) {
    internal fun domain():FoodProduct20 {
        macros.validate()
        require((listOfNotNull(nameEn,nameRu)+aliasesEn+aliasesRu).none { it.any(Char::isISOControl) })
        return FoodProduct20(FoodSource20.CUSTOM,id,nameEn,nameRu,aliasesEn.toList(),aliasesRu.toList(),
            FoodNutrition20(basis,FoodNutrients20(macros.energyKcal,macros.proteinG,macros.fatG,macros.carbsG)),
            FoodMeasures20(densityGramsPerMl,portion?.domain(),piece?.domain(),
                household.mapValues { it.value.domain() },personalContainers.mapValues { it.value.domain() }),
            sourceRelease)
    }

    companion object {
        internal fun from(product:FoodProduct20):PantryProduct20 {
            require(product.source==FoodSource20.CUSTOM)
            val m=product.measures
            return PantryProduct20(product.sourceId,product.nameEn,product.nameRu,product.aliasesEn.toList(),product.aliasesRu.toList(),
                product.nutrition.basis,FoodMacrosSnapshot20.from(product.nutrition.nutrients),
                m.densityGramsPerMl,m.portion?.let(PantryMeasure20::from),m.piece?.let(PantryMeasure20::from),
                m.household.mapValues { PantryMeasure20.from(it.value) },
                m.personalContainers.mapValues { PantryMeasure20.from(it.value) },product.sourceRelease)
        }
    }
}

@Serializable
data class FoodShelf20(
    val custom:List<PantryProduct20> = emptyList(),
    val favorites:Set<String> = emptySet(),
    val recent:List<String> = emptyList(),
    val format:Int=1,
) {
    fun state():FoodCatalogueState20 {
        require(format==1 && custom.size<=1000 && favorites.size<=10_000 && recent.size<=250)
        require(custom.distinctBy { it.id }.size==custom.size)
        val products=custom.map { it.domain() }
        val owned=products.mapTo(hashSetOf()) { it.key }
        require((favorites+recent).all { it in owned ||
            it.startsWith("fdc-sr-legacy:") && it.substringAfter(':').toLongOrNull()?.let { id -> id>0L }==true &&
            it.substringAfter(':').all(Char::isDigit) && it.length<=160 })
        return FoodCatalogueState20(products,favorites,recent)
    }

    companion object {
        fun from(state:FoodCatalogueState20):FoodShelf20 =
            FoodShelf20(state.custom.map(PantryProduct20::from),state.favoriteKeys.toSet(),state.recentKeys.toList()).also { it.state() }
    }
}

object FoodShelfCodec20 {
    private const val LIMIT=512_000
    fun encode(state:FoodCatalogueState20):String =
        foodJson20.encodeToString(FoodShelf20.from(state)).also { require(it.encodeToByteArray().size<=LIMIT) }

    fun decode(raw:String):FoodCatalogueState20 {
        require(raw.length<=LIMIT && raw.encodeToByteArray().size<=LIMIT)
        return foodJson20.decodeFromString<FoodShelf20>(raw).state()
    }
}

@Entity
data class FoodShelfRow20(@PrimaryKey val slot:Int=0,val payload:String) {
    fun catalogue():FoodCatalogueState20 {
        require(slot==0)
        return FoodShelfCodec20.decode(payload)
    }
}
