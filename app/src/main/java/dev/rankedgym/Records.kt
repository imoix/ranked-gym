package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import java.time.format.DateTimeFormatter

private fun Session.dateText() = started.day().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))

private fun Effort.planAttempt15(): Attempt {
    val projectedKind = when {
        warmup -> SetKind.WARMUP
        assisted || techniqueViolation || !hasValidLoad15() -> SetKind.CLUSTER
        typedLoadJson != null && typedLoad15()?.kind != LoadKind15.EXTERNAL -> SetKind.CLUSTER
        else -> kind
    }
    val usable = projectedKind != SetKind.CLUSTER
    return Attempt(if (usable) rankKg15() else 0.0, if (usable) rankReps15() else 0, projectedKind, rir, rpe)
}

private fun Effort.recordAttempt15(): Attempt? {
    if (warmup || assisted || techniqueViolation || !hasValidLoad15()) return null
    val seconds = holdSeconds15()
    if (seconds != null) return Attempt(0.0, seconds, SetKind.HOLD, rir, rpe)
    if (!loadStrength15() || rankReps15() == 0) return null
    return Attempt(rankKg15(), rankReps15(), kind, rir, rpe)
}

internal data class Achievement(
    val name: String,
    val exercise: Movement?,
    val session: Session,
    val result: PersonalBest,
    val loadKind: LoadKind15? = null,
)

internal fun State.achievements(book: ExerciseBook, selected: Movement?): List<Achievement> {
    val days = history.associateBy { it.id }
    val movements = book.all.associateBy { it.id }
    val groups = complete
        .filterNot { it.assisted || it.techniqueViolation || !it.hasValidLoad15() }
        .groupBy {
            val id = it.movementId ?: book.find(it.name)?.id ?: it.name
            id to (it.typedLoad15()?.kind ?: if (it.kind == SetKind.HOLD) LoadKind15.HOLD else LoadKind15.EXTERNAL)
        }
    return groups
        .flatMap { (key, rows) ->
            val (id, loadKind) = key
            val m = movements[id]
            if (id == "rg117" || (selected != null && selected.id != id)) return@flatMap emptyList()
            val bySession = rows.groupBy { it.session }
            val dates = bySession.keys.map { days.getValue(it) }.sortedBy { it.started }
            records(dates.map { bySession.getValue(it.id).mapNotNull(Effort::recordAttempt15) })
                .filterNot { it.type == Best.WEIGHT && it.value <= 0.0 }
                .map { Achievement(rows.first().name, m, dates[it.index], it, loadKind) }
        }
        .sortedByDescending { it.session.started }
}

@Composable
private fun Best.title() =
    when (this) {
        Best.WEIGHT -> tr("Вес", "Weight")
        Best.REPS -> tr("Повторы", "Reps")
        Best.ESTIMATE -> tr("Расчётный 1ПМ", "Estimated 1RM")
        Best.SECONDS -> tr("Удержание", "Hold")
    }

@Composable
private fun Best.format(value: Double) =
    value.inputText() +
        when (this) {
            Best.REPS -> ""
            Best.SECONDS -> tr(" с", " s")
            else -> tr(" кг", " kg")
        }

