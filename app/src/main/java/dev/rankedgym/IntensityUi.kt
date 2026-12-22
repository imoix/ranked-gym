package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun CycleSummary(rule: GrowthRule, source: Attempt?, rack: Rack?, today: Long, index: Int?) {
    if (source != null)
        Txt(
            source.kg.inputText() +
                " × " +
                source.reps +
                "   ·   " +
                tr("1ПМ ≈ ", "1RM ≈ ") +
                Metrics.maxKg(source.kg, source.reps)!!.fmt() +
                tr(" кг", " kg"),
            15,
            Accent,
            true,
        )
    val weeks = rule.percentages
    val base = if (index == null) rule.start else today - (today - rule.start) % (weeks.size * 7)
    val weights =
        remember(rule, source, rack) {
            weeks.map { p -> source?.let { percentLoad(it, p, rule.step, rack) } }
        }
    if (weeks.size > 1) {
        Txt(tr("Цикл по текущей оценке", "Cycle at current estimate"), 14, Muted)
        weeks.forEachIndexed { i, p ->
            val date =
                LocalDate.ofEpochDay(base + i * 7).format(DateTimeFormatter.ofPattern("dd.MM.yy"))
            PairLine(
                (if (i == index) "● " else "") + date + "  ·  " + p + "%",
                weights[i]?.inputText()?.plus(tr(" кг", " kg")) ?: "—",
                i == index,
            )
        }
    }
    if (rack == null) Txt(tr("Шаг ", "Step ") + rule.step.inputText() + tr(" кг", " kg"), 14, Muted)
}

@Composable
fun MaxCalculator(close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    var weight by rememberSaveable { mutableStateOf("") }
    var reps by rememberSaveable { mutableStateOf("") }
    var pct by rememberSaveable { mutableStateOf("75") }
    var step by rememberSaveable { mutableStateOf("2.5") }
    var bar by rememberSaveable { mutableStateOf(true) }
    var show by rememberSaveable { mutableStateOf<String?>(null) }
    val inventory = if (bar) prefs.rack() else null
    Sheet(tr("Калькулятор 1ПМ", "1RM calculator"), close) {
        Txt(
            tr(
                "Введи результат одного рабочего подхода. Расчёт не записывается в дневник.",
                "Enter one work set. This calculation stays out of your journal.",
            ),
            14,
            Muted,
        )
        Field(tr("Вес, кг", "Weight, kg"), weight, number = true) { weight = it }
        Field(tr("Повторы · 1–12", "Reps · 1–12"), reps, number = true) { reps = it }
        val a = Attempt(weight.num() ?: 0.0, reps.toIntOrNull() ?: 0, SetKind.WORK)
        val max = Metrics.maxKg(a.kg, a.reps)
        if (max == null || a.kg > 2000) {
            if (weight.isNotBlank() && reps.isNotBlank())
                Txt(
                    tr(
                        "Укажи вес до 2000 кг и 1–12 повторов.",
                        "Enter a positive weight up to 2000 kg and 1–12 reps.",
                    ),
                    14,
                    Accent,
                )
            return@Sheet
        }
        Panel {
            Txt(tr("Расчётный 1ПМ", "Estimated 1RM"), 14, Muted)
            Txt(max.fmt() + tr(" кг", " kg"), 28, Accent, true)
        }
        WrapActions {
            Pill(tr("Штанга", "Barbell"), bar) { bar = true }
            Pill(tr("Другой вес", "Other load"), !bar) { bar = false }
        }
        if (!bar) Field(tr("Шаг веса, кг", "Weight step, kg"), step, number = true) { step = it }
        else Pill(tr("Гриф и блины", "Bar and plates")) { show = "" }
        if (bar && !prefs.contains("rack"))
            Txt(tr("Использован пример набора блинов.", "Using sample plate inventory."), 14, Muted)
        Field(tr("Процент · 1–100", "Percent · 1–100"), pct, number = true) { pct = it }
        val p = pct.toIntOrNull() ?: 0
        val grid =
            remember(a, inventory, p, step) {
                (listOf(p, 50, 60, 70, 75, 80, 85, 90, 95, 100)).distinct().associateWith {
                    percentLoad(a, it, if (bar) 2.5 else step.num() ?: 0.0, inventory)
                }
            }
        val kg = grid[p]
        if (kg == null)
            Txt(
                tr(
                    "Проверь процент, шаг и доступный вес.",
                    "Check percentage, step and equipment.",
                ),
                14,
                Accent,
            )
        else {
            PairLine("$p%", kg.inputText() + tr(" кг", " kg"), true)
            if (bar) Primary(tr("Показать блины", "Show plates")) { show = kg.inputText() }
        }
        Txt(tr("Округление вниз", "Rounded down"), 14, Muted)
        grid
            .filterKeys { it != p }
            .forEach { (percent, value) ->
                PairLine("$percent%", value?.inputText()?.plus(tr(" кг", " kg")) ?: "—")
            }
    }
    show?.let { Plates(it, { show = null }) }
}
