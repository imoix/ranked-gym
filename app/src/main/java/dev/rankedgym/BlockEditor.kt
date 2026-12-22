package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import java.time.LocalDate

val LocalBlock = compositionLocalOf<TrainingBlock?> { null }

@Composable
fun BlockEditor(base: List<PlanDay>, saved: TrainingBlock?, close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val book = LocalBook.current
    val today = LocalCalendar.current.today
    val original = remember(base) { planJson(base) }
    if (base.isEmpty() || original.length > 50000) {
        Sheet(tr("Блоки программы", "Training blocks"), close) {
            Txt(
                if (base.isEmpty())
                    tr(
                        "Сначала примени программу в разделе «Мой план».",
                        "Apply a program in My plan first.",
                    )
                else tr("Уменьши размер плана.", "Reduce plan size.")
            )
        }
        return
    }
    val current = saved?.takeIf { it.base == original }
    var weeks by rememberSaveable { mutableStateOf(current?.weeks ?: listOf(original)) }
    var start by rememberSaveable {
        mutableStateOf(
            current?.start?.let { LocalDate.ofEpochDay(it) }?.toString() ?: today.toString()
        )
    }
    val date = runCatching {
        LocalDate.parse(start)
    }
        .getOrNull()
        ?.takeIf { it.toEpochDay() in 0..2932800 }
    var loop by rememberSaveable { mutableStateOf(current?.repeating ?: false) }
    var index by rememberSaveable {
        mutableIntStateOf(current?.slot(base, today.toEpochDay()) ?: 0)
    }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var review by remember { mutableStateOf(false) }
    var pause by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val plans = remember(weeks, book) { weeks.map { parsePlan(it, book) } }
    val active = plans[index]
    val draft = TrainingBlock(original, date?.toEpochDay() ?: -1, weeks, loop)
    val valid = date != null && plans.all { it.available(book) } && original.length <= 50000
    fun exit() {
        if (
            weeks != (current?.weeks ?: listOf(original)) ||
                loop != (current?.repeating ?: false) ||
                start != (current?.start?.let { LocalDate.ofEpochDay(it) } ?: today).toString()
        )
            discard = true
        else close()
    }
    fun add(raw: String) {
        weeks = weeks + raw
        index = weeks.lastIndex
    }
    Sheet(tr("Блоки программы", "Training blocks"), ::exit) {
        if (saved != null && current == null)
            Txt(
                tr(
                    "Основной план изменился. Старый блок приостановлен. Новый заменит его после подтверждения.",
                    "Base plan changed. The previous block is paused until you restore that plan or replace the block.",
                ),
                14,
                Accent,
            )
        if (current != null && !current.enabled)
            Txt(tr("Блок приостановлен", "Block paused"), 14, Accent)
        Txt(
            tr(
                "Каждая неделя длится 7 дней. Названия дней связаны с календарём. Изменения в «Мой план» могут приостановить блок.",
                "Each week lasts 7 days. Day names match the calendar. Editing My plan can pause this block.",
            ),
            14,
            Muted,
        )
        Field(tr("Начало · ГГГГ-ММ-ДД", "Start · YYYY-MM-DD"), start) { start = it.take(10) }
        WrapActions {
            Pill(tr("Сегодня", "Today")) { start = today.toString() }
            Pill(tr("Один раз", "Once"), !loop) { loop = false }
            Pill(tr("Повторять", "Repeat"), loop) { loop = true }
        }
        Txt(tr("Недели · ", "Weeks · ") + weeks.size + " / 12", 16, Accent, true)
        WrapActions {
            weeks.indices.forEach { i -> Pill((i + 1).toString(), index == i) { index = i } }
        }
        Panel {
            Txt(
                tr("Неделя ", "Week ") +
                    (index + 1) +
                    (date?.let { "  ·  " + it.plusWeeks(index.toLong()) } ?: ""),
                17,
                bold = true,
            )
            PairLine(tr("Рабочие подходы", "Work sets"), active.workCount().toString(), true)
            WrapActions {
                if (weeks.size < 12) {
                    Pill(tr("+ Копия", "+ Copy")) { add(weeks[index]) }
                    Pill(tr("+ Разгрузка", "+ Deload")) { add(planJson(active.deload())) }
                    Pill(tr("+ Из плана", "+ Base week")) { add(original) }
                }
                if (index > 0)
                    Pill("←") {
                        weeks = weeks.moved(index, index - 1)
                        index--
                    }
                if (index < weeks.lastIndex)
                    Pill("→") {
                        weeks = weeks.moved(index, index + 1)
                        index++
                    }
                if (weeks.size > 1)
                    Pill(tr("Убрать", "Remove")) {
                        weeks = weeks.filterIndexed { i, _ -> i != index }
                        index = minOf(index, weeks.lastIndex)
                    }
            }
            Txt(
                tr(
                    "Разгрузка добавит в конец копию выбранной недели с половиной рабочих подходов, округляя вверх.",
                    "Deload appends a copy of this week with half the work sets, rounded up.",
                ),
                13,
                Muted,
            )
        }
        if (!valid)
            Txt(
                tr(
                    "Проверь дату и замени скрытые упражнения.",
                    "Check the date and replace hidden exercises.",
                ),
                14,
                Accent,
            )
        Primary(tr("Проверить блок", "Review block"), valid) { review = true }
        if (current?.enabled == true) Pill(tr("Приостановить", "Pause block")) { pause = true }
        active.forEachIndexed { i, d ->
            Pill(
                d.title +
                    " · " +
                    d.items.sumOf { it.sets } +
                    tr(" подх. · Изменить", " sets · Edit")
            ) {
                editing = i
            }
        }
    }
    editing?.let { i ->
        DayBuilder(
            active[i],
            emptyList(),
            { editing = null },
            { _, _ -> },
            emptySet(),
            locked = true,
            fits = { candidate ->
                planJson(active.mapIndexed { j, d -> if (i == j) candidate else d }).length <= 50000
            },
        ) { day ->
            val raw = planJson(active.mapIndexed { j, d -> if (j == i) day else d })
            weeks = weeks.mapIndexed { j, w -> if (j == index) raw else w }
            editing = null
        }
    }
    if (review && date != null)
        Sheet(tr("Обзор блока", "Block overview"), { review = false }) {
            Txt(
                if (loop) tr("Цикл повторяется", "Repeating cycle")
                else
                    tr("Возврат к плану с ", "Base plan resumes ") +
                        date.plusWeeks(weeks.size.toLong()),
                15,
                Accent,
            )
            plans.forEachIndexed { i, days ->
                Panel {
                    Txt(
                        tr("Неделя ", "Week ") + (i + 1) + " · " + date.plusWeeks(i.toLong()),
                        16,
                        bold = true,
                    )
                    PairLine(
                        tr("Всего подходов", "Total work sets"),
                        days.workCount().toString(),
                        true,
                    )
                    days.forEach { d -> PairLine(d.title, d.items.sumOf { it.sets }.toString()) }
                }
            }
            Primary(tr("Применить блок", "Apply block"), valid) {
                prefs.edit { putString("block", draft.encode()) }
                close()
            }
        }
    if (pause || discard)
        Sheet(
            tr("Подтверждение", "Confirm"),
            {
                pause = false
                discard = false
            },
        ) {
            Txt(
                if (pause)
                    tr(
                        "Вернуться к основному плану? Сохранённые недели останутся.",
                        "Return to the base plan and keep saved weeks?",
                    )
                else tr("Закрыть без сохранения?", "Discard changes?")
            )
            Primary(tr("Подтвердить", "Confirm")) {
                if (pause && saved != null)
                    prefs.edit { putString("block", saved.copy(enabled = false).encode()) }
                close()
            }
            Pill(tr("Назад", "Back")) {
                pause = false
                discard = false
            }
        }
}

