package dev.rankedgym

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

enum class StatsReportPeriod22 {
    WEEK, MONTH, YEAR, CUSTOM;

    fun resolve(anchor: LocalDate, from: String, through: String): StatsSpan22? = when (this) {
        WEEK -> StatsSpan22.week(anchor)
        MONTH -> StatsSpan22.month(anchor)
        YEAR -> StatsSpan22.year(anchor)
        CUSTOM -> {
            val a = parseReportDay22(from)
            val b = parseReportDay22(through)
            if (a == null || b == null || a > b || b > a.plusYears(5).minusDays(1)) null
            else StatsSpan22.custom(a, b)
        }
    }

    fun caption(en: Boolean): String = when (this) {
        WEEK -> if (en) "Calendar week" else "Календарная неделя"
        MONTH -> if (en) "Calendar month" else "Календарный месяц"
        YEAR -> if (en) "Calendar year" else "Календарный год"
        CUSTOM -> if (en) "Custom period" else "Выбранный период"
    }
}

internal fun parseReportDay22(value: String): LocalDate? = runCatching { LocalDate.parse(value.trim()) }
    .getOrNull()?.takeIf { it.year in 1..9999 && it.toString() == value.trim() }

enum class StatsReportTraining22(val ru: String, val en: String) {
    NONE("Нет", "None"), LOAD("Нагрузка и повторы", "Loads and repetitions"),
    RECORDS("Рекорды и расчётная сила", "Records and estimated strength"),
    MUSCLE("Нагрузка по мышцам", "Work by muscle"), ALL("Все графики тренировок", "All training charts");

    internal fun allows(metric: StatsMetric22): Boolean = when (this) {
        NONE -> false
        LOAD -> metric in setOf(StatsMetric22.WORKOUT_LOAD, StatsMetric22.REPS,
            StatsMetric22.WORKOUT_TIME, StatsMetric22.WORKOUT_DISTANCE)
        RECORDS -> metric in setOf(StatsMetric22.ESTIMATED_STRENGTH, StatsMetric22.RECORDS)
        MUSCLE -> metric == StatsMetric22.MUSCLE_SETS
        ALL -> LOAD.allows(metric) || RECORDS.allows(metric) || MUSCLE.allows(metric)
    }
}

data class StatsReportFilter22(
    val diary: Boolean = true,
    val training: StatsReportTraining22 = StatsReportTraining22.NONE,
    val body: Boolean = false,
    val nutrition: Boolean = false,
    val game: Boolean = false,
    val names: Boolean = false,
) {
    val hasContent: Boolean get() = diary || training != StatsReportTraining22.NONE || body || nutrition || game

    internal fun includes(metric: StatsMetric22): Boolean = when (metric) {
        StatsMetric22.BODY -> body
        StatsMetric22.NUTRITION -> nutrition
        StatsMetric22.RANK, StatsMetric22.RECOVERY -> game
        else -> training.allows(metric)
    }
}

/** An explicit local file request. The parent opens Android CreateDocument; no sharing or networking here. */
data class StatsReportFile22(val filename: String, val bytes: ByteArray) {
    val mimeType = "text/html"
}

internal data class StatsDiaryReportRow22(
    val day: LocalDate,
    val workouts: Int,
    val sets: Int,
    val reps: Long?,
    val seconds: Long?,
    val metres: Double?,
    val legacyDate: Boolean = false,
    val names: List<String> = emptyList(),
)

internal data class StatsReportPoint22(val day: LocalDate, val value: Double?, val partial: Boolean = false)
internal data class StatsChartReport22(
    val title: String,
    val unit: String,
    val points: List<StatsReportPoint22>,
)
internal data class StatsReport22(
    val period: StatsReportPeriod22,
    val span: StatsSpan22,
    val english: Boolean,
    val filter: StatsReportFilter22,
    val diary: List<StatsDiaryReportRow22>,
    val charts: List<StatsChartReport22>,
    val usesLegacyDate: Boolean,
    val legacyZoneName: String?,
) {
    val total: StatsDiaryReportRow22 get() = StatsDiaryReportRow22(
        requireNotNull(span.from), diary.sumOf { it.workouts }, diary.sumOf { it.sets },
        diary.mapNotNull { it.reps }.sumReport22(), diary.mapNotNull { it.seconds }.sumReport22(),
        diary.mapNotNull { it.metres }.sumDistanceReport22(),
    )
}

