package dev.rankedgym

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarView(
    val schedule: GymCalendar,
    val today: LocalDate,
    val titles: List<String>,
    val done: Map<LocalDate, Set<String>>,
) {
    val compatible = schedule.compatible(titles)
    val next = if (compatible) schedule.next(today, done) else null

    fun planned(day: LocalDate) = if (day < today || compatible) schedule.at(day) else null

    fun free(day: LocalDate) =
        day >= today &&
            schedule.base(day) == null &&
            schedule.at(day) == null &&
            done[day].isNullOrEmpty()

    fun complete(hit: Appointment) = hit.title in done[hit.date].orEmpty()
}

val LocalCalendar = compositionLocalOf<CalendarView> { error("Missing calendar") }
private val green = Color(0xff70dfad)
private val amber = Color(0xffffbc79)

@Composable
private fun locale() = if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru")

@Composable
fun dayLabel(date: LocalDate, today: LocalDate): String {
    val prefix =
        when (date) {
            today -> tr("Сегодня", "Today")
            today.plusDays(1) -> tr("Завтра", "Tomorrow")
            else -> date.format(DateTimeFormatter.ofPattern("EEE", locale()))
        }
    return prefix + " · " + date.format(DateTimeFormatter.ofPattern("d MMM", locale()))
}

