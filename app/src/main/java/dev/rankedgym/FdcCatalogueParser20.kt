package dev.rankedgym

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val FDC_SR_LEGACY_ASSET20 = "fdc_sr_legacy_2018_04.json"
private const val FDC_SOURCE_SHA20 = "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0"

@Serializable
private data class FdcBatch20(val format: Int, val source: FdcOrigin20, val omittedRecords: Int, val foods: List<FdcRow20>)

@Serializable
private data class FdcOrigin20(
    val id: String, val release: String, val license: String, val url: String,
    val sourcePage: String, val sha256: String, val units: String, val nutrientIds: Map<String, Int>,
)

@Serializable
private data class FdcRow20(
    val fdcId: Int, val nameEn: String, val nameRu: String? = null,
    val aliasesRu: List<String> = emptyList(), val aliasesEn: List<String> = emptyList(),
    val energyKcal: Double, val proteinG: Double, val fatG: Double, val carbsG: Double,
)

/** Does not access Android, the network, account data, or a default product on error. */
fun parseFdcCatalogue20(jsonText: String): List<FoodProduct20> {
    require(jsonText.length in 1..5_000_000)
    val batch = Json.decodeFromString<FdcBatch20>(jsonText)
    require(batch.format == 1 && batch.omittedRecords >= 0)
    val source = batch.source
    require(source.id == "usda-fdc-sr-legacy" && source.release == "2018-04" && source.license == "CC0-1.0"
        && source.sha256 == FDC_SOURCE_SHA20 && source.units == "per_100_g"
        && source.url == "https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip"
        && source.sourcePage == "https://fdc.nal.usda.gov/download-datasets/"
        && source.nutrientIds == mapOf("energyKcal" to 1008, "proteinG" to 1003, "fatG" to 1004, "carbsG" to 1005))
    require(batch.foods.size in 1..20_000 && batch.foods.zipWithNext().all { (a,b) -> a.fdcId < b.fdcId })
    return batch.foods.map { row ->
        require(row.fdcId > 0)
        FoodProduct20(
            source = FoodSource20.USDA_SR_LEGACY, sourceId = row.fdcId.toString(),
            nameEn = row.nameEn, nameRu = row.nameRu, aliasesRu = row.aliasesRu, aliasesEn = row.aliasesEn,
            nutrition = FoodNutrition20(FoodBasis20.PER_100_GRAMS,
                FoodNutrients20(row.energyKcal,row.proteinG,row.fatG,row.carbsG)),
            sourceRelease = source.release,
        )
    }
}