@Composable
fun MissedSheet(
    view: CalendarView,
    past: List<Appointment>,
    close: () -> Unit,
    jump: (LocalDate) -> Unit,
) {
    val prefs = LocalContext.current.prefs()
    val free = view.schedule.openDate(view.today, view.done)
    var selected by remember { mutableStateOf<Appointment?>(null) }
    var move by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(prefs.contains("missChoice")) }
    Sheet(tr("Пропуски", "Missed sessions"), close) {
        Txt(
            tr(
                "Неотмеченные занятия за 28 дней. Перенос сохраняет цели исходной недели.",
                "Unlogged sessions in the last 28 days. Moving keeps the original week's targets.",
            ),
            14,
            Muted,
        )
        if (past.isEmpty()) Txt(tr("Нет пропущенных занятий.", "No missed sessions."))
        past.forEach { a ->
            Pill(a.title + " · " + a.date) {
                selected = a
                move = prefs.getString("missChoice", null) == "move" && free != null
            }
        }
    }
    selected?.let { a ->
        Sheet(a.title, { selected = null }) {
            Txt(a.date.toString())
            WrapActions {
                Pill(tr("Пропустить", "Skip"), !move) { move = false }
                if (free != null) Pill(tr("Перенести на ", "Move to ") + free, move) { move = true }
            }
            if (free == null)
                Txt(
                    tr("В ближайшие 28 дней нет свободной даты.", "No open date within 28 days."),
                    14,
                    Muted,
                )
            Pill((if (keep) "✓ " else "") + tr("Запомнить выбор", "Remember choice"), keep) {
                keep = !keep
            }
            Txt(
                tr(
                    "Изменение можно отменить в календаре на исходной дате.",
                    "Undo in the calendar on the original date.",
                ),
                14,
                Muted,
            )
            Primary(tr("Подтвердить", "Confirm"), a in past && (!move || free != null)) {
                val dest = if (move) free else null
                prefs.edit {
                    putString("schedule", view.schedule.change(a.source, dest).encodeCalendar())
                    if (keep) putString("missChoice", if (move) "move" else "skip")
                    else remove("missChoice")
                }
                jump(dest ?: a.source)
            }
        }
    }
}
