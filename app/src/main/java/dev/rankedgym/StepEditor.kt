package dev.rankedgym

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext

@Composable
fun goalText(g: SetGoal, hold: Boolean = false): String {
    val unit = if (hold) tr(" с", " s") else tr(" повт.", " reps")
    return (if (g.warm) tr("Разминка", "Warm-up") else tr("Рабочий", "Work")) +
        " · " +
        (g.kg?.let { it.inputText() + tr(" кг × ", " kg × ") } ?: "") +
        g.reps +
        unit
}

@Composable
fun IndividualTargets(t: Target, m: Movement, close: () -> Unit, save: (Target) -> Unit) {
    var steps by rememberSaveable { mutableStateOf(t.expanded()) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var generator by rememberSaveable { mutableStateOf(false) }
    val warm = steps.count { it.warm }
    val work = steps.size - warm
    val hold = m.defaultKind() == SetKind.HOLD
    val first = steps[warm]
    Sheet(tr("По подходам", "Individual sets"), close) {
        Txt(m.label(), 17, Accent, true)
        if (!hold)
            WrapActions {
                if (warm < 8)
                    Pill(tr("+ Разминка", "+ Warm-up")) {
                        steps = listOf(SetGoal(10, null, true)) + steps
                    }
                Pill(tr("Рассчитать разминку", "Calculate warm-up")) { generator = true }
            }
        steps.forEachIndexed { i, row ->
            HorizontalDivider(color = Line)
            Txt("${i+1}   " + goalText(row, hold), 15, if (row.warm) Muted else White, true)
            WrapActions {
                Pill(tr("Изменить", "Edit"), true) { editing = i }
                if (i > 0 && steps[i - 1].warm == row.warm)
                    Pill("↑") { steps = steps.moved(i, i - 1) }
                if (i < steps.lastIndex && steps[i + 1].warm == row.warm)
                    Pill("↓") { steps = steps.moved(i, i + 1) }
                if (if (row.warm) warm < 8 else work < 20)
                    Pill(tr("Копия", "Copy")) {
                        steps = steps.toMutableList().apply { add(i, row) }
                    }
                if (row.warm || work > 1)
                    Pill(tr("Убрать", "Remove")) { steps = steps.filterIndexed { j, _ -> j != i } }
            }
        }
        if (work < 20) Pill(tr("+ Рабочий", "+ Work set")) { steps = steps + steps.last() }
        Primary(tr("Сохранить подходы", "Save sets")) {
            save(Target(t.name, work, first.reps, first.kg, steps))
            close()
        }
    }
    editing?.let { i ->
        val goal = steps[i]
        var weight by rememberSaveable { mutableStateOf(goal.kg?.inputText().orEmpty()) }
        var count by rememberSaveable { mutableStateOf(goal.reps.toString()) }
        var plates by remember { mutableStateOf(false) }
        Sheet(tr("Подход ", "Set ") + (i + 1), { editing = null }) {
            Field(weightTitle(m), weight, number = true) { weight = it }
            if (m.equipment == "B") Pill(tr("Блины", "Plates")) { plates = true }
            Field(countTitle(m.defaultKind(), null), count, number = true) { count = it }
            val changed = SetGoal(count.toIntOrNull() ?: 0, weight.num(), goal.warm)
            Primary(
                tr("Готово", "Done"),
                changed.valid() && (weight.isEmpty() || changed.kg != null),
            ) {
                steps = steps.toMutableList().apply { set(i, changed) }
                editing = null
            }
        }
        if (plates) Plates(weight, { plates = false }) { weight = it.inputText() }
    }
    if (generator)
        WarmupPreview(first, m, { generator = false }) { generated ->
            steps = generated + steps.drop(warm)
            generator = false
        }
}

@Composable
private fun WarmupPreview(
    first: SetGoal,
    m: Movement,
    close: () -> Unit,
    save: (List<SetGoal>) -> Unit,
) {
    val prefs = LocalContext.current.prefs()
    var weight by rememberSaveable { mutableStateOf(first.kg?.inputText().orEmpty()) }
    var percentages by rememberSaveable { mutableStateOf("40 60 80") }
    var count by rememberSaveable { mutableStateOf("5") }
    val bar = m.equipment == "B"
    var plates by remember { mutableStateOf(false) }
    val rack = prefs.rack()
    val values =
        remember(weight, percentages, rack) {
            val w = weight.num() ?: 0.0
            val parts = percentages.trim().split(Regex(" +")).map { it.toIntOrNull() ?: 0 }
            if (w !in 0.001..2000.0 || parts.size !in 1..8 || parts.any { it !in 1..99 })
                emptyList()
            else if (bar) rack.warmups(w, parts)
            else
                parts
                    .sorted()
                    .map { k -> kotlin.math.round(w * k * 10) / 1000 }
                    .distinct()
                    .filter { it > 0 && it < w }
        }
    Sheet(tr("Расчёт разминки", "Warm-up preview"), close) {
        Txt(
            tr(
                "Проценты от введённого веса. Замена только разминочных подходов.",
                "Percentages of the entered weight. Only warm-up sets will be replaced.",
            ),
            14,
            Muted,
        )
        Field(tr("Базовый вес, кг", "Base weight, kg"), weight, number = true) { weight = it }
        Field(tr("Проценты через пробел", "Space-separated percentages"), percentages) {
            percentages = it
        }
        Field(tr("Повторы", "Reps"), count, number = true) { count = it }
        if (bar) Pill(tr("Гриф и блины", "Bar and plates")) { plates = true }
        val reps = count.toIntOrNull() ?: 0
        val goals = values.map { SetGoal(reps, it, true) }
        if (goals.isEmpty() || reps !in 1..200)
            Txt(
                tr(
                    "Проверь вес, проценты 1–99 и доступный инвентарь.",
                    "Check weight, percentages from 1 to 99 and available plates.",
                ),
                14,
                Accent,
            )
        else goals.forEach { Txt(goalText(it), 15, Accent, true) }
        Primary(tr("Применить разминку", "Apply warm-up"), goals.isNotEmpty() && reps in 1..200) {
            save(goals)
        }
    }
    if (plates) Plates(weight, { plates = false })
}
