package dev.rankedgym

import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TrainingBlock(
    val base: String,
    val start: Long,
    val weeks: List<String>,
    val repeating: Boolean,
    val enabled: Boolean = true,
) {
    fun encode() = Json.encodeToString(this)

    fun slot(plan: List<PlanDay>, day: Long) =
        if (enabled && planJson(plan) == base) weekSlot(day, start, weeks.size, repeating) else null

    fun resolve(plan: List<PlanDay>, day: Long, book: ExerciseBook) =
        slot(plan, day)?.let { parsePlan(weeks[it], book) } ?: plan
}

fun readBlock(raw: String?, book: ExerciseBook): TrainingBlock? {
    if (raw == null) return null
    val b = Json.decodeFromString<TrainingBlock>(raw)
    require(b.start in 0..2932800 && b.weeks.size in 1..12)
    val titles = parsePlan(b.base, book).map { it.title }
    b.weeks.distinct().forEach { require(parsePlan(it, book).map { d -> d.title } == titles) }
    return b
}

fun SharedPreferences.block() = readBlock(getString("block", null), book())

fun GymCalendar.sourceDay(date: LocalDate, title: String?) =
    at(date)?.takeIf { it.title == title }?.source ?: date

fun SharedPreferences.updateTargets(plan: List<PlanDay>, raw: String, date: LocalDate) {
    val b = block()
    val base = plan()
    val i = b?.slot(base, date.toEpochDay())
    if (i != null && b.resolve(base, date.toEpochDay(), book()) == plan) {
        val updated = b.copy(weeks = b.weeks.mapIndexed { j, w -> if (i == j) raw else w })
        edit { putString("block", updated.encode()) }
    } else if (i == null && base == plan) {
        edit {
            putString("priorPlan", getString("plan", null))
            putString("plan", raw)
            if (b != null && b.base == planJson(base))
                putString("block", b.copy(base = raw).encode())
        }
    }
}
