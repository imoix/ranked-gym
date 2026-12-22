package dev.rankedgym

import android.content.SharedPreferences
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import org.json.JSONObject

val samplePlan =
    """{"version":1,"days":[{"title":"Push","items":[{"exercise":"Bench press","sets":3,"reps":8}]}]}"""

fun parsePlan(text: String, book: ExerciseBook = ExerciseBook()): List<PlanDay> {
    require(text.length <= 50000)
    val root =
        JSONObject(
            text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        )
    require(root.get("version") == 1)
    val days = root.getJSONArray("days")
    require(days.length() in 1..31)
    val titles = mutableSetOf<String>()
    return List(days.length()) { index ->
        val day = days.getJSONObject(index)
        val title = (day.get("title") as String).trim()
        require(title.length in 1..40 && title.none { it.isISOControl() } && titles.add(title))
        val items = day.getJSONArray("items")
        require(items.length() in 1..30)
        val names = mutableSetOf<String>()
        PlanDay(
            title,
            List(items.length()) { i ->
                val e = items.getJSONObject(i)
                val name = (e.get("exercise") as String).trim()
                val requested = if (e.has("movementId") && !e.isNull("movementId"))
                    (e.get("movementId") as String).trim() else null
                val move = if (requested != null) book.resolve(requested) else book.find(name)
                if (move == null) throw UnknownExercise((requested ?: name).take(70))
                val sets = e.get("sets") as Int
                val reps = e.get("reps") as Int
                val kg =
                    if (e.has("kg") && !e.isNull("kg")) (e.get("kg") as Number).toDouble() else null
                val steps =
                    if (e.has("steps")) {
                        val array = e.getJSONArray("steps")
                        require(array.length() in 1..28)
                        List(array.length()) { j ->
                            val row = array.getJSONObject(j)
                            SetGoal(
                                row.get("reps") as Int,
                                if (row.isNull("kg") || !row.has("kg")) null
                                else (row.get("kg") as Number).toDouble(),
                                if (row.has("warmup")) row.get("warmup") as Boolean else false,
                            )
                        }
                    } else emptyList()
                val target = Target(move.name, sets, reps, kg, steps, move.id)
                require(target.valid() && names.add(move.id))
                target
            },
        )
    }
}

class UnknownExercise(name: String) : IllegalArgumentException(name)

fun SharedPreferences.plan() = runCatching {
    parsePlan(getString("plan", "").orEmpty(), book())
}
    .getOrDefault(emptyList())

@Composable
fun PlanEditor(onLoad: ((List<PlanDay>) -> Unit)? = null, close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    var text by rememberSaveable { mutableStateOf(prefs.getString("plan", null) ?: samplePlan) }
    val book = LocalBook.current
    val result = remember(text, book) { runCatching { parsePlan(text, book) } }
    Sheet(tr("План из ChatGPT", "ChatGPT plan"), close) {
        Txt(
            tr(
                "Вставь JSON из ответа. При сохранении текущий план заменится. История тренировок останется.",
                "Paste the JSON response. Saving replaces the current plan and keeps your workout history.",
            ),
            14,
            Muted,
        )
        Field("JSON", text, multiline = true) { text = it }
        Strip {
            Pill(tr("Очистить поле", "Clear")) { text = "" }
            Pill(tr("Пример", "Example")) { text = samplePlan }
            if (prefs.contains("priorPlan"))
                Pill(tr("Предыдущий план", "Previous plan")) {
                    text = prefs.getString("priorPlan", "").orEmpty()
                }
        }
        val problem = result.exceptionOrNull()
        if (problem is UnknownExercise)
            Txt(tr("Неизвестное упражнение: ", "Unknown exercise: ") + problem.message, 14, Accent)
        else if (problem != null)
            Txt(
                tr(
                    "Проверь JSON, уникальность дней и упражнений, число подходов (1–20) и повторов (1–200).",
                    "Check JSON, unique day titles, distinct movements, sets (1–20) and reps (1–200).",
                ),
                14,
                Accent,
            )
        result.getOrNull()?.forEach { day ->
            Txt(day.title, 18, bold = true)
            day.items.forEach { e ->
                PlanLine(e)
            }
        }
        val allowed = result.getOrNull()?.available(book) == true
        if (result.isSuccess && !allowed)
            Txt(
                tr(
                    "В плане есть исключённые упражнения. Исправь их в конструкторе.",
                    "Excluded exercises found. Replace them in the builder.",
                ),
                14,
                Accent,
            )
        if (onLoad != null)
            Primary(tr("В конструктор", "Load in builder"), result.isSuccess) {
                onLoad(result.getOrThrow())
                close()
            }
        else
            Primary(tr("Применить план", "Apply plan"), allowed) {
                prefs
                    .edit()
                    .putString("priorPlan", prefs.getString("plan", null))
                    .putString("plan", text)
                    .apply()
                close()
            }
        if (onLoad == null && prefs.contains("plan"))
            Pill(tr("Вернуть цикл PPL", "Restore PPL")) {
                prefs
                    .edit()
                    .putString("priorPlan", prefs.getString("plan", null))
                    .remove("plan")
                    .apply()
                close()
            }
    }
}