private fun List<Long>.sumReport22(): Long? = takeIf { it.isNotEmpty() }?.sum()
private fun List<Double>.sumDistanceReport22(): Double? = takeIf { it.isNotEmpty() }?.sum()
private fun String.reportClean22(): String = map {
    if (it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069') ' ' else it
}.joinToString("").trim()

internal fun buildStatsReport22(
    state: State,
    meals: List<Meal20>,
    period: StatsReportPeriod22,
    span: StatsSpan22,
    legacyZone: ZoneId,
    english: Boolean,
    filter: StatsReportFilter22,
    extras: StatsExtras22 = StatsExtras22(),
): StatsReport22 {
    require(filter.hasContent && span.from != null && span.through != null)
    val days = statsDiaryDays22(state, legacyZone)
    val effortsBySession = state.complete.asSequence().filter { it.validStatsEffort22() }.groupBy { it.session }
    val finished = state.history.asSequence()
        .mapNotNull { session -> days[session.id]?.takeIf { it.date in span }?.let { session to it } }
        .sortedWith(compareBy({ it.second.date }, { it.first.started }, { it.first.id }))
        .toList()
    val diary = if (!filter.diary) emptyList() else finished.groupBy { it.second.date }.map { (day, entries) ->
        val efforts = entries.flatMap { effortsBySession[it.first.id].orEmpty() }
        StatsDiaryReportRow22(
            day, entries.size, efforts.size,
            efforts.mapNotNull { it.repCount().takeIf { n -> n > 0 }?.toLong() }.sumReport22(),
            efforts.mapNotNull { (it.typedLoad15()?.seconds ?: it.holdSeconds15())?.toLong() }.sumReport22(),
            efforts.mapNotNull { it.typedLoad15()?.distanceMetres() }.sumDistanceReport22(),
            legacyDate = entries.any { it.second.usedLegacyZone },
            names = if (filter.names) entries.mapNotNull { (session, _) ->
                session.title.reportClean22().takeIf { it.isNotEmpty() }
            } else emptyList(),
        )
    }
    val projected = if (filter.training == StatsReportTraining22.NONE && !filter.body && !filter.nutrition &&
        !filter.game) emptyList() else buildStatsCharts22(state, meals, span, legacyZone, extras)
    val charts = statsReportCharts22(projected, span, filter, english)
    val usingWorkoutDates = filter.diary || filter.training != StatsReportTraining22.NONE || filter.game
    // The note is only visible when a legacy date contributes to this report and does not reveal identifiers.
    val usesLegacyDate = usingWorkoutDates && (diary.any { it.legacyDate } ||
        projected.asSequence().filter { filter.includes(it.metric) }
            .flatMap { it.points.asSequence() }.filter { it.day in span }
            .flatMap { it.sources.asSequence() }.any { it.sessionId?.let { id -> days[id] }?.usedLegacyZone == true })
    return StatsReport22(period, span, english, filter, diary, charts, usesLegacyDate,
        legacyZone.id.takeIf { usesLegacyDate })
}

internal fun statsReportCharts22(
    tracks: List<StatsTrack22>,
    span: StatsSpan22,
    filter: StatsReportFilter22,
    english: Boolean,
): List<StatsChartReport22> {
    val series = mutableMapOf<StatsMetric22, Int>()
    return tracks.filter { filter.includes(it.metric) }.mapNotNull { track ->
        val points = track.points.filter { it.day in span }
            .sortedWith(compareBy<StatsPoint22>({ it.day }, { it.id }))
            .map { StatsReportPoint22(it.day, it.value, it.partial) }.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val index = (series[track.metric] ?: 0) + 1
        series[track.metric] = index
        val label = if (english) track.metric.en else track.metric.ru
        val safeFixedTitle = track.metric in setOf(StatsMetric22.BODY, StatsMetric22.NUTRITION,
            StatsMetric22.MUSCLE_SETS, StatsMetric22.RANK, StatsMetric22.RECOVERY)
        val title = if (filter.names || safeFixedTitle) {
            val description = (if (english) track.titleEn else track.titleRu).reportClean22()
            "$label · $description"
        } else if (english) "$label · Series $index" else "$label · Ряд $index"
        // Export DTO deliberately carries no StatsSource22, identifiers or source labels/notes.
        StatsChartReport22(title, if (english) track.unit.en else track.unit.ru, points)
    }
}

internal data class StatsReportDot22(val x: Double, val y: Double, val partial: Boolean)
internal data class StatsReportPlot22(val lower: Double, val upper: Double, val dots: List<StatsReportDot22>)

internal fun statsReportPlot22(points: List<StatsReportPoint22>, span: StatsSpan22): StatsReportPlot22? {
    val present = points.filter { it.day in span && it.value != null }
    if (present.isEmpty()) return null
    val values = present.map { requireNotNull(it.value) }
    val low = values.min()
    val high = values.max()
    val pad = if (low == high) (abs(high) * .08).coerceAtLeast(.1)
        else ((high - low) * .08).coerceAtLeast(.01)
    val lower = (low - pad).coerceAtLeast(0.0)
    val upper = (high + pad).coerceAtLeast(lower + .01)
    val first = requireNotNull(span.from).toEpochDay()
    val last = requireNotNull(span.through).toEpochDay()
    return StatsReportPlot22(lower, upper, present.map { point ->
        val x = if (first == last) .5 else (point.day.toEpochDay() - first).toDouble() / (last - first)
        val y = (requireNotNull(point.value) - lower) / (upper - lower)
        StatsReportDot22(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0), point.partial)
    })
}