@Composable
fun EarlyStart(view: CalendarView, close: () -> Unit, start: () -> Unit) {
    val hit = view.next ?: return
    val prefs = LocalContext.current.prefs()
    Sheet(tr("Начать раньше?", "Start early?"), close) {
        Txt(hit.title + " · " + dayLabel(hit.date, view.today), 17, Accent, true)
        if (view.free(view.today))
            Primary(tr("Перенести на сегодня и начать", "Move to today and start")) {
                prefs.setSchedule(
                    if (hit.source == view.today) view.schedule.undo(hit.source)
                    else view.schedule.change(hit.source, view.today)
                )
                start()
            }
        else
            Txt(
                tr(
                    "Сегодня уже есть запись или запланированное занятие.",
                    "Today already has a logged or scheduled workout.",
                ),
                14,
                Muted,
            )
        Txt(
            tr(
                "Отдельное занятие сохранит исходную дату в плане.",
                "An extra workout keeps the original date on your calendar.",
            ),
            14,
            Muted,
        )
        Pill(tr("Начать отдельно", "Start extra workout")) { start() }
        Pill(tr("Отмена", "Cancel")) { close() }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    selected: LocalDate,
    move: Boolean = false,
    onMonth: (YearMonth) -> Unit,
    select: (LocalDate) -> Unit,
) {
    val view = LocalCalendar.current
    val labels =
        if (LocalEnglish.current) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    val first = month.atDay(1)
    val offset = first.dayOfWeek.value - 1
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Pill("‹") { if (month.year > 1971) onMonth(month.minusMonths(1)) }
        Txt(
            first.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale())).replaceFirstChar {
                it.uppercase()
            },
            16,
            bold = true,
        )
        Pill("›") { if (month.year < 9998) onMonth(month.plusMonths(1)) }
    }
    Column {
        Row(Modifier.fillMaxWidth()) {
            labels.forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Txt(it, 11, Muted, true)
                }
            }
        }
        repeat((offset + month.lengthOfMonth() + 6) / 7) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { col ->
                    val n = week * 7 + col - offset + 1
                    if (n !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else {
                        val date = month.atDay(n)
                        val planned = view.planned(date)
                        val chosen = date == selected
                        val actual = !view.done[date].isNullOrEmpty()
                        val skipped = view.schedule.changes.containsKey(date)
                        val enabled = !move || view.free(date)
                        val marker =
                            when {
                                move -> if (enabled) Accent else Color.Transparent
                                planned != null && !view.complete(planned) ->
                                    if (date < view.today) amber else Accent
                                skipped -> Muted
                                else -> Color.Transparent
                            }
                        val description =
                            date.toString() +
                                " " +
                                (planned?.title ?: "") +
                                " " +
                                view.done[date].orEmpty().joinToString()
                        Column(
                            Modifier.weight(1f)
                                .padding(1.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (chosen) AccentFill else Color.Transparent)
                                .then(
                                    if (chosen || date == view.today)
                                        Modifier.border(1.dp, Accent, RoundedCornerShape(10.dp))
                                    else Modifier
                                )
                                .semantics { contentDescription = description }
                                .clickable(enabled = enabled) { select(date) }
                                .heightIn(min = 42.dp)
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Txt(
                                n.toString(),
                                13,
                                if (!enabled) Line else if(chosen) OnBrand26 else White,
                                true,
                            )
                            Row(
                                Modifier.height(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (actual && !move)
                                    Box(
                                        Modifier.size(5.dp)
                                            .background(if (chosen) OnBrand26 else green, CircleShape)
                                    )
                                if (marker != Color.Transparent)
                                    Box(
                                        Modifier.size(5.dp)
                                            .background(if (chosen) White else marker, CircleShape)
                                    )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekEditor(close: () -> Unit) {
    val v = LocalCalendar.current
    val prefs = LocalContext.current.prefs()
    val initial = v.schedule.week(v.today).filterValues { it in v.titles }
    var week by remember { mutableStateOf(initial) }
    var which by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val days =
        if (LocalEnglish.current)
            listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        else
            listOf(
                "Понедельник",
                "Вторник",
                "Среда",
                "Четверг",
                "Пятница",
                "Суббота",
                "Воскресенье",
            )
    val rest = tr("Отдых", "Rest")
    Sheet(tr("Расписание", "Schedule"), close) {
        Txt(
            tr(
                "Назначь тренировки по дням недели. Пустая неделя возвращает цикл.",
                "Choose a workout for each weekday. An empty week restores rotation.",
            ),
            14,
            Muted,
        )
        WrapActions {
            Pill(tr("Пн · Ср · Пт", "Mon · Wed · Fri")) {
                week =
                    listOf(1, 3, 5).mapIndexed { i, n -> n to v.titles[i % v.titles.size] }.toMap()
            }
            Pill(tr("Вернуть цикл", "Use rotation"), week.isEmpty()) { week = emptyMap() }
        }
        days.forEachIndexed { i, label ->
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Ink)
                    .clickable { which = i + 1 }
                    .padding(12.dp)
            ) {
                Txt(label, 13, Muted)
                Txt(
                    (week[i + 1] ?: rest) + "  ▾",
                    16,
                    if (week.containsKey(i + 1)) Accent else White,
                    true,
                )
            }
        }
        Primary(tr("Сохранить", "Save"), week != v.schedule.week(v.today) || !v.compatible) {
            confirm = true
        }
    }
    if (confirm) {
        Sheet(tr("Изменить расписание?", "Change schedule?"), { confirm = false }) {
            Txt(
                tr(
                    "С сегодняшнего дня новое расписание заменит прежнее, включая будущие пропуски и переносы. Дневник сохранится.",
                    "From today the new schedule replaces the old one, including upcoming skips and moves. Workout history is kept.",
                ),
                14,
                Accent,
            )
            Primary(tr("Подтвердить", "Confirm")) {
                prefs.setSchedule(v.schedule.revise(v.today, week))
                close()
            }
            Pill(tr("Отмена", "Cancel")) { confirm = false }
        }
    }
    which?.let { num ->
        Sheet(days[num - 1], { which = null }) {
            Pill(rest, week[num] == null) {
                week = week - num
                which = null
                confirm = false
            }
            v.titles.forEach { title ->
                Pill(title, week[num] == title) {
                    week = week + (num to title)
                    which = null
                    confirm = false
                }
            }
        }
    }
}

@Composable
fun WorkoutCalendar(close: () -> Unit, start: (String) -> Unit) {
    val view = LocalCalendar.current
    val cal = view.schedule
    val journal = LocalJournal.current
    val prefs = LocalContext.current.prefs()
    val base = prefs.plan()
    var selected by rememberSaveable { mutableStateOf(view.today) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(selected)) }
    var editor by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Appointment?>(null) }
    var skipping by remember { mutableStateOf<Appointment?>(null) }
    fun jump(day: LocalDate) {
        selected = day
        month = YearMonth.from(day)
    }
    val hit = view.planned(selected)
    val source = (hit?.source ?: selected).toEpochDay()
    val block = LocalBlock.current
    val plan = block?.resolve(base, source, LocalBook.current) ?: base
    var missed by remember { mutableStateOf(false) }
    val past =
        if (view.compatible && cal.week(view.today).isNotEmpty())
            cal.missed(view.today, view.done).filter { it.title in view.titles }
        else emptyList()
    val sourceChanged = cal.changes.containsKey(selected)
    val records = journal.history.filter { it.started.day() == selected }
    Sheet(tr("Календарь", "Calendar"), close) {
        WrapActions {
            Pill(tr("Расписание", "Schedule"), true) { editor = true }
            Pill(tr("Сегодня", "Today")) { jump(view.today) }
            Pill(tr("Пропуски · ", "Missed · ") + past.size) { missed = true }
        }
        if (!view.compatible)
            Txt(
                tr(
                    "Обнови расписание для новой программы.",
                    "Update the schedule for your new program.",
                ),
                14,
                amber,
            )
        else if (view.next == null)
            Txt(
                tr(
                    "Сейчас действует цикл. Выбери расписание, чтобы назначить дни.",
                    "Rotation is on. Open Schedule to assign weekdays.",
                ),
                14,
                Muted,
            )
        else
            view.next.let { next ->
                Pill(
                    tr("Далее · ", "Next · ") + dayLabel(next.date, view.today) + " · " + next.title
                ) {
                    jump(next.date)
                }
            }
        MonthGrid(month, selected, onMonth = { jump(it.atDay(1)) }, select = { selected = it })
        WrapActions {
            Txt(tr("● План", "● Planned"), 12, Accent)
            Txt(tr("● Выполнено", "● Logged"), 12, green)
            Txt(tr("● Не отмечено", "● Missed"), 12, amber)
            Txt(tr("● Изменено", "● Changed"), 12, Muted)
        }
        HorizontalDivider(color = Line)
        Txt(selected.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale())), 18, bold = true)
        block?.slot(base, source)?.let {
            Txt(tr("Неделя ", "Week ") + (it + 1) + " / " + block.weeks.size, 14, Accent)
        }
        if (hit != null) {
            val completed = view.complete(hit)
            Txt(
                hit.title +
                    " · " +
                    when {
                        completed -> tr("Выполнено", "Completed")
                        selected < view.today -> tr("Не отмечено", "Missed")
                        else -> tr("По плану", "Scheduled")
                    },
                16,
                if (completed) green else Accent,
                true,
            )
            if (hit.source != selected) Txt(tr("Перенос с ", "Moved from ") + hit.source, 14, Muted)
            if (
                !completed &&
                    view.compatible &&
                    cal.week(view.today).isNotEmpty() &&
                    hit.title in view.titles
            ) {
                if (selected == view.today)
                    Primary(tr("Начать тренировку", "Start workout")) { start(hit.title) }
                WrapActions {
                    Pill(tr("Перенести", "Reschedule")) { moving = hit }
                    Pill(tr("Пропустить", "Skip")) { skipping = hit }
                    if (hit.source != selected)
                        Pill(tr("Отменить перенос", "Undo move")) {
                            prefs.setSchedule(cal.undo(hit.source))
                            jump(hit.source)
                        }
                }
                val book = LocalBook.current
                plan
                    .find { it.title == hit.title }
                    ?.items
                    ?.filter { book.find(it.name)?.id !in book.hidden }
                    ?.forEach { PlanLine(it) }
            }
        } else if (sourceChanged && (selected < view.today || view.compatible)) {
            val destination = cal.changes[selected]
            Txt(
                cal.base(selected).orEmpty() +
                    " · " +
                    (destination?.let { tr("Перенесено на ", "Moved to ") + it }
                        ?: tr("Пропуск", "Skipped")),
                15,
                Muted,
            )
            if (destination != null)
                Pill(tr("К новой дате", "Go to new date")) { jump(destination) }
            if (
                destination == null ||
                    !view.done[destination].orEmpty().contains(cal.base(selected))
            )
                Pill(tr("Отменить изменение", "Undo change")) {
                    prefs.setSchedule(cal.undo(selected))
                }
        } else if (records.isEmpty())
            Txt(tr("Нет запланированных тренировок", "No workout scheduled"), 14, Muted)
        records.forEach { row ->
            HorizontalDivider(color = Line)
            Txt(row.title, 16, green, true)
            val sets = journal.sets.filter { it.session == row.id }
            PairLine(tr("Подходы", "Sets"), sets.size.toString())
            sets.forEach { SetRow(it) }
        }
    }
    if (missed)
        MissedSheet(view, past, { missed = false }) {
            missed = false
            jump(it)
        }
    if (editor) WeekEditor { editor = false }
    skipping?.let { a ->
        Sheet(tr("Пропустить занятие?", "Skip this workout?"), { skipping = null }) {
            Txt(a.title + " · " + a.date)
            Primary(tr("Пропустить", "Skip")) {
                prefs.setSchedule(cal.change(a.source, null))
                jump(a.source)
                skipping = null
            }
            Pill(tr("Отмена", "Cancel")) { skipping = null }
        }
    }
    moving?.let { a ->
        var target by remember { mutableStateOf<LocalDate?>(null) }
        var page by remember { mutableStateOf(YearMonth.from(maxOf(a.date, view.today))) }
        Sheet(tr("Перенос", "Reschedule"), { moving = null }) {
            Txt(a.title + " · " + a.date, 17, bold = true)
            Txt(
                tr(
                    "Выбери свободный день начиная с сегодняшнего.",
                    "Choose an open date from today onward.",
                ),
                14,
                Muted,
            )
            MonthGrid(
                page,
                target ?: a.date,
                true,
                {
                    page = it
                    target = null
                },
                { target = it },
            )
            target?.let { date ->
                Txt(dayLabel(date, view.today) + " · " + date, 15, Accent)
                Primary(tr("Подтвердить перенос", "Confirm move"), view.free(date)) {
                    prefs.setSchedule(cal.change(a.source, date))
                    jump(date)
                    moving = null
                }
            }
        }
    }
}
