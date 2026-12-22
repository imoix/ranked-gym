package dev.rankedgym

import java.time.LocalDate

internal fun statsBody22(rows: List<BodyMeasurement14>, span: StatsSpan22): List<StatsTrack22> =
    rows.asSequence().filter { it.deletedAtMs == null && runCatching { it.validate() }.isSuccess }
        .mapNotNull { r -> exactStatsDay22(r.day)?.takeIf { it in span }?.let { r to it } }
        .groupBy { (r, _) -> "body:${r.metric}:${r.side ?: "TOTAL"}:${r.method}:${r.methodVersion}" }
        .mapNotNull { (id, observations) ->
            val r = observations.first().first
            val kind = BodyKind14.valueOf(r.metric)
            val unit = when (kind.canonicalUnit) {
                BodyUnit14.KG -> StatsUnit22.KG
                BodyUnit14.PERCENT -> StatsUnit22.PERCENT
                else -> StatsUnit22.CM
            }
            val (ru, en) = statsBodyLabel22(kind)
            val (sideRu, sideEn) = when (r.side) {
                BodySide14.LEFT.name -> "левая сторона" to "left side"
                BodySide14.RIGHT.name -> "правая сторона" to "right side"
                else -> if (kind.supportsSide) "без стороны" to "no side" else "" to ""
            }
            val (methodRu, methodEn) = when (r.method) {
                "RFM" -> "оценка RFM" to "RFM estimate"
                "DEURENBERG" -> "оценка Deurenberg" to "Deurenberg estimate"
                else -> "ручной замер" to "manual measurement"
            }
            val ruLabel = listOf(ru, sideRu, methodRu + " v" + r.methodVersion).filter(String::isNotBlank).joinToString(" · ")
            val enLabel = listOf(en, sideEn, methodEn + " v" + r.methodVersion).filter(String::isNotBlank).joinToString(" · ")
            statsTrack22(id, StatsMetric22.BODY, unit, ruLabel, enLabel, observations.map { (row, day) ->
                val (uRu, uEn) = when (BodyUnit14.valueOf(row.unit)) {
                    BodyUnit14.KG -> "кг" to "kg"
                    BodyUnit14.LB -> "фунт" to "lb"
                    BodyUnit14.CM -> "см" to "cm"
                    BodyUnit14.IN -> "дюйм" to "in"
                    BodyUnit14.PERCENT -> "%" to "%"
                }
                StatsPoint22(row.id, day, row.canonical(), false, listOf(StatsSource22(
                    StatsSourceKind22.BODY_MEASUREMENT, row.id, day, ruLabel, enLabel,
                    "${row.value} $uRu · ${row.day}", "${row.value} $uEn · ${row.day}",
                )))
            })
        }

private fun statsBodyLabel22(kind: BodyKind14) = when (kind) {
    BodyKind14.HEIGHT -> "Рост" to "Height"
    BodyKind14.WEIGHT -> "Масса тела" to "Body weight"
    BodyKind14.BODY_FAT -> "Доля общего жира" to "Total body fat"
    BodyKind14.NECK -> "Обхват шеи" to "Neck circumference"
    BodyKind14.SHOULDERS -> "Обхват плеч" to "Shoulder circumference"
    BodyKind14.CHEST -> "Обхват груди" to "Chest circumference"
    BodyKind14.WAIST -> "Обхват талии" to "Waist circumference"
    BodyKind14.HIP -> "Обхват бёдер" to "Hip circumference"
    BodyKind14.ARM -> "Обхват руки" to "Upper arm circumference"
    BodyKind14.FOREARM -> "Обхват предплечья" to "Forearm circumference"
    BodyKind14.THIGH -> "Обхват бедра" to "Thigh circumference"
    BodyKind14.CALF -> "Обхват голени" to "Calf circumference"
}

private data class StatsNutrientKey22(
    val id: String, val ru: String, val en: String, val unit: StatsUnit22,
    val extract: (FoodMacrosSnapshot20) -> Double?,
)

