package dev.rankedgym

import java.time.LocalDate

fun weekSlot(day: Long, start: Long, count: Int, repeating: Boolean): Int? {
    if (day < start || count !in 1..12) return null
    val index = (day - start) / 7
    return if (!repeating && index >= count) null else (index % count).toInt()
}

fun List<PlanDay>.deload() = map { day ->
    day.copy(
        items =
            day.items.map { t ->
                val count = (t.sets + 1) / 2
                t.copy(sets = count, steps = t.steps.take(t.warmCount() + count))
            }
    )
}

fun List<PlanDay>.workCount() = sumOf { d -> d.items.sumOf { it.sets } }

fun GymCalendar.missed(today: LocalDate, done: Map<LocalDate, Set<String>>) =
    (1L..28L).mapNotNull { at(today.minusDays(it)) }.filter { it.title !in done[it.date].orEmpty() }

fun GymCalendar.openDate(today: LocalDate, done: Map<LocalDate, Set<String>>) =
    (0L..28L)
        .map { today.plusDays(it) }
        .firstOrNull { base(it) == null && at(it) == null && done[it].isNullOrEmpty() }
