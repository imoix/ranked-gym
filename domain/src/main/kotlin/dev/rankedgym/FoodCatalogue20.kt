package dev.rankedgym

import java.text.Normalizer
import java.util.Locale

/** Null is unknown, never a numeric zero. A report is incomplete if any contributing value is unknown. */
data class FoodNutrients20(
    val energyKcal: Double? = null,
    val proteinG: Double? = null,
    val fatG: Double? = null,
    val carbsG: Double? = null,
) {
    init {
        require(listOf(energyKcal, proteinG, fatG, carbsG).all { it == null || it.isFinite() && it >= 0.0 })
    }

    val hasKnownValue: Boolean get() =
        energyKcal != null || proteinG != null || fatG != null || carbsG != null

    fun times(factor: Double): FoodNutrients20 {
        require(factor.isFinite() && factor >= 0.0)
        return FoodNutrients20(energyKcal?.times(factor), proteinG?.times(factor),
            fatG?.times(factor), carbsG?.times(factor))
    }

    operator fun plus(other: FoodNutrients20): FoodNutrients20 {
        fun sum(a: Double?, b: Double?) = if (a == null || b == null) null else a + b
        return FoodNutrients20(sum(energyKcal, other.energyKcal), sum(proteinG, other.proteinG),
            sum(fatG, other.fatG), sum(carbsG, other.carbsG))
    }

    companion object {
        val ZERO = FoodNutrients20(0.0, 0.0, 0.0, 0.0)
    }
}

fun sumFoodNutrients20(values: Iterable<FoodNutrients20>): FoodNutrients20 =
    values.fold(FoodNutrients20.ZERO, FoodNutrients20::plus)

enum class FoodSource20(val keyPrefix: String) {
    USDA_SR_LEGACY("fdc-sr-legacy"), CUSTOM("custom"),
}

enum class FoodBasis20 { PER_100_GRAMS, PER_100_MILLILITERS, PER_PORTION }

data class FoodNutrition20(val basis: FoodBasis20, val nutrients: FoodNutrients20)

enum class FoodUnit20 { GRAM, MILLILITER, PORTION, PIECE, HOUSEHOLD, PERSONAL_CONTAINER }

private fun validFoodMeasureNumber20(value: Double?): Boolean =
    value == null || value.isFinite() && value > 0.0 && value <= 1_000_000_000.0

/** Known independent facts about one item/portion/measure. No average density is implied. */
data class MeasuredFoodUnit20(val grams: Double? = null, val milliliters: Double? = null) {
    init {
        require((grams != null || milliliters != null) &&
            validFoodMeasureNumber20(grams) && validFoodMeasureNumber20(milliliters))
    }
}

data class FoodMeasures20(
    val densityGramsPerMl: Double? = null,
    val portion: MeasuredFoodUnit20? = null,
    val piece: MeasuredFoodUnit20? = null,
    val household: Map<String, MeasuredFoodUnit20> = emptyMap(),
    val personalContainers: Map<String, MeasuredFoodUnit20> = emptyMap(),
) {
    init {
        require(validFoodMeasureNumber20(densityGramsPerMl))
        require(listOf(household, personalContainers).all { entries ->
            entries.size <= 250 && entries.keys.all { it.isNotBlank() && it.length <= 100 }
        })
    }
}

data class FoodPortion20(val amount: Double, val unit: FoodUnit20, val measureId: String? = null) {
    init {
        require(validFoodMeasureNumber20(amount))
        val named = unit == FoodUnit20.HOUSEHOLD || unit == FoodUnit20.PERSONAL_CONTAINER
        require(if (named) measureId != null && measureId.isNotBlank() && measureId.length <= 100 else measureId == null)
    }
}

