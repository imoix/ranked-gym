package dev.rankedgym

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RankUiSnapshot(
    val scores: Scores,
    val history: List<Pair<LocalDate, Scores>>,
    val hasOlder: Boolean,
    val recovery: Map<Muscle, RecoveryEstimate13>,
    val movementLabels: Map<String, String>,
    val diaryByGroup: Map<Muscle, String>,
    val bodyDiary: String?,
    val bodyLast: LocalDate?,
    val bodySets: Int,
)

class RankUiTimeline(
    val date: LocalDate,
    val today: LocalDate,
    val snapshot: RankUiSnapshot?,
    val selectDate: (LocalDate) -> Unit,
    val showOlder: () -> Unit,
) {
    val scores: Scores get() = snapshot?.scores ?: Scores(emptyMap(), null)
    val loads: Map<Muscle, Double> get() = scores.groups.mapValues { it.value.load }
    fun paint(mode: Int, muscle: Muscle?) =
        PaintState(mode, muscle, loads, scores.groups, snapshot?.recovery.orEmpty())
}

internal fun rankTimelineDates(workoutDates: Iterable<LocalDate>, selected: LocalDate, shown: Int): Pair<List<LocalDate>, Boolean> {
    val days = (workoutDates.filter { it <= selected } + (0L..7L).map { selected.minusDays(it) })
        .distinct().sortedDescending()
    return days.take(shown) to (days.size > shown)
}

internal fun rankRecoverySets(work: List<Work>, muscle: Muscle): List<RecoverySet13> =
    work.mapNotNull { w ->
        val share = w.factors[muscle]?.takeIf { it.isFinite() && it > 0.0 && it <= 1.0 } ?: return@mapNotNull null
        val measured = !w.assisted && w.kg > 0.0 && w.reps > 0
        RecoverySet13(w.eventId, w.date, share, w.rir, w.rpe, w.warmup,
            kg = w.kg.takeIf { measured }, reps = w.reps.takeIf { measured })
    }

/** One selected date and one replay feed the history, card, and GL renderer. */
@Composable
fun rememberRankTimeline(s: State, today: LocalDate): RankUiTimeline {
    val book = LocalBook.current
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = day?.let(LocalDate::ofEpochDay)?.coerceAtMost(today) ?: today
    var shown by rememberSaveable(day) { mutableIntStateOf(12) }
    val en = LocalEnglish.current
    val sleep24=LocalHealthSleep24.current
    val value = key(s, selected, en, book, sleep24) {
        produceState<RankUiSnapshot?>(null, shown) {
            value = withContext(Dispatchers.Default) {
                val work = s.rankWork()
                val (dates, more) = if (work.isEmpty()) listOf(selected) to false
                    else rankTimelineDates(work.map { it.date }, selected, shown)
                val scores = Ranks.history(work, dates, s.rankPolicy13())
                val rows = work.filter { !it.warmup && it.date <= selected }.sortedWith(
                    compareBy<Work>({ it.date }, { it.recordedAtMs }, { it.eventId }),
                )
                val recovery = Muscle.entries.mapNotNull { m ->
                    Recovery13.estimate(rankRecoverySets(rows, m), selected, sleep24.project(s.recoveryContext13(m, selected),selected).context)
                        ?.let { m to it }
                }.toMap()
                val byEvent = s.sets.associateBy { it.id }
                val known = book.all.associateBy { it.id }
                val labels = rows.associate { w ->
                    val m = known[w.movement] ?: byEvent[w.eventId]?.movement()
                    w.movement to (m?.let { if (en) it.en else it.name } ?: byEvent[w.eventId]?.name).orEmpty()
                }
                val byGroup = Muscle.entries.mapNotNull { m ->
                    rows.lastOrNull { (it.factors[m] ?: 0.0) > 0 && it.sessionId.isNotBlank() }
                        ?.let { m to it.sessionId }
                }.toMap()
                RankUiSnapshot(scores.getValue(selected), dates.map { it to scores.getValue(it) }, more,
                    recovery, labels, byGroup, rows.lastOrNull()?.sessionId?.takeIf { it.isNotBlank() },
                    rows.lastOrNull()?.date, rows.count { it.date >= selected.minusDays(6) })
            }
        }.value
    }
    return RankUiTimeline(selected, today, value, { d ->
        if (d <= today) day = if (d == today) null else d.toEpochDay()
    }) { shown += 18 }
}

