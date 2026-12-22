package dev.rankedgym

import java.time.LocalDate

private val gymTemplates14 = listOf(listOf(1,2,6,7,10), listOf(19,21,8,14,15), listOf(29,33,30,34,36))
private val homeTemplates14 =
    listOf(listOf(3,76,87,58,75), listOf(18,101,123,136,100,140,141), listOf(184,186,161,198,175,188,189))
internal val pullUpMoves14 = setOf("rg018","rg025","rg101","rg111","rg115","rg116","rg135","rg146")

internal fun homeAllowed14(m: Movement, equipment: Set<String>): Boolean =
    if (m.id in pullUpMoves14) "PU" in equipment else m.gear in equipment

/** Filter curated templates, never fabricate loads, exercises, or journal entries. */
internal fun onboardingPpl14(
    book: ExerciseBook,
    facility: String?,
    homeEquip: Set<String>,
    preferences: Map<String,String>,
): List<PlanDay> {
    val home = facility == "home"
    val template = if (home) homeTemplates14 else gymTemplates14
    return split.zip(template).mapNotNull { (day, ids) ->
        val moves = ids.mapNotNull { byCode["rg"+it.toString().padStart(3,'0')] }
            .filter { it.id !in book.hidden && preferences[it.id] != "avoid" && (!home || homeAllowed14(it,homeEquip)) }
            .sortedByDescending { preferences[it.id] == "preferred" }
        if (moves.isEmpty()) null else PlanDay(day,moves.map { Target(it.name,3,10) })
    }
}

internal fun pplWeek14(days: Set<Int>): Map<Int,String>? =
    if (days.size == 3 && days.all { it in 1..7 }) days.sorted().zip(split).toMap() else null

internal fun latestPplDays14(calendar: GymCalendar, today: LocalDate): Set<Int> =
    calendar.week(today.plusDays(1)).let { week ->
        week.keys.takeIf { pplWeek14(it) == week } ?: setOf(1,3,5)
    }

internal fun dailyTarget14(raw: String) = if (raw.isBlank()) 0 else raw.trim().toIntOrNull()?.takeIf { it in 1..50000 }
internal fun glassVolume14(raw: String) = raw.trim().toIntOrNull()?.takeIf { it in 1..2000 }
