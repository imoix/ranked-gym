package dev.rankedgym

import java.time.LocalDate

data class Appointment(val source: LocalDate, val date: LocalDate, val title: String)

data class GymCalendar(
    val weeks: Map<LocalDate, Map<Int, String>> = emptyMap(),
    val changes: Map<LocalDate, LocalDate?> = emptyMap(),
) {
    init {
        require(
            weeks.values.all { w ->
                w.all { (n, s) ->
                    n in 1..7 && s.isNotBlank() && s.length <= 40 && s.none { it.isISOControl() }
                }
            }
        )
        val targets = changes.values.filterNotNull()
        require(targets.distinct().size == targets.size)
        require(
            changes.all { (from, to) -> base(from) != null && (to == null || base(to) == null) }
        )
    }

    private val incoming = changes.mapNotNull { (from, to) -> to?.let { it to from } }.toMap()

    fun week(date: LocalDate) =
        weeks.keys.filter { it <= date }.maxOrNull()?.let { weeks[it] }.orEmpty()

    fun base(date: LocalDate) = week(date)[date.dayOfWeek.value]

    fun compatible(titles: List<String>) =
        weeks.maxByOrNull { it.key }?.value?.values.orEmpty().all { it in titles }

    fun at(date: LocalDate): Appointment? {
        val source = incoming[date] ?: date
        if (source == date && changes.containsKey(date)) return null
        return base(source)?.let { Appointment(source, date, it) }
    }

    fun revise(start: LocalDate, week: Map<Int, String>): GymCalendar {
        // Keep past exceptions. A past session moved into the replaced period stays skipped.
        val past =
            changes.filterKeys { it < start }.mapValues { (_, to) -> to?.takeIf { it < start } }
        return GymCalendar(weeks.filterKeys { it < start } + (start to week), past)
    }

    fun change(source: LocalDate, destination: LocalDate?) =
        copy(changes = changes + (source to destination))

    fun undo(source: LocalDate) = copy(changes = changes - source)

    fun next(today: LocalDate, done: Map<LocalDate, Set<String>>): Appointment? {
        if (week(today).isEmpty()) return null
        for (i in 0..(changes.size + done.size + 1) * 7) {
            val hit = at(today.plusDays(i.toLong())) ?: continue
            if (hit.title !in done[hit.date].orEmpty()) return hit
        }
        return null
    }
}