@Composable
fun RecordLog(s: State, m: Movement? = null, close: () -> Unit) {
    val book = LocalBook.current
    val all = remember(s, book, m) { s.achievements(book, m) }
    var filter by rememberSaveable { mutableStateOf<Best?>(null) }
    var limit by rememberSaveable(filter) { mutableIntStateOf(15) }
    val shown = remember(all, filter) { all.filter { filter == null || it.result.type == filter } }
    Sheet(tr("Личные рекорды", "Personal records"), close) {
        if (m != null) Txt(m.label(), 18, Accent, true)
        if (all.isEmpty())
            Txt(
                tr(
                    "Пока нет подходящих рабочих подходов в завершённых тренировках.",
                    "No eligible work sets in finished workouts yet.",
                ),
                15,
                Muted,
            )
        else {
            Txt(
                tr(
                    "Первая отметка задаёт исходный результат. Дальше видны только улучшения.",
                    "The first entry is your baseline. Only improvements follow.",
                ),
                14,
                Muted,
            )
            WrapActions {
                Pill(tr("Все", "All"), filter == null) { filter = null }
                Best.entries
                    .filter { type -> all.any { it.result.type == type } }
                    .forEach { type -> Pill(type.title(), filter == type) { filter = type } }
            }
            shown
                .take(limit)
                .groupBy { it.session }
                .forEach { (day, items) ->
                    Txt(day.dateText() + "  ·  " + day.title, 15, Muted, true)
                    items
                        .groupBy { it.exercise?.id ?: it.name }
                        .values
                        .forEach { marks ->
                            val move = marks.first().exercise
                            Panel {
                                if (m == null)
                                    Txt(move?.label() ?: marks.first().name, 17, bold = true)
                                if (move?.dumbbell == true)
                                    Txt(tr("Вес одной гантели", "Per dumbbell"), 13, Muted)
                                marks.forEach { entry ->
                                    val b = entry.result
                                    val a = b.source
                                    PairLine(b.type.title(), b.type.format(b.value), true)
                                    val old =
                                        b.previous?.let {
                                            tr("Было ", "Was ") + b.type.format(it) + " · "
                                        } ?: tr("Старт · ", "Baseline · ")
                                    val set = when {
                                        a.kind == SetKind.HOLD -> a.reps.toString() + tr(" с", " s")
                                        a.kg == 0.0 -> a.reps.toString() + tr(" повт.", " reps")
                                        else -> a.kg.inputText() + tr(" кг × ", " kg × ") + a.reps
                                    }
                                    if (entry.loadKind in listOf(LoadKind15.BODYWEIGHT, LoadKind15.BODY_PLUS_EXTERNAL))
                                        entry.loadKind?.let { Txt(loadKindLabel15(it), 13, Muted) }
                                    Txt(old + set, 14, Muted)
                                }
                            }
                        }
                }
            if (limit < shown.size) Pill(tr("Показать ещё", "Show more")) { limit += 15 }
        }
    }
}

@Composable
private fun Block.explanation() =
    when (this) {
        Block.RATING ->
            tr(
                "Для расчёта нужны RIR или RPE каждого рабочего подхода.",
                "Rate each work set with RIR or RPE for this calculation.",
            )
        Block.REFERENCE ->
            tr(
                "Нужен рабочий подход с весом на 1–12 повторов.",
                "Log a weighted work set of 1–12 reps.",
            )
        Block.FUTURE -> tr("Цикл ещё не начался.", "Cycle has not started yet.")
        Block.SMALL ->
            tr(
                "Нет доступного веса. Проверь шаг, процент и гриф.",
                "No usable weight. Check the step, percentage and bar.",
            )
        Block.HOLD -> tr("Оставить текущие цели.", "Keep current targets.")
        Block.RANGE -> tr("Проверь диапазон повторов.", "Check your rep range.")
        Block.STEP -> tr("Введи шаг от 0,001 до 20 кг.", "Enter a step from 0.001 to 20 kg.")
        Block.COUNT -> tr("Число подходов отличается от плана.", "Set count differs from the plan.")
        Block.KIND ->
            tr("Нужны обычные рабочие подходы с весом.", "Requires standard weighted work sets.")
        Block.MISSED ->
            tr(
                "Текущая цель по весу или повторам ещё не выполнена.",
                "Current weight or rep target not met yet.",
            )
        Block.LOAD ->
            tr(
                "Нет сборки в пределах шага. Проверь блины.",
                "No load within this step. Check your plates.",
            )
        Block.EMPTY -> tr("Нет рабочих подходов в этом занятии.", "No work sets in this session.")
        Block.LIMIT -> tr("Вес за пределами диапазона.", "Weight outside the supported range.")
    }