@Composable
private fun rankDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(
        if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru"),
    ))

@Composable
private fun rankNumber(n: Double, decimals: Int = 2): String =
    NumberFormat.getNumberInstance(if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .apply { maximumFractionDigits = decimals; isGroupingUsed = false }.format(n)

internal fun parseRankDate(input: String): LocalDate? =
    runCatching { LocalDate.parse(input.trim()) }.getOrNull()?.takeIf { it.year in 1..9999 }

@Composable
fun RankTimelinePicker(timeline: RankUiTimeline) {
    var open by rememberSaveable { mutableStateOf(false) }
    Pill(if (timeline.date == timeline.today) tr("Ранг сегодня", "Rank today")
        else rankDate(timeline.date), timeline.date != timeline.today) { open = true }
    if (open) {
        var input by rememberSaveable(timeline.date.toEpochDay()) { mutableStateOf(timeline.date.toString()) }
        val requested = parseRankDate(input)?.takeIf { it <= timeline.today }
        fun choose(date: LocalDate) { timeline.selectDate(date); open = false }
        Sheet(tr("Дата рейтинга", "Rank date"), { open = false }) {
            Field(tr("Дата ГГГГ-ММ-ДД", "Date YYYY-MM-DD"), input) { input = it }
            if (requested == null)
                Txt(tr("Нужна сегодняшняя или прошедшая дата.", "Use today or any past date."), 13, Muted)
            Primary(tr("Показать рейтинг", "Show rank"), requested != null) { requested?.let(::choose) }
            WrapActions {
                Pill(tr("Сегодня", "Today")) { choose(timeline.today) }
                if (timeline.date.year > 1 || timeline.date.dayOfYear > 1)
                    Pill(tr("Предыдущий день", "Previous day")) { choose(timeline.date.minusDays(1)) }
                if (timeline.date < timeline.today)
                    Pill(tr("Следующий день", "Next day")) { choose(timeline.date.plusDays(1)) }
            }
        }
    }
}

@Composable
fun RankHistoryDetails(timeline: RankUiTimeline, muscle: Muscle?, onDiary: (String) -> Unit) {
    val snap = timeline.snapshot
    if (snap == null) {
        Txt(tr("Рейтинг рассчитывается…", "Calculating rank…"), 14, Muted)
        return
    }
    val grade = muscle?.let { snap.scores.groups[it] }
    val rp = if (muscle == null) snap.scores.body else grade?.rp
    val peak = if (muscle == null) snap.scores.bodyPeak else grade?.peak
    val last = if (muscle == null) snap.bodyLast else snap.recovery[muscle]?.factors?.lastStimulus ?: grade?.lastStimulus
    val count = if (muscle == null) snap.bodySets else snap.recovery[muscle]?.factors?.weeklyWorkingSets ?: grade?.weekSets
    val diary = if (muscle == null) snap.bodyDiary else snap.diaryByGroup[muscle]
    var expanded by rememberSaveable(muscle?.name) { mutableStateOf(false) }
    Txt(rankDate(timeline.date), 14, Accent, true)
    RankBar(rp)
    PairLine(tr("Максимум", "Peak"), peak?.let { "$it RP" } ?: "—")
    PairLine(tr("Последняя нагрузка", "Last stimulus"), last?.let { rankDate(it) } ?: "—")
    PairLine(tr("Рабочие подходы за 7 дней", "Work sets in 7 days"), count?.toString() ?: "—")
    if (diary != null) Primary(tr("Открыть тренировку в дневнике", "Open workout in diary")) { onDiary(diary) }
    if (muscle != null) {
        RankAnatomyNote(muscle)
        RankRecoveryDetails(snap.recovery[muscle])
        HealthSleepProvenance24(LocalJournal.current.recoveryContext13(muscle,timeline.date),timeline.date)
    }
    if (muscle == null) {
        Txt(tr(
            "Общий RP — среднее оценённых групп минус ¼ их среднего отклонения. Грудь, широчайшие, середина спины, ягодицы, квадрицепсы и задняя поверхность бедра имеют вес 2; остальные — 1.",
            "Body RP is the mean of rated groups minus ¼ of their mean deviation. Chest, lats, mid back, glutes, quads and hamstrings have weight 2; the others have weight 1.",
        ), 13, Muted)
        snap.scores.bodyMean?.let { PairLine(tr("Взвешенное среднее", "Weighted mean"), rankNumber(it)) }
        snap.scores.bodyDispersion?.let { PairLine(tr("Поправка за дисбаланс", "Imbalance deduction"), "−" + rankNumber(.25 * it)) }
    }
    if (grade != null) {
        Pill(if (expanded) tr("Свернуть разбор RP", "Hide RP breakdown") else tr("Разбор RP", "RP breakdown"), expanded) { expanded = !expanded }
        if (expanded) RankBreakdown(grade, snap.movementLabels)
    } else if (muscle == null && snap.scores.groups.isNotEmpty()) {
        Pill(if (expanded) tr("Свернуть вклад движений", "Hide exercise contributions")
            else tr("Вклад движений по группам", "Exercise contributions by group"), expanded) { expanded = !expanded }
        if (expanded) snap.scores.groups.forEach { (group, g) ->
            Txt(group.label(), 15, bold = true)
            RankExerciseContributions(g, snap.movementLabels)
        }
    }
    Txt(tr("История по датам", "Rank history"), 17, bold = true)
    fun at(score: Scores) = if (muscle == null) score.body else score.groups[muscle]?.rp
    val history = snap.history.filter { (date, score) -> date == timeline.date || at(score) != null }
    if (history.none { at(it.second) != null }) {
        Txt(tr("На выбранную дату оценки ещё нет.", "There is no rating on the selected date yet."), 14, Muted)
    } else {
        history.forEachIndexed { index, (date, score) ->
            val points = at(score)
            val older = history.getOrNull(index + 1)?.second?.let(::at)
            val diff = if (points != null && older != null) points - older else null
            val change = if (diff == null) "" else " · " + if (diff > 0) "+$diff" else diff.toString()
            Box(Modifier.fillMaxWidth().clickable(role = Role.Button) { timeline.selectDate(date) }
                .heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                PairLine(rankDate(date), points?.let { "$it RP$change" } ?: rankLabel(null), date == timeline.date)
            }
        }
        if (history.size > 1)
            Txt(tr("Изменение показано к предыдущей дате в списке.", "Changes are relative to the previous date shown."), 13, Muted)
    }
    if (snap.hasOlder) Pill(tr("Более ранние даты", "Show older dates"), action = timeline.showOlder)
}

@Composable
private fun RankBreakdown(grade: Grade, labels: Map<String, String>) {
    PairLine(tr("Сила · 50%", "Strength · 50%"), grade.strength.toString())
    PairLine(tr("Объём · 20%", "Volume · 20%"), grade.volume.toString())
    PairLine(tr("Взвешенные подходы (лимит 12)", "Weighted sets (12 cap)"), rankNumber(grade.load))
    PairLine(tr("Регулярность · 15%", "Consistency · 15%"), grade.consistency.toString())
    PairLine(tr("Активные недели из 4", "Active weeks out of 4"), grade.activeWeeks.toString())
    PairLine(tr("Прогрессия · 15%", "Progression · 15%"), grade.progress.toString())
    PairLine(tr("Сумма до округления", "Before rounding"), rankNumber(grade.weightedRaw, 5))
    PairLine(tr("Силовой потолок", "Strength ceiling"), grade.ceiling.toString() + " RP")
    PairLine(tr("После потолка, до штрафа", "Capped, before decay"), grade.preDecay.toString() + " RP")
    PairLine(tr("Дни без нагрузки / без пауз", "Days since stimulus / excluding pauses"), grade.daysOff.toString() + " / " + grade.effectiveIdle)
    PairLine(tr("Штраф за перерыв", "Inactivity deduction"), "−" + grade.penalty + " RP")
    if (grade.returnCredit > 0) PairLine(tr("Возврат", "Return credit"), "+" + grade.returnCredit + " RP")
    if (grade.effectiveFloor > 0) PairLine(tr("Личный минимум", "Personal floor"), grade.effectiveFloor.toString() + " RP")
    Txt(tr(
        "Объём за неделю меняется отдельно от штрафа. Сравниваются результаты одного движения с тем же оборудованием; масса тела показана для контекста.",
        "Weekly volume changes independently of penalties. Results compare the same movement and equipment; body mass is shown as context.",
    ), 13, Muted)
    RankExerciseContributions(grade, labels)
}

@Composable
private fun RankExerciseContributions(grade: Grade, labels: Map<String, String>) {
    if (grade.contributors.isEmpty()) {
        Txt(tr("Нет подходящих движений для вклада в силу.", "No eligible exercise contributions yet."), 13, Muted)
        return
    }
    grade.contributors.forEach { c ->
        val label = labels[c.movement]?.takeIf { it.isNotBlank() } ?: tr("Упражнение", "Exercise")
        PairLine(label, tr("Сила: ", "Strength: ") + c.strength + " · " + rankNumber(c.weight * 100) + "%")
        val basis = when (c.calibration) {
            Calibration13.MANUAL -> tr("Ручной ориентир", "Manual reference")
            Calibration13.PERSONAL -> tr("Личная калибровка", "Personal calibration")
            Calibration13.ENDURANCE -> tr("Выносливость; без 1ПМ", "Endurance; no 1RM")
        }
        val parts = mutableListOf(basis)
        c.equipment?.let { rankGear(it) }?.let { parts += it }
        c.estimatedMaxKg?.let { parts += tr("1ПМ ≈ ", "1RM ≈ ") + rankNumber(it) + tr(" кг", " kg") }
        c.enduranceReps?.let { parts += "$it " + tr("повт.", "reps") }
        c.bodyMassKg?.let { parts += tr("масса тела ", "body mass ") + rankNumber(it) + tr(" кг", " kg") }
        Txt(parts.joinToString(" · "), 13, Muted)
    }
}

@Composable
private fun RankRecoveryDetails(estimate: RecoveryEstimate13?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (estimate == null) {
        PairLine(tr("Восстановление", "Recovery"), tr("Без оценки", "Unrated"))
        return
    }
    val f = estimate.factors
    val text = estimate.score.toString() + "% · " + estimate.band.min + "–" + estimate.band.max
    Txt(tr("Восстановление · ", "Recovery · ") + text, 15, recoveryTint(estimate), true)
    Txt(tr("Игровая оценка, не совет о нагрузке.", "Game estimate, not training advice."), 13, Muted)
    Pill(if (expanded) tr("Свернуть факторы", "Hide recovery factors") else tr("Факторы восстановления", "Recovery factors"), expanded) { expanded = !expanded }
    if (expanded) {
        PairLine(tr("Подходы за 7 дней", "Sets in 7 days"), f.weeklyWorkingSets.toString())
        PairLine(tr("Из них с RIR/RPE", "With RIR/RPE"), f.setsWithEffort.toString())
        PairLine(tr("Известная нагрузка (кг × повт.)", "Known load (kg × reps)"), f.knownWeeklyKgReps?.let { rankNumber(it) } ?: "—")
        PairLine(tr("Подходы / усилие / время", "Set cost / effort / time credit"),
            rankNumber(-f.setCost) + " / " + rankNumber(-f.effortCost) + " / " + rankNumber(f.timeCredit))
        PairLine(tr("Стаж (мес.)", "Experience (mo)"), f.context.trainingMonths?.toString() ?: "—")
        PairLine(tr("Сон (мин)", "Sleep (min)"), f.context.sleepMinutes?.toString() ?: "—")
        PairLine(tr("Самооценка (0–100)", "Self-rating (0–100)"), f.context.selfRating?.toString() ?: "—")
        if (f.contextAdjustments.isEmpty())
            Txt(tr("Дополнительные наблюдения не меняют текущий расчёт.", "Optional observations do not change the current estimate."), 13, Muted)
    }
}


/** Stored, opt-in game-score controls. None of these are training or health recommendations. */
@Composable
fun RankPolicyEditor(s: State, today: LocalDate, vm: GymVM, close: () -> Unit) {
    var editingPause by rememberSaveable { mutableStateOf<String?>(null) }
    var pauseGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var startText by rememberSaveable { mutableStateOf(today.toString()) }
    var endText by rememberSaveable { mutableStateOf("") }
    var floorGroup by rememberSaveable { mutableStateOf(Muscle.CHEST.name) }
    val currentFloor = s.floorFacts.find { it.groupId == floorGroup }?.rp
    var floorText by rememberSaveable(floorGroup, currentFloor) { mutableStateOf(currentFloor?.toString().orEmpty()) }
    val currentReturn = s.rankOptions.returnCreditPerSession
    var returnText by rememberSaveable(currentReturn) { mutableStateOf(currentReturn.toString()) }
    val start = parseRankDate(startText)
    val end = parseRankDate(endText)
    val pauseValid = start != null && (endText.isBlank() || end != null && end >= start)
    val floor = floorText.toIntOrNull()?.takeIf { it in 0..2099 }
    val credit = returnText.toIntOrNull()?.takeIf { it in 0..2099 }

    Sheet(tr("Перерывы и пределы RP", "Rank breaks and limits"), close) {
        Txt(tr("Отпуск или пауза", "Vacation or group break"), 17, bold = true)
        Txt(tr(
            "Пауза исключает эти дни из штрафа. Тренировки сохраняются; недельный объём по-прежнему меняется.",
            "Paused days are excluded from the penalty. Workouts stay in the diary and weekly volume can still change.",
        ), 13, Muted)
        s.pauseFacts.sortedByDescending { it.startDay }.forEach { pause ->
            val group = pause.groupId?.let { id -> Muscle.entries.find { it.name == id } }
            PairLine(group?.label() ?: tr("Все группы", "All groups"),
                pause.startDay + " – " + (pause.endDay ?: tr("без окончания", "open-ended")))
            WrapActions {
                Pill(tr("Изменить паузу", "Edit break")) {
                    editingPause = pause.id
                    pauseGroup = pause.groupId
                    startText = pause.startDay
                    endText = pause.endDay.orEmpty()
                }
                if (pause.endDay == null && today.toString() >= pause.startDay)
                    Pill(tr("Завершить сегодня", "End today")) {
                        vm.write { savePause(pause.copy(endDay = today.toString())) }
                    }
                Pill(tr("Удалить паузу", "Remove break")) {
                    vm.write { removePause(pause.id) }
                    if (editingPause == pause.id) {
                        editingPause = null; pauseGroup = null; startText = today.toString(); endText = ""
                    }
                }
            }
        }
        RankGroupPicker(pauseGroup, allowAll = true) { pauseGroup = it }
        Field(tr("Начало ГГГГ-ММ-ДД", "Start YYYY-MM-DD"), startText) { startText = it }
        Field(tr("Конец (можно пустым)", "End date (optional)"), endText) { endText = it }
        if (!pauseValid) Txt(tr("Проверь даты. Конец не раньше начала.", "Check the dates. End cannot precede start."), 13, Muted)
        Primary(if (editingPause == null) tr("Добавить паузу", "Add break")
            else tr("Сохранить изменения паузы", "Save break changes"), pauseValid) {
            if (start != null) {
                val pause = RankPauseRecord(editingPause ?: uid(), start.toString(), end?.toString(), pauseGroup)
                vm.write { savePause(pause) }
                editingPause = null; pauseGroup = null; startText = today.toString(); endText = ""
            }
        }
        if (editingPause != null) Pill(tr("Отменить правку", "Cancel edit")) {
            editingPause = null; pauseGroup = null; startText = today.toString(); endText = ""
        }
        HorizontalDivider(color = Line)
        Txt(tr("Личный минимум группы", "Group RP floor"), 17, bold = true)
        Txt(tr(
            "По умолчанию минимума нет. Он ограничивает только штраф, не создаёт оценку и не поднимает исходный балл.",
            "No floor by default. The floor limits the penalty; it cannot create a rating or raise the base score.",
        ), 13, Muted)
        RankGroupPicker(floorGroup, allowAll = false) { floorGroup = checkNotNull(it) }
        Field(tr("Минимум RP, 0–2099", "RP floor, 0–2099"), floorText, number = true) { floorText = it }
        Primary(tr("Сохранить минимум", "Save floor"), floor != null) {
            if (floor != null) {
                val group = floorGroup
                vm.write { if (floor == 0) removeFloor(group) else saveFloor(RankFloorRecord(group, floor)) }
            }
        }
        if (currentFloor != null) Pill(tr("Убрать минимум", "Remove floor")) {
            val group = floorGroup
            vm.write { removeFloor(group) }
        }
        HorizontalDivider(color = Line)
        Txt(tr("Ускоренный возврат", "Accelerated return"), 17, bold = true)
        Txt(tr(
            "Дополнительный RP за тренировку при возврате после штрафа. Не выше прежней оценки, силового потолка и размера прежнего штрафа. 0 — без дополнительного бонуса.",
            "Extra RP per workout when coming back after a penalty. Limited by the previous score, strength ceiling and previous penalty. 0 means no extra bonus.",
        ), 13, Muted)
        Field(tr("Доп. RP за тренировку", "Extra RP per workout"), returnText, number = true) { returnText = it }
        Primary(tr("Сохранить возврат", "Save return options"), credit != null && credit != currentReturn) {
            if (credit != null) vm.write { saveRankOptions(RankOptionsRecord(returnCreditPerSession = credit)) }
        }
    }
}

@Composable
private fun RankGroupPicker(id: String?, allowAll: Boolean, choose: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val active = Muscle.entries.find { it.name == id }
    Box {
        Pill(tr("Группа: ", "Group: ") + (active?.label() ?: tr("Все", "All muscle groups"))) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowAll) DropdownMenuItem(
                text = { Txt(tr("Все группы", "All muscle groups")) },
                onClick = { choose(null); open = false },
            )
            Muscle.entries.forEach { m ->
                DropdownMenuItem(text = { Txt(m.label()) }, onClick = { choose(m.name); open = false })
            }
        }
    }
}