internal fun statsReportDayText22(date: LocalDate, en: Boolean): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(
        if (en) Locale.ENGLISH else Locale.forLanguageTag("ru"),
    ))

internal fun statsReportRange22(s: StatsSpan22, en: Boolean): String {
    val from = requireNotNull(s.from)
    val through = requireNotNull(s.through)
    return if (from == through) statsReportDayText22(from, en)
    else statsReportDayText22(from, en) + " – " + statsReportDayText22(through, en)
}

internal fun statsReportAmount22(n: Double, en: Boolean): String = java.text.NumberFormat.getNumberInstance(
    if (en) Locale.ENGLISH else Locale.forLanguageTag("ru"),
).apply { maximumFractionDigits = 8; isGroupingUsed = false }.format(n)

internal fun statsReportValue22(point: StatsReportPoint22, en: Boolean): String {
    val value = point.value ?: return if (en) "Not recorded" else "Нет данных"
    val number = statsReportAmount22(value, en)
    return if (!point.partial) number else "$number · " + if (en) "partial" else "неполная сумма"
}

internal fun StatsReport22.workSetPlot22(): StatsReportPlot22? =
    statsReportPlot22(diary.map { StatsReportPoint22(it.day, it.sets.toDouble()) }, span)

internal fun StatsReport22.legacyNote22(): String = if (english)
    "Some old workouts did not have a stored time zone. Their dates use the fallback zone: $legacyZoneName."
else "У некоторых старых тренировок зона не сохранена. Их даты рассчитаны в запасной зоне: $legacyZoneName."

internal fun StatsReport22.gameNote22(): String = if (english)
    "RP and recovery are game estimates, not medical guidance."
else "RP и восстановление — игровые оценки, не медицинские рекомендации."
