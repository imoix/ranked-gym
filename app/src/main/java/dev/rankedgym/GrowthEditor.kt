package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class GrowthRule(
    val doubleMode: Boolean,
    val step: Double,
    val low: Int = 8,
    val high: Int = 12,
    val percentages: List<Int> = emptyList(),
    val start: Long = 0,
    val reserve: Int? = null,
) {
    fun range() = if (doubleMode) low..high else null

    fun valid() =
        step in 0.001..20.0 &&
            low in 1..199 &&
            high in (low + 1)..200 &&
            percentages.size <= 12 &&
            percentages.all { it in 1..100 } &&
            start in 0..2932896 &&
            (reserve == null || reserve in 0..5) &&
            listOf(doubleMode, percentages.isNotEmpty(), reserve != null).count { it } <= 1
}

fun encodeRules(rules: Map<String, GrowthRule>) = Json.encodeToString(rules)

fun decodeRules(raw: String?): Map<String, GrowthRule> {
    if (raw == null) return emptyMap()
    val rules = Json.decodeFromString<Map<String, GrowthRule>>(raw)
    require(rules.all { (id, r) -> id.length in 1..80 && r.valid() })
    return rules
}

@Composable
fun GrowthEditor(
    move: Movement,
    current: GrowthRule?,
    defaultStep: String,
    close: () -> Unit,
    save: (GrowthRule?) -> Unit,
) {
    val today = LocalDate.now()
    var mode by rememberSaveable {
        mutableIntStateOf(
            when {
                current == null || current.doubleMode -> 1
                current.reserve != null -> 3
                current.percentages.isNotEmpty() -> 2
                else -> 0
            }
        )
    }
    val doubleMode = mode == 1
    var percent by rememberSaveable {
        mutableStateOf(current?.percentages?.takeIf { it.isNotEmpty() }?.joinToString(" ") ?: "75")
    }
    var date by rememberSaveable {
        mutableStateOf(
            LocalDate.ofEpochDay(current?.start?.takeIf { it > 0 } ?: today.toEpochDay()).toString()
        )
    }
    var reserve by rememberSaveable { mutableIntStateOf(current?.reserve ?: 2) }
    val parts = percent.trim().split(Regex("""\s+""")).map { it.toIntOrNull() ?: 0 }
    val start = runCatching { LocalDate.parse(date).toEpochDay() }.getOrDefault(-1)
    var step by rememberSaveable { mutableStateOf(current?.step?.inputText() ?: defaultStep) }
    var low by rememberSaveable { mutableStateOf((current?.low ?: 8).toString()) }
    var high by rememberSaveable { mutableStateOf((current?.high ?: 12).toString()) }
    Sheet(tr("Настройка прогрессии", "Progression settings"), close) {
        Txt(move.label(), 18, bold = true)
        Txt(
            tr("Для всех дней с этим упражнением.", "Applies to all days with this exercise."),
            14,
            Muted,
        )
        WrapActions {
            Pill(tr("Линейная", "Linear"), mode == 0) { mode = 0 }
            Pill(tr("Двойная", "Double"), doubleMode) { mode = 1 }
            Pill(tr("% от 1ПМ", "% of 1RM"), mode == 2) { mode = 2 }
            Pill("RIR / RPE", mode == 3) { mode = 3 }
        }
        if (mode == 2) {
            Txt(
                tr(
                    "Берём лучший расчётный 1ПМ последнего занятия этого дня. Один процент на все рабочие подходы. Для цикла введи до 12 недель через пробел.",
                    "Uses the best estimated 1RM from the latest session for this day. One percentage for all work sets. Enter up to 12 weekly values separated by spaces.",
                ),
                14,
                Muted,
            )
            WrapActions {
                listOf("70", "75", "80", "65 70 75 55").forEach { p ->
                    Pill(p.replace(" ", " · ") + "%", p == percent) { percent = p }
                }
            }
            Field(tr("Проценты по неделям", "Weekly percentages"), percent) {
                percent = it.take(60)
            }
            if (parts.size > 1) {
                Field(tr("Начало · ГГГГ-ММ-ДД", "Start · YYYY-MM-DD"), date) { date = it.take(10) }
                Pill(tr("Начать сегодня", "Start today")) { date = today.toString() }
                Txt(
                    tr(
                        "Каждые 7 дней процент меняется. После последней недели цикл повторяется. План меняешь ты.",
                        "The percentage changes every 7 days and the cycle repeats. You confirm plan changes.",
                    ),
                    14,
                    Muted,
                )
            }
            if (move.equipment == "B")
                Txt(
                    tr("Округление вниз по доступным блинам.", "Rounds down to a loadable bar."),
                    14,
                    Accent,
                )
        }
        if (mode == 3) {
            Txt(tr("Целевой запас повторов", "Target reps in reserve"), 16, bold = true)
            WrapActions {
                (0..5).forEach { n ->
                    Pill(if (n == 5) "5+" else n.toString(), reserve == n) { reserve = n }
                }
            }
            Txt(
                tr(
                    "Берём наименьший запас. RPE переводим как 10 − RPE. При недоборе повторов или запаса снижаем вес на шаг. При запасе выше цели и выполненном плане повышаем. Нужны оценки всех рабочих подходов.",
                    "Uses the lowest reserve, with RPE converted as 10 − RPE. Missing reps or reserve lowers the load one step. Exceeding reserve after meeting all goals raises it. Rate all work sets for this mode.",
                ),
                14,
                Muted,
            )
        }
        if (doubleMode) {
            Txt(
                tr(
                    "Добавляем по повтору до верхней границы. Когда все подходы достигнут её, увеличиваем вес и возвращаемся к нижней границе.",
                    "Add one rep up to the maximum. Once every set reaches it, increase weight and return to the minimum.",
                ),
                14,
                Muted,
            )
            WrapActions {
                listOf(6 to 8, 8 to 12, 10 to 15).forEach { (a, b) ->
                    Pill("$a–$b", low == "$a" && high == "$b") {
                        low = "$a"
                        high = "$b"
                    }
                }
            }
            Field(tr("Минимум повторов", "Minimum reps"), low, number = true) { low = it }
            Field(tr("Максимум повторов", "Maximum reps"), high, number = true) { high = it }
        }
        if (mode != 2 || move.equipment != "B")
            Field(
                if (move.dumbbell) tr("Шаг на гантель, кг", "Step per dumbbell, kg")
                else tr("Шаг веса, кг", "Weight step, kg"),
                step,
                number = true,
            ) {
                step = it
            }
        val rule =
            GrowthRule(
                doubleMode,
                if (mode == 2 && move.equipment == "B") 2.5 else step.num() ?: 0.0,
                if (doubleMode) low.toIntOrNull() ?: 0 else 8,
                if (doubleMode) high.toIntOrNull() ?: 0 else 12,
                if (mode == 2) parts else emptyList(),
                if (mode == 2 && parts.size > 1) start else 0,
                if (mode == 3) reserve else null,
            )
        if (!rule.valid() && mode == 2)
            Txt(
                tr(
                    "Проверь дату, шаг и 1–12 целых процентов от 1 до 100.",
                    "Check the date, step and 1–12 whole percentages from 1 to 100.",
                ),
                14,
                Accent,
            )
        else if (!rule.valid())
            Txt(
                tr(
                    "Шаг от 0,001 до 20 кг. Повторы от 1 до 200, максимум выше минимума.",
                    "Step from 0.001 to 20 kg. Reps from 1 to 200, maximum above minimum.",
                ),
                14,
                Accent,
            )
        Primary(tr("Сохранить настройки", "Save settings"), rule.valid()) { save(rule) }
        if (current != null) Pill(tr("Вернуть общий шаг", "Use default step")) { save(null) }
    }
}
