package dev.rankedgym

import java.io.InputStream
import java.security.MessageDigest

const val MICRO_ASSET21 = "fdc_sr_legacy_2018_04_micro21.tsv"
const val MICRO_FDC_RELEASE21 = "2018-04"
const val MICRO_FDC_SOURCE_SHA21 = "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0"
const val MICRO_ASSET_SHA21 = "bbaac0a8b74955ec6ed4b0c4048a9e694f3a2de743e5e453b4d3948e68adaf61"
private const val MICRO_CATALOGUE_FOOD_COUNT21 = 7793
private const val MAX_MICRO_ASSET_BYTES21 = 2_000_000
private const val MAX_FDC_VALUE21 = 1_000_000.0
private const val MAX_MICRO_GRAMS21 = 1_000_000_000.0

enum class MicroGroup21(val ru: String, val en: String) {
    VITAMINS("Витамины", "Vitamins"),
    MINERALS("Минералы", "Minerals"),
    OTHER("Другие показатели", "Other nutrients"),
}

enum class MicroUnit21(val source: String, val ru: String, val en: String) {
    G("G", "г", "g"), MG("MG", "мг", "mg"), UG("UG", "мкг", "µg"),
}

/** Identifiers refer to actual USDA columns. Different nutrient variants are not summed together. */
enum class MicroNutrient21(val fdcId: Int, val unit: MicroUnit21, val group: MicroGroup21, val ru: String, val en: String) {
    VIT_A(1106, MicroUnit21.UG, MicroGroup21.VITAMINS, "Витамин A (РАЭ)", "Vitamin A (RAE)"),
    VIT_C(1162, MicroUnit21.MG, MicroGroup21.VITAMINS, "Витамин C", "Vitamin C"),
    VIT_D(1114, MicroUnit21.UG, MicroGroup21.VITAMINS, "Витамин D (D₂ + D₃)", "Vitamin D (D₂ + D₃)"),
    VIT_E(1109, MicroUnit21.MG, MicroGroup21.VITAMINS, "Витамин E (альфа-токоферол)", "Vitamin E (alpha-tocopherol)"),
    VIT_K(1185, MicroUnit21.UG, MicroGroup21.VITAMINS, "Витамин K₁ (филлохинон)", "Vitamin K₁ (phylloquinone)"),
    B1(1165, MicroUnit21.MG, MicroGroup21.VITAMINS, "B₁ (тиамин)", "B₁ (thiamin)"),
    B2(1166, MicroUnit21.MG, MicroGroup21.VITAMINS, "B₂ (рибофлавин)", "B₂ (riboflavin)"),
    B3(1167, MicroUnit21.MG, MicroGroup21.VITAMINS, "B₃ (ниацин)", "B₃ (niacin)"),
    B5(1170, MicroUnit21.MG, MicroGroup21.VITAMINS, "B₅ (пантотеновая кислота)", "B₅ (pantothenic acid)"),
    B6(1175, MicroUnit21.MG, MicroGroup21.VITAMINS, "Витамин B₆", "Vitamin B₆"),
    FOLATE(1177, MicroUnit21.UG, MicroGroup21.VITAMINS, "B₉ (общие фолаты)", "B₉ (total folate)"),
    B12(1178, MicroUnit21.UG, MicroGroup21.VITAMINS, "Витамин B₁₂", "Vitamin B₁₂"),
    CALCIUM(1087, MicroUnit21.MG, MicroGroup21.MINERALS, "Кальций", "Calcium"),
    IRON(1089, MicroUnit21.MG, MicroGroup21.MINERALS, "Железо", "Iron"),
    MAGNESIUM(1090, MicroUnit21.MG, MicroGroup21.MINERALS, "Магний", "Magnesium"),
    PHOSPHORUS(1091, MicroUnit21.MG, MicroGroup21.MINERALS, "Фосфор", "Phosphorus"),
    POTASSIUM(1092, MicroUnit21.MG, MicroGroup21.MINERALS, "Калий", "Potassium"),
    SODIUM(1093, MicroUnit21.MG, MicroGroup21.MINERALS, "Натрий", "Sodium"),
    ZINC(1095, MicroUnit21.MG, MicroGroup21.MINERALS, "Цинк", "Zinc"),
    COPPER(1098, MicroUnit21.MG, MicroGroup21.MINERALS, "Медь", "Copper"),
    MANGANESE(1101, MicroUnit21.MG, MicroGroup21.MINERALS, "Марганец", "Manganese"),
    SELENIUM(1103, MicroUnit21.UG, MicroGroup21.MINERALS, "Селен", "Selenium"),
    FLUORIDE(1099, MicroUnit21.UG, MicroGroup21.MINERALS, "Фторид", "Fluoride"),
    FIBER(1079, MicroUnit21.G, MicroGroup21.OTHER, "Клетчатка", "Dietary fiber"),
    TOTAL_SUGARS(2000, MicroUnit21.G, MicroGroup21.OTHER, "Суммарные сахара", "Total sugars"),
    SATURATED_FAT(1258, MicroUnit21.G, MicroGroup21.OTHER, "Насыщенные жиры", "Saturated fat"),
    TRANS_FAT(1257, MicroUnit21.G, MicroGroup21.OTHER, "Трансжиры", "Trans fat"),
    CHOLESTEROL(1253, MicroUnit21.MG, MicroGroup21.OTHER, "Холестерин", "Cholesterol"),
    CAFFEINE(1057, MicroUnit21.MG, MicroGroup21.OTHER, "Кофеин", "Caffeine"),
    CHOLINE(1180, MicroUnit21.MG, MicroGroup21.OTHER, "Холин", "Choline"),
    FOOD_WATER(1051, MicroUnit21.G, MicroGroup21.OTHER, "Влага в продуктах", "Water in food"),
}