@Composable
fun Growth(s: State, plan: List<PlanDay>, effectiveDate: java.time.LocalDate, close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val book = LocalBook.current
    val recent = s.history.filter { it.repeatId == null }
    var title by rememberSaveable {
        mutableStateOf(
            recent.firstOrNull { session -> plan.any { it.title == session.title } }?.title
        )
    }
    val day = plan.find { it.title == title } ?: plan.firstOrNull()
    val last = recent.firstOrNull { it.title == day?.title }
    var step by rememberSaveable { mutableStateOf("2.5") }
    var rules by remember { mutableStateOf(decodeRules(prefs.getString("growth", null))) }
    var editRule by remember { mutableStateOf<Movement?>(null) }
    var pending by remember { mutableStateOf<Target?>(null) }
    val rack = remember { prefs.rack() }
    val rows = remember(s, last) { s.complete.filter { it.session == last?.id } }
    Sheet(tr("Прогрессия", "Progression"), close) {
        if (day == null) {
            Txt(
                tr(
                    "Сначала примени программу в разделе «Мой план».",
                    "Apply a program in My plan first.",
                )
            )
            return@Sheet
        }
        val slot = LocalBlock.current?.slot(prefs.plan(), effectiveDate.toEpochDay())
        if (slot != null)
            Txt(tr("Изменения для недели ", "Changes for week ") + (slot + 1), 15, Accent)
        WrapActions { plan.forEach { d -> Pill(d.title, d == day) { title = d.title } } }
        if (last == null) {
            Txt(
                tr(
                    "Сначала заверши тренировку этого дня по плану.",
                    "Finish a workout for this day first.",
                )
            )
        }
        if (last != null) Txt(last.dateText() + "  ·  " + last.title, 16, Accent, true)
        Txt(
            tr(
                "Общий шаг веса для упражнений без своих настроек. Для гантелей — на одну.",
                "Default weight step for exercises without overrides. Per dumbbell.",
            ),
            14,
            Muted,
        )
        Field(tr("Шаг, кг", "Step, kg"), step, number = true) { step = it }
        WrapActions {
            listOf("0.5", "1", "1.25", "2.5", "5").forEach { n ->
                Pill("+" + n, n == step) { step = n }
            }
        }
        day.items.forEach { t ->
            val move = book.find(t.name) ?: return@forEach
            if (move.id in book.hidden) return@forEach
            val actual =
                remember(rows, move) {
                    rows
                        .filter {
                            it.movementId == move.id ||
                                (it.movementId == null && it.name == move.name)
                        }
                        .map(Effort::planAttempt15)
                }
            val rule = rules[move.id]
            val today = LocalCalendar.current.today.toEpochDay()
            val fractions = rule?.percentages.orEmpty()
            val source = reference(actual)
            val index = cycleIndex(today, rule?.start ?: 0, fractions.size)
            val inventory = rack.takeIf { move.equipment == "B" }
            val result =
                remember(actual, step, t, move, rack, rule, index) {
                    if (move.id == "rg117" || move.defaultKind() == SetKind.HOLD)
                        Proposal(reason = Block.KIND)
                    else if (rule?.reserve != null)
                        regulate(t, actual, rule.reserve, rule.step, inventory)
                    else if (rule != null && fractions.isNotEmpty()) {
                        if (index == null) Proposal(reason = Block.FUTURE)
                        else percentage(t, source, fractions[index], rule.step, inventory)
                    } else
                        propose(
                            t,
                            actual,
                            rule?.step ?: step.num() ?: Double.NaN,
                            if (move.equipment == "B") rack else null,
                            rule?.range(),
                        )
                }
            Panel {
                Txt(move.label(), 17, bold = true)
                Txt(targetText(t), 14, Muted)
                if (move.id != "rg117" && move.defaultKind() != SetKind.HOLD) {
                    val mode =
                        when {
                            rule == null -> tr("Настроить", "Configure")
                            rule.reserve != null -> "RIR " + rule.reserve
                            fractions.isNotEmpty() ->
                                tr("% от 1ПМ", "% of 1RM") +
                                    " · " +
                                    (index?.let { fractions[it].toString() + "%" }
                                        ?: tr("Цикл", "Cycle"))
                            rule.doubleMode ->
                                tr("Двойная", "Double") + " · " + rule.low + "–" + rule.high
                            else -> tr("Линейная", "Linear")
                        }
                    Pill(
                        mode +
                            (rule
                                ?.takeIf { fractions.isEmpty() }
                                ?.let {
                                    (if (it.reserve != null) " · ±" else " · +") +
                                        it.step.inputText() +
                                        tr(" кг", " kg")
                                } ?: ""),
                        rule != null,
                    ) {
                        editRule = move
                    }
                }
                if (rule != null && fractions.isNotEmpty())
                    CycleSummary(rule, source, inventory, today, index)
                if (rule?.reserve != null && actual.isNotEmpty()) {
                    val rated = actual.mapNotNull { it.reserve() }
                    Txt(
                        tr("Оценено ", "Rated ") +
                            rated.size +
                            "/" +
                            actual.size +
                            (rated.minOrNull()?.let { " · min RIR " + it } ?: ""),
                        14,
                        Muted,
                    )
                }
                result.reason?.let { Txt(it.explanation(), 14, Muted) }
                result.target?.let { next ->
                    val heavier =
                        next.expanded().filterNot { it.warm }.first().kg!! > actual.first().kg
                    Txt(
                        if (fractions.isNotEmpty()) tr("Цели по проценту", "Percentage targets")
                        else if (rule?.reserve != null && !heavier)
                            tr("Снизить вес", "Decrease weight")
                        else if (heavier) tr("Увеличить вес", "Increase weight")
                        else tr("Добавить повторы", "Add reps"),
                        15,
                        Accent,
                        true,
                    )
                    if (
                        (heavier || rule?.reserve != null || fractions.isNotEmpty()) &&
                            move.equipment == "B" &&
                            !prefs.contains("rack")
                    )
                        Txt(
                            tr(
                                "Использован пример набора блинов.",
                                "Using sample plate inventory.",
                            ),
                            14,
                            Accent,
                        )
                    next
                        .expanded()
                        .filterNot { it.warm }
                        .forEachIndexed { i, g ->
                            val a = actual.getOrNull(i)
                            PairLine(
                                if (fractions.isNotEmpty()) tr("Подход ", "Set ") + (i + 1)
                                else a!!.kg.inputText() + " × " + a.reps + "   →",
                                g.kg!!.inputText() + tr(" кг × ", " kg × ") + g.reps,
                                true,
                            )
                        }
                    Primary(tr("Проверить изменение", "Review change")) { pending = next }
                }
            }
        }
        editRule?.let { m ->
            GrowthEditor(m, rules[m.id], step, { editRule = null }) { value ->
                val updated = if (value == null) rules - m.id else rules + (m.id to value)
                prefs.edit { putString("growth", encodeRules(updated)) }
                rules = updated
                editRule = null
            }
        }
        val next = pending
        if (next != null) {
            val changed = plan.map { d ->
                if (d != day) d
                else d.copy(items = d.items.map { if (it.name == next.name) next else it })
            }
            val raw = planJson(changed)
            val valid = runCatching { parsePlan(raw, book) == changed }.getOrDefault(false)
            Sheet(tr("Обновить план?", "Update plan?"), { pending = null }) {
                Txt(day.title, 16, Accent, true)
                Txt(tr("Сейчас", "Current"), 14, Muted)
                PlanLine(day.items.first { it.name == next.name })
                Txt(tr("Новая цель", "New target"), 14, Accent, true)
                PlanLine(next)
                if (!valid)
                    Txt(
                        tr(
                            "Не удалось проверить новый план.",
                            "Could not validate the updated plan.",
                        ),
                        14,
                        Accent,
                    )
                Primary(tr("Подтвердить", "Confirm"), valid) {
                    prefs.updateTargets(plan, raw, effectiveDate)
                    close()
                }
                Pill(tr("Отмена", "Cancel")) { pending = null }
            }
        }
    }
}