@Composable
private fun RankAnatomyNote(muscle: Muscle) {
    val groups = when (muscle) {
        Muscle.CHEST -> tr("Верх, середина и низ груди", "Upper, middle and lower chest")
        Muscle.SHOULDERS -> tr("Передняя, средняя и задняя дельты", "Front, side and rear delts")
        Muscle.BICEPS -> tr("Две головки бицепса", "Two heads of the biceps")
        Muscle.BRACHIALIS -> tr("Плечевая мышца", "Brachialis")
        Muscle.TRICEPS -> tr("Три головки трицепса", "Three heads of the triceps")
        Muscle.FOREARMS -> tr("Сгибатели, разгибатели, плечелучевая", "Flexors, extensors, brachioradialis")
        Muscle.TRAPS -> tr("Верх, середина и низ трапеций", "Upper, middle and lower traps")
        Muscle.LATS -> tr("Две области широчайших", "Two lat regions")
        Muscle.BACK -> tr("Мышцы средней части спины", "Mid-back muscles")
        Muscle.LOWER -> tr("Мышцы поясницы", "Lower-back muscles")
        Muscle.ABS -> tr("Две области прямой мышцы живота", "Two rectus abdominis regions")
        Muscle.OBLIQUES -> tr("Косые мышцы живота", "Oblique muscles")
        Muscle.SERRATUS -> tr("Передняя зубчатая", "Serratus anterior")
        Muscle.GLUTES -> tr("Большая, средняя и малая ягодичные", "Gluteus maximus, medius and minimus")
        Muscle.QUADS -> tr("Четыре мышцы квадрицепса", "Four muscles of the quadriceps")
        Muscle.HAMS -> tr("Три мышцы задней поверхности бедра", "Three hamstring muscles")
        Muscle.ADDUCTORS -> tr("Приводящие мышцы бедра", "Hip adductors")
        Muscle.CALVES -> tr("Икроножная и камбаловидная", "Gastrocnemius and soleus")
        Muscle.SHINS -> tr("Мышцы передней части голени", "Front shin muscles")
        Muscle.NECK -> tr("Мышцы шеи", "Neck muscles")
    }
    Txt(groups, 13, Muted)
}

@Composable
private fun rankGear(code: String): String? = when (code) {
    "B" -> tr("штанга", "barbell")
    "D" -> tr("гантели", "dumbbells")
    "S" -> tr("одна гантель", "single dumbbell")
    "P" -> tr("пара гантелей", "pair of dumbbells")
    "C" -> tr("блочный тренажёр", "cable")
    "W" -> tr("вес тела", "bodyweight")
    "M" -> tr("тренажёр", "machine")
    "R" -> tr("резинка", "band")
    else -> null
}