internal fun statsNutrition22(
    oldRows: List<Entry>, meals: List<Meal20>, span: StatsSpan22, extras: StatsExtras22,
): List<StatsTrack22> {
    val old = oldRows.mapNotNull { r -> exactStatsDay22(r.day)?.takeIf { it in span }?.let { r to it } }
    val portions = meals.asSequence().filter { it.deletedAtMs == null }
        .mapNotNull { m -> exactStatsDay22(m.day)?.takeIf { it in span }?.let { m to it } }
        .flatMap { (m, day) -> m.portions.asSequence().map { Triple(m, it, day) } }.toList()
    val metrics = listOf(
        StatsNutrientKey22("kcal", "Энергия", "Energy", StatsUnit22.KCAL) { it.energyKcal },
        StatsNutrientKey22("protein", "Белки", "Protein", StatsUnit22.G) { it.proteinG },
        StatsNutrientKey22("fat", "Жиры", "Fat", StatsUnit22.G) { it.fatG },
        StatsNutrientKey22("carbs", "Углеводы", "Carbs", StatsUnit22.G) { it.carbsG },
    )
    val tracks = metrics.mapNotNull { spec ->
        val ate = portions.map { (meal, p, day) ->
            val value = spec.extract(p.macros).nutrientOrUnknown22()
            val sourceRu = when (p.source) {
                "USDA_SR_LEGACY" -> "USDA SR Legacy"
                "CUSTOM" -> "Своя запись"
                else -> "Ручная запись"
            }
            val sourceEn = when (p.source) {
                "USDA_SR_LEGACY" -> "USDA SR Legacy"
                "CUSTOM" -> "Custom entry"
                else -> "Manual entry"
            }
            val source = StatsSource22(StatsSourceKind22.MEAL_PORTION, meal.id + ":" + p.id, day, p.name, p.name,
                listOfNotNull(sourceRu, p.sourceRelease, value?.let { "$it ${spec.unit.ru}" } ?: "нет значения").joinToString(" · "),
                listOfNotNull(sourceEn, p.sourceRelease, value?.let { "$it ${spec.unit.en}" } ?: "value unknown").joinToString(" · "))
            StatsAmount22(source, value)
        }
        val manual = old.filter { (r, _) -> legacyFoodForUi20(r) }.map { (r, day) ->
            val value = spec.extract(FoodMacrosSnapshot20(r.kcal.toDouble(), r.protein, r.fat, r.carbs)).nutrientOrUnknown22()
            StatsAmount22(StatsSource22(StatsSourceKind22.LEGACY_NUTRITION, r.id, day,
                r.name.ifBlank { "Ручная запись" }, r.name.ifBlank { "Manual entry" },
                value?.let { "$it ${spec.unit.ru} · прежний дневник" }, value?.let { "$it ${spec.unit.en} · legacy journal" }), value)
        }
        val supplement = if (spec.id == "kcal")
            extras.supplementEnergy.filter { it.source.day in span && it.source.kind == StatsSourceKind22.SUPPLEMENT }
            else emptyList()
        statsTrack22("nutrition:" + spec.id, StatsMetric22.NUTRITION, spec.unit, spec.ru, spec.en,
            statsDaySums22(ate + manual + supplement))
    }
    val waters = extras.water?.filter { it.source.day in span && it.source.kind == StatsSourceKind22.WATER }
        ?: old.filter { (r, _) -> r.water > 0 }.map { (r, day) ->
            StatsAmount22(StatsSource22(StatsSourceKind22.WATER, r.id, day, "Запись воды", "Water entry",
                "${r.water} мл", "${r.water} mL"), r.water.toDouble())
        }
    return tracks + listOfNotNull(statsTrack22("nutrition:water", StatsMetric22.NUTRITION, StatsUnit22.ML,
        "Вода в журнале", "Logged water", statsDaySums22(waters)))
}

private fun Double?.nutrientOrUnknown22() = this?.takeIf { it.isFinite() && it >= 0.0 }

internal fun statsDaySums22(events: List<StatsAmount22>): List<StatsPoint22> =
    events.groupBy { it.source.day }.entries.sortedBy { it.key }.map { (day: LocalDate, facts) ->
        val known = facts.mapNotNull { it.value }
        val sum = known.takeIf { it.isNotEmpty() }?.sum()?.takeIf { it.isFinite() }
        StatsPoint22("date:" + day, day, sum, known.size != facts.size || sum == null, facts.map { it.source })
    }