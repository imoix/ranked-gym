package dev.rankedgym

import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.LocalDate
import org.json.JSONObject

fun GymCalendar.encodeCalendar(): String {
    val rules = JSONObject()
    val edits = JSONObject()
    weeks.forEach { (day, map) ->
        val week = JSONObject()
        map.forEach { (number, name) -> week.put(number.toString(), name) }
        rules.put(day.toString(), week)
    }
    changes.forEach { (from, to) -> edits.put(from.toString(), to?.toString() ?: "") }
    return JSONObject().put("version", 1).put("weeks", rules).put("changes", edits).toString()
}

fun decodeCalendar(raw: String?): GymCalendar {
    if (raw == null) return GymCalendar()
    val root = JSONObject(raw)
    require(root.get("version") == 1)
    val rules = root.getJSONObject("weeks")
    val changes = root.getJSONObject("changes")
    fun parse(s: String) = LocalDate.parse(s).also { require(it.year in 1970..9999) }
    return GymCalendar(
        rules.keys().asSequence().associate { day ->
            val week = rules.getJSONObject(day)
            parse(day) to
                week.keys().asSequence().associate { n -> n.toInt() to (week.get(n) as String) }
        },
        changes.keys().asSequence().associate { day ->
            val to = changes.get(day) as String
            parse(day) to if (to.isEmpty()) null else parse(to)
        },
    )
}

fun SharedPreferences.schedule() = decodeCalendar(getString("schedule", null))

fun SharedPreferences.setSchedule(cal: GymCalendar) {
    edit { putString("schedule", cal.encodeCalendar()) }
}

fun State.finishedDays() =
    history.groupBy { it.started.day() }.mapValues { (_, rows) -> rows.map { it.title }.toSet() }