enum class MicroOrigin21 { USDA, FROZEN_RECIPE, LEGACY_MANUAL, MANUAL, CUSTOM, RECIPE_UNAVAILABLE }

data class MicroValue21(val known: Double?, val complete: Boolean) {
    init { require(known == null && !complete || known != null && known.isFinite() && known >= 0.0) }
    companion object { val UNKNOWN = MicroValue21(null, false) }
}

data class MicroPortion21(
    val id: String,
    val name: String,
    val origin: MicroOrigin21,
    val values: Map<MicroNutrient21, MicroValue21> = emptyMap(),
    val grams: Double? = null,
    val fdcId: Int? = null,
    val recipeRelease: String? = null,
    val ingredients: List<MicroPortion21> = emptyList(),
) {
    fun value(nutrient: MicroNutrient21) = values[nutrient] ?: MicroValue21.UNKNOWN
}

data class MicroTotal21(val known: Double?, val completeCount: Int, val partialCount: Int, val missingCount: Int) {
    val totalCount get() = completeCount + partialCount + missingCount
    val complete get() = totalCount > 0 && completeCount == totalCount
}

fun microTotal21(nutrient: MicroNutrient21, portions: List<MicroPortion21>): MicroTotal21 {
    val parts = portions.map { it.value(nutrient) }
    val known = parts.mapNotNull { it.known }
    return MicroTotal21(
        known = known.takeIf { it.isNotEmpty() }?.sum(),
        completeCount = parts.count { it.complete },
        partialCount = parts.count { !it.complete && it.known != null },
        missingCount = parts.count { it.known == null },
    )
}

/** Ingredient amounts are already relative to the consumed, frozen recipe portion. No second scaling. */
fun frozenRecipeMicro21(
    id: String, name: String, grams: Double?, sourceRelease: String?, ingredients: List<MicroPortion21>,
): MicroPortion21 {
    require(ingredients.isNotEmpty())
    val values = MicroNutrient21.entries.mapNotNull { n ->
        val total = microTotal21(n, ingredients)
        total.known?.let { n to MicroValue21(it, total.complete) }
    }.toMap()
    return MicroPortion21(id, name, MicroOrigin21.FROZEN_RECIPE, values, grams,
        recipeRelease = sourceRelease, ingredients = ingredients.toList())
}

/** Bounded, immutable offline index. A missing field is NaN internally, not a public value. */
class MicroCatalogue21 private constructor(private val rows: Map<Int, DoubleArray>) {
    val size get() = rows.size

    fun per100g(fdcId: Int, nutrient: MicroNutrient21): Double? =
        rows[fdcId]?.get(nutrient.ordinal)?.takeIf(Double::isFinite)

    fun amounts(fdcId: Int, grams: Double?): Map<MicroNutrient21, MicroValue21> {
        if (grams == null || !grams.isFinite() || grams <= 0.0 || grams > MAX_MICRO_GRAMS21) return emptyMap()
        val values = rows[fdcId] ?: return emptyMap()
        return MicroNutrient21.entries.mapNotNull { n ->
            values[n.ordinal].takeIf(Double::isFinite)?.let { n to MicroValue21(it * (grams / 100.0), true) }
        }.toMap()
    }

    companion object {
        /** Input is owned by the caller. Rejects data corruption, mixed releases, units or row collisions. */
        fun read(input: InputStream): MicroCatalogue21 {
            val raw = input.readNBytes(MAX_MICRO_ASSET_BYTES21 + 1)
            require(raw.size in 1..MAX_MICRO_ASSET_BYTES21)
            val hash = MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
            require(hash == MICRO_ASSET_SHA21) { "Unexpected alpha21 USDA sidecar SHA-256" }
            val lines = raw.toString(Charsets.US_ASCII).lineSequence().iterator()
            val signature = listOf("rankedgym-micro21-v1", "usda-fdc-sr-legacy", MICRO_FDC_RELEASE21, "CC0-1.0",
                MICRO_FDC_SOURCE_SHA21, "per_100_g").joinToString("\t")
            require(lines.hasNext() && lines.next() == signature)
            val nutrients = MicroNutrient21.entries
            val columns = listOf("fdc_id") + nutrients.map { "${it.fdcId}:${it.unit.source}" }
            require(lines.hasNext() && lines.next().split('\t') == columns)
            val rows = LinkedHashMap<Int, DoubleArray>(MICRO_CATALOGUE_FOOD_COUNT21)
            var prev = 0
            while (lines.hasNext()) {
                val line = lines.next()
                if (line.isEmpty() && !lines.hasNext()) break
                val parts = line.split('\t')
                require(parts.size == nutrients.size + 1)
                val id = parts.first().toInt()
                require(id > prev && rows.size < MICRO_CATALOGUE_FOOD_COUNT21)
                rows[id] = DoubleArray(nutrients.size) { i ->
                    val field = parts[i + 1]
                    if (field.isEmpty()) Double.NaN
                    else field.toDouble().also { require(it.isFinite() && it in 0.0..MAX_FDC_VALUE21) }
                }
                prev = id
            }
            require(rows.size == MICRO_CATALOGUE_FOOD_COUNT21)
            return MicroCatalogue21(rows)
        }
    }
}