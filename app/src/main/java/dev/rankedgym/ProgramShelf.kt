package dev.rankedgym

import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject

fun planJson(days: List<PlanDay>): String {
    val list = JSONArray()
    days.forEach { day ->
        val items = JSONArray()
        day.items.forEach { t ->
            items.put(
                JSONObject()
                    .put("exercise", t.name)
                    .put("sets", t.sets)
                    .put("reps", t.reps)
                    .put("kg", t.kg)
                    .apply {
                        t.movementId?.let { put("movementId", it) }
                        if (t.steps.isNotEmpty()) {
                            val a = JSONArray()
                            t.steps.forEach { s ->
                                a.put(
                                    JSONObject()
                                        .put("reps", s.reps)
                                        .put("kg", s.kg)
                                        .put("warmup", s.warm)
                                )
                            }
                            put("steps", a)
                        }
                    }
            )
        }
        list.put(JSONObject().put("title", day.title).put("items", items))
    }
    return JSONObject().put("version", 1).put("days", list).toString()
}

fun List<PlanDay>.available(book: ExerciseBook) = all { day ->
    day.items.all {
        val m = it.movementId?.let(book::resolve) ?: book.find(it.name)
        m != null && m.id !in book.hidden
    }
}

fun templates(book: ExerciseBook): List<PlanDay> {
    fun day(title: String, vararg ids: Int) =
        PlanDay(
            title,
            ids.toList().mapNotNull { code ->
                val m = checkNotNull(book.resolve("rg" + code.toString().padStart(3, '0')))
                if (m.id in book.hidden) null else Target(m.name, 3, 10, movementId = m.id)
            },
        )
    return listOf(
            day("Push", 1, 2, 6, 7, 10),
            day("Pull", 19, 21, 8, 14, 15),
            day("Legs", 29, 33, 30, 34, 36),
            day("Upper", 1, 19, 6, 21, 14, 10),
            day("Lower", 29, 28, 31, 34, 37),
            day("Full Body", 29, 1, 21, 33, 6, 24),
        )
        .filter { it.items.isNotEmpty() }
}

@Serializable
data class ProgramShelf(
    val programs: Map<String, String> = emptyMap(),
    val days: Map<String, String> = emptyMap(),
) {
    fun checkValid(book: ExerciseBook) {
        fun checkName(name: String) =
            require(name.isNotBlank() && name.length <= 40 && name.none { it.isISOControl() })
        programs.forEach { (n, raw) ->
            checkName(n)
            parsePlan(raw, book)
        }
        days.forEach { (n, raw) ->
            checkName(n)
            require(parsePlan(raw, book).size == 1)
        }
    }

    fun encode(book: ExerciseBook): String {
        checkValid(book)
        return Json.encodeToString(this)
    }
}

fun readShelf(raw: String?, book: ExerciseBook): ProgramShelf =
    if (raw == null) ProgramShelf()
    else Json.decodeFromString<ProgramShelf>(raw).also { it.checkValid(book) }
