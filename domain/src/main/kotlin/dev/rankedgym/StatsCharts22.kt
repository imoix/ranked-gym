package dev.rankedgym

import java.time.LocalDate
import kotlin.math.abs

enum class StatsMetric22(val ru: String, val en: String) {
    ESTIMATED_STRENGTH("Расчётная сила", "Estimated strength"),
    WORKOUT_LOAD("Нагрузка снаряда", "Equipment load"),
    REPS("Повторения", "Repetitions"),
    RECORDS("Рекорды", "Records"),
    MUSCLE_SETS("Подходы по мышцам", "Sets by muscle"),
    RECOVERY("Восстановление", "Recovery"),
    RANK("Ранг", "Rank"),
    BODY("Замеры", "Measurements"),
    NUTRITION("Питание", "Nutrition"),
    WORKOUT_TIME("Время движения", "Movement time"),
    WORKOUT_DISTANCE("Дистанция", "Distance"),
}
enum class StatsUnit22(val ru: String, val en: String) {
    KG("кг", "kg"), CM("см", "cm"), PERCENT("%", "%"), REPS("повт.", "reps"),
    WEIGHTED_SETS("усл. подх.", "weighted sets"), KCAL("ккал", "kcal"),
    G("г", "g"), ML("мл", "mL"), RP("RP", "RP"), SECONDS("с", "s"), METRES("м", "m"),
}

enum class StatsSourceKind22 {
    WORKOUT_EFFORT, WORKOUT_SESSION, BODY_MEASUREMENT, MEAL_PORTION,
    LEGACY_NUTRITION, WATER, SUPPLEMENT, RECOVERY_OBSERVATION,
}

data class StatsSource22(
    val kind: StatsSourceKind22,
    val id: String,
    val day: LocalDate,
    val titleRu: String,
    val titleEn: String,
    val detailRu: String? = null,
    val detailEn: String? = null,
    val sessionId: String? = null,
)

data class StatsPoint22(
    val id: String,
    val day: LocalDate,
    val value: Double?,
    val partial: Boolean,
    val sources: List<StatsSource22>,
) {
    init {
        require(id.isNotBlank() && (value == null || value.isFinite() && value >= 0.0))
        require(sources.isNotEmpty()) // no fabricated points without traceable evidence
    }
}

data class StatsTrack22(
    val id: String,
    val metric: StatsMetric22,
    val unit: StatsUnit22,
    val titleRu: String,
    val titleEn: String,
    val points: List<StatsPoint22>,
) {
    init {
        require(id.isNotBlank() && titleRu.isNotBlank() && titleEn.isNotBlank())
        require(points.map { it.id }.distinct().size == points.size)
    }
}

data class StatsMark22(val point: StatsPoint22, val x: Float, val y: Float)
data class StatsPlot22(val marks: List<StatsMark22>, val lower: Double, val upper: Double) {
    /** Sparse observations stay sparse. The UI may connect only complete adjacent observed days. */
    val segments: List<Pair<StatsMark22, StatsMark22>> by lazy {
        val exactCounts = marks.groupingBy { it.point.day }.eachCount()
        marks.zipWithNext().filter { (a, b) ->
            !a.point.partial && !b.point.partial &&
                exactCounts[a.point.day] == 1 && exactCounts[b.point.day] == 1 &&
                b.point.day.toEpochDay() - a.point.day.toEpochDay() == 1L
        }
    }
}

/** Normalize measured points only. Nonexistent days and wholly unknown amounts have no y value. */
fun statsPlot22(track: StatsTrack22, span: StatsSpan22): StatsPlot22? {
    val inPeriod = track.points.filter { it.day in span && it.value != null }
        .sortedWith(compareBy<StatsPoint22>({ it.day }, { it.id }))
    if (inPeriod.isEmpty()) return null
    val first = (span.from ?: inPeriod.first().day).toEpochDay()
    val last = (span.through ?: inPeriod.last().day).toEpochDay()
    val values = inPeriod.map { requireNotNull(it.value) }
    val min = values.min()
    val max = values.max()
    val pad = if (min == max) (abs(max) * .08).coerceAtLeast(.1)
        else ((max - min) * .08).coerceAtLeast(.01)
    val lower = (min - pad).coerceAtLeast(0.0)
    val upper = (max + pad).coerceAtLeast(lower + .01)
    val marks = inPeriod.map { p ->
        val x = if (first == last) .5 else (p.day.toEpochDay() - first).toDouble() / (last - first)
        val y = (requireNotNull(p.value) - lower) / (upper - lower)
        StatsMark22(p, x.toFloat().coerceIn(0f, 1f), y.toFloat().coerceIn(0f, 1f))
    }
    return StatsPlot22(marks, lower, upper)
}

data class StatsOrderedResult22(
    val point: StatsPoint22,
    val orderWithinDay: Long,
)

/** Caller provides one compatible result cohort, including observations before the selected period. */
fun statsRecordHighs22(ordered: List<StatsOrderedResult22>, span: StatsSpan22): List<StatsPoint22> {
    var best: Double? = null
    return ordered.sortedWith(compareBy({ it.point.day }, { it.orderWithinDay }, { it.point.id }))
        .mapNotNull { (point, _) ->
            val v = point.value ?: return@mapNotNull null
            if (point.partial || point.day > (span.through ?: LocalDate.MAX) || best?.let { v <= it } == true)
                return@mapNotNull null
            best = v
            point.takeIf { it.day in span }
        }
}