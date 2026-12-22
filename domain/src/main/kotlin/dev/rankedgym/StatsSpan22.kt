package dev.rankedgym

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Inclusive bounds over diary-local dates, never a fixed duration of milliseconds. */
data class StatsSpan22(val from: LocalDate?, val through: LocalDate?) {
    init { require(from == null || through == null || from <= through) }

    operator fun contains(date: LocalDate): Boolean =
        (from == null || date >= from) && (through == null || date <= through)

    companion object {
        fun custom(from: LocalDate, through: LocalDate) = StatsSpan22(from, through)
        fun week(anchor: LocalDate) = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let {
            StatsSpan22(it, it.plusDays(6))
        }
        fun month(anchor: LocalDate) = StatsSpan22(anchor.withDayOfMonth(1), anchor.withDayOfMonth(anchor.lengthOfMonth()))
        fun year(anchor: LocalDate) = StatsSpan22(anchor.withDayOfYear(1), anchor.withDayOfYear(anchor.lengthOfYear()))
    }
}

enum class StatsPreset22 { LAST_7, LAST_30, LAST_90, LAST_YEAR, ALL }

fun StatsPreset22.span22(today: LocalDate): StatsSpan22 = when (this) {
    StatsPreset22.LAST_7 -> StatsSpan22(today.minusDays(6), today)
    StatsPreset22.LAST_30 -> StatsSpan22(today.minusDays(29), today)
    StatsPreset22.LAST_90 -> StatsSpan22(today.minusDays(89), today)
    StatsPreset22.LAST_YEAR -> StatsSpan22(today.minusYears(1).plusDays(1), today)
    StatsPreset22.ALL -> StatsSpan22(null, null)
}

data class StatsSessionDay22(val date: LocalDate, val usedLegacyZone: Boolean)

/** Modern sessions keep the zone captured at logging; only older records use the caller's explicit fallback. */
fun statsSessionDay22(epochMillis: Long, storedZone: String?, legacyZone: ZoneId): StatsSessionDay22 {
    val captured = storedZone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
    return StatsSessionDay22(Instant.ofEpochMilli(epochMillis).atZone(captured ?: legacyZone).toLocalDate(), captured == null)
}