data class FoodProduct20(
    val source: FoodSource20,
    val sourceId: String,
    val nameEn: String,
    val nameRu: String? = null,
    val aliasesEn: List<String> = emptyList(),
    val aliasesRu: List<String> = emptyList(),
    val nutrition: FoodNutrition20,
    val measures: FoodMeasures20 = FoodMeasures20(),
    val sourceRelease: String? = null,
) {
    init {
        require(sourceId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")))
        require(nameEn.isNotBlank() && nameEn.length <= 600)
        require(nameRu == null || nameRu.isNotBlank() && nameRu.length <= 600)
        require(listOf(aliasesRu, aliasesEn).all { it.size <= 100 && it.all { label -> label.isNotBlank() && label.length <= 600 } })
        require(sourceRelease == null || sourceRelease.isNotBlank() && sourceRelease.length <= 100)
        if (source == FoodSource20.USDA_SR_LEGACY) {
            require(sourceId.toLongOrNull()?.let { it > 0L } == true &&
                sourceRelease == "2018-04" && nutrition.basis == FoodBasis20.PER_100_GRAMS)
            require(listOf(nutrition.nutrients.energyKcal, nutrition.nutrients.proteinG,
                nutrition.nutrients.fatG, nutrition.nutrients.carbsG).all { it != null })
        }
    }

    val key: String get() = source.keyPrefix + ":" + sourceId

    fun label(english: Boolean): String = if (english) nameEn else nameRu ?: nameEn
}

data class ScaledFoodPortion20(
    val original: FoodPortion20,
    val grams: Double?,
    val milliliters: Double?,
    val scale: Double,
    val nutrients: FoodNutrients20,
)

/**
 * A bridge between mass and volume requires a user-provided density or explicit measured values
 * for that specific portion/measure. A 100 ml or count-based label works in its own unit.
 */
fun scaleFoodPortion20(product: FoodProduct20, input: FoodPortion20): ScaledFoodPortion20? {
    val measures = product.measures
    fun resolved(grams: Double?, ml: Double?): Pair<Double?, Double?> {
        val d = measures.densityGramsPerMl
        return Pair(grams ?: if (ml != null && d != null) ml * d else null,
            ml ?: if (grams != null && d != null) grams / d else null)
    }
    val (grams, ml) = when (input.unit) {
        FoodUnit20.GRAM -> resolved(input.amount, null)
        FoodUnit20.MILLILITER -> resolved(null, input.amount)
        else -> {
            val material = when (input.unit) {
                FoodUnit20.PORTION -> measures.portion
                FoodUnit20.PIECE -> measures.piece
                FoodUnit20.HOUSEHOLD -> measures.household[input.measureId]
                FoodUnit20.PERSONAL_CONTAINER -> measures.personalContainers[input.measureId]
                else -> null
            }
            resolved(material?.grams?.times(input.amount), material?.milliliters?.times(input.amount))
        }
    }
    if (listOfNotNull(grams, ml).any { !it.isFinite() || it <= 0.0 }) return null
    val factor = when (product.nutrition.basis) {
        FoodBasis20.PER_100_GRAMS -> grams?.div(100.0)
        FoodBasis20.PER_100_MILLILITERS -> ml?.div(100.0)
        FoodBasis20.PER_PORTION -> {
            if (input.unit == FoodUnit20.PORTION) input.amount else {
                val anchor = measures.portion ?: return null
                val (anchorG, anchorMl) = resolved(anchor.grams, anchor.milliliters)
                val byMass = if (grams != null && anchorG != null) grams / anchorG else null
                val byVolume = if (ml != null && anchorMl != null) ml / anchorMl else null
                if (byMass != null && byVolume != null) {
                    val tolerance = maxOf(byMass, byVolume) * 1e-8
                    if (kotlin.math.abs(byMass - byVolume) > tolerance) return null
                }
                byMass ?: byVolume
            }
        }
    } ?: return null
    if (!factor.isFinite() || factor <= 0.0) return null
    return runCatching {
        ScaledFoodPortion20(input, grams, ml, factor, product.nutrition.nutrients.times(factor))
    }.getOrNull()
}

/** UI and archival owners can persist this state independently from packaged USDA rows. */
data class FoodCatalogueState20(
    val custom: List<FoodProduct20> = emptyList(),
    val favoriteKeys: Set<String> = emptySet(),
    val recentKeys: List<String> = emptyList(),
) {
    init {
        require(custom.all { it.source == FoodSource20.CUSTOM })
        require(custom.map(FoodProduct20::key).distinct().size == custom.size)
        require((favoriteKeys + recentKeys).all { it.isNotBlank() && it.length <= 160 })
        require(recentKeys.distinct().size == recentKeys.size)
    }

    fun putCustom(item: FoodProduct20): FoodCatalogueState20 {
        require(item.source == FoodSource20.CUSTOM)
        return copy(custom = custom.filterNot { it.key == item.key } + item)
    }

    fun setFavorite(key: String, active: Boolean): FoodCatalogueState20 =
        copy(favoriteKeys = if (active) favoriteKeys + key else favoriteKeys - key)

    fun rememberUse(key: String, maxRecents: Int = 24): FoodCatalogueState20 {
        require(maxRecents in 1..250)
        return copy(recentKeys = (listOf(key) + recentKeys.filterNot { it == key }).take(maxRecents))
    }
}

fun normalizeFoodSearch20(value: String): String {
    val fixed = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('ё', 'е')
    return fixed.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        .trim().replace(Regex("\\s+"), " ")
}

class FoodCatalogue20(
    local: List<FoodProduct20>,
    custom: List<FoodProduct20> = emptyList(),
    private val favoriteKeys: Set<String> = emptySet(),
    recentKeys: List<String> = emptyList(),
) {
    constructor(local: List<FoodProduct20>, state: FoodCatalogueState20) :
        this(local, state.custom, state.favoriteKeys, state.recentKeys)

    private data class Entry(
        val product: FoodProduct20,
        val names: List<String>,
        val aliases: List<String>,
        val terms: Set<String>,
    )

    private val recency = recentKeys.distinct().withIndex().associate { it.value to it.index }
    private val byId: Map<String, FoodProduct20>
    private val entries: List<Entry>

    init {
        require(local.all { it.source == FoodSource20.USDA_SR_LEGACY })
        require(custom.all { it.source == FoodSource20.CUSTOM })
        val combined = local + custom
        byId = combined.associateBy(FoodProduct20::key)
        require(byId.size == combined.size)
        entries = combined.map { product ->
            val names = listOfNotNull(product.nameEn, product.nameRu).map(::normalizeFoodSearch20)
                .filter(String::isNotBlank).distinct()
            val aliases = (product.aliasesRu + product.aliasesEn).map(::normalizeFoodSearch20)
                .filter(String::isNotBlank).distinct()
            Entry(product,names,aliases,(names+aliases).flatMap { it.split(' ') }.toSet())
        }
    }

    fun get(key: String): FoodProduct20? = byId[key]

    fun favorites(): List<FoodProduct20> = favoriteKeys.mapNotNull(byId::get).sortedBy { it.key }
    fun recent(): List<FoodProduct20> = recency.entries.sortedBy { it.value }.mapNotNull { byId[it.key] }

    fun search(query: String, limit: Int = 60): List<FoodProduct20> {
        require(limit in 1..500)
        if (query.length > 300) return emptyList()
        val q = normalizeFoodSearch20(query)
        val tokens = q.split(' ').filter(String::isNotEmpty)
        return entries.asSequence().mapNotNull { row ->
            val score = when {
                q.isBlank() -> 0
                q in row.names -> 0
                q in row.aliases -> 1
                row.names.any { it.startsWith(q) } -> 2
                row.aliases.any { it.startsWith(q) } -> 3
                tokens.all { term -> row.terms.any { it.startsWith(term) } } -> 4
                q.length >= 3 && (row.names + row.aliases).any { it.contains(q) } -> 5
                else -> return@mapNotNull null
            }
            row to score
        }.sortedWith(compareBy<Pair<Entry,Int>> { it.second }
            .thenBy { it.first.product.key !in favoriteKeys }
            .thenBy { recency[it.first.product.key] ?: Int.MAX_VALUE }
            .thenBy { it.first.names.firstOrNull().orEmpty() }
            .thenBy { it.first.product.key })
            .take(limit).map { it.first.product }.toList()
    }
}
