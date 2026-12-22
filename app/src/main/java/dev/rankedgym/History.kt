package dev.rankedgym

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.*

@Composable
fun History(s: State, vm: GymVM, repeat: (Session) -> Unit) {
    var recycle by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Session?>(null) }
    var removing by remember { mutableStateOf<Session?>(null) }
    val grouped = remember(s.sets) { s.sets.groupBy { it.session } }
    WrapActions {
        Pill(tr("История", "History") + " · " + s.history.size, !recycle) { recycle = false }
        Pill(tr("Корзина", "Trash") + " · " + s.trash.size, recycle) { recycle = true }
    }
    val records = if (recycle) s.trash else s.history
    if (records.isEmpty())
        Txt(
            if (recycle) tr("Корзина пуста.", "Trash is empty.")
            else
                tr(
                    "Здесь появятся завершённые тренировки.",
                    "Completed workouts will appear here.",
                ),
            14,
            Muted,
        )
    records.forEach { item ->
        val entries = grouped[item.id].orEmpty()
        Panel {
            PairLine(item.rankDiaryDate(entries).toString(), item.title)
            val seconds = (item.ended!! - item.started) / 1000
            Txt(
                tr("Подходов: ", "Sets: ") +
                    entries.size +
                    (if (seconds > 0) "  ·  " + clock(seconds) else ""),
                15,
                White,
                true,
            )
            WrapActions {
                Pill(
                    if (selected == item.id) tr("Свернуть", "Collapse")
                    else tr("Подробнее", "Details")
                ) {
                    selected = if (selected == item.id) null else item.id
                }
                if (recycle)
                    Pill(tr("Вернуть", "Restore"), true) { vm.write { trash(item.id, null) } }
                else {
                    Pill(tr("Изменить", "Edit"), true) { editing = item }
                    Pill(tr("В корзину", "Trash")) { removing = item }
                }
            }
            if (selected == item.id) {
                item.note?.let { Txt(it, 15, White, lines = 1000) }
                entries.forEach { SetRow(it) }
                if (!recycle) Pill(tr("Повторить тренировку", "Repeat workout")) { repeat(item) }
            }
        }
    }
    removing?.let { r ->
        Sheet(tr("Переместить в корзину?", "Move to trash?"), { removing = null }) {
            PairLine(r.rankDiaryDate(grouped[r.id].orEmpty()).toString(), r.title)
            Txt(
                tr(
                    "Тренировка перестанет влиять на статистику и ранги. Её можно вернуть из корзины.",
                    "The workout will no longer count toward stats or ranks. You can restore it from Trash.",
                ),
                14,
                Muted,
            )
            Primary(tr("В корзину", "Move to trash")) {
                vm.write { trash(r.id, now()) }
                removing = null
            }
            Pill(tr("Отмена", "Cancel")) { removing = null }
        }
    }
    editing?.let { r ->
        EditHistory(r, grouped[r.id].orEmpty(), { editing = null }) { new, rows ->
            vm.write { revise(new, rows) }
            editing = null
        }
    }
}

private fun Session.rankDiaryDate(rows: List<Effort>): LocalDate =
    Instant.ofEpochMilli(started).atZone(rankDiaryZone(rows)).toLocalDate()

/** Opens the real diary entry without starting or changing a workout. */
@Composable
fun DiaryWorkoutSheet(s: State, sessionId: String, close: () -> Unit) {
    var preview16 by rememberSaveable(sessionId) { mutableStateOf(false) }
    val item = remember(s, sessionId) { s.history.find { it.id == sessionId } }
    val rows = remember(s, sessionId) { s.sets.filter { it.session == sessionId } }
    Sheet(tr("Дневник тренировок", "Workout diary"), close) {
        if (item == null) {
            Txt(tr("Эта тренировка больше недоступна.", "This workout is no longer available."), 14, Muted)
        } else {
            val locale = if (LocalEnglish.current) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("ru")
            val date = item.rankDiaryDate(rows).format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale))
            PairLine(date, item.title, true)
            WorkoutWellbeingBadge16(item.wellbeing16)
            val report = diaryReport16(s,item,rows,date)
            PairLine(tr("Длительность","Duration"),report.duration)
            PairLine(tr("Рабочие подходы","Work sets"),report.sets)
            if (report.records.isNotEmpty()) {
                Txt(tr("Рекорды","Records"),16,bold = true)
                report.records.forEach { Txt(it,14,Muted) }
            }
            if (report.muscles.isNotEmpty()) {
                Txt(tr("Вклад в мышцы","Muscle load"),16,bold = true)
                report.muscles.forEach { Txt(it,14,Muted) }
            }
            Pill(tr("Предпросмотр PNG","PNG preview")) { preview16=true }
            if(preview16) WorkoutReportPreview16(report) { preview16=false }
            item.note?.let { Txt(it, 14, Muted, lines = 1000) }
            rows.forEach { row ->
                SetRow(row)
                HorizontalDivider(color = Line)
            }
        }
        Pill(tr("Закрыть запись", "Close entry"), action = close)
    }
}

@Composable
private fun EditHistory(
    original: Session,
    source: List<Effort>,
    close: () -> Unit,
    apply: (Session, List<Effort>) -> Unit,
) {
    var title by remember { mutableStateOf(original.title) }
    var note by remember { mutableStateOf(original.note.orEmpty()) }
    val zone = remember(original, source) { original.rankDiaryZone(source) }
    val originalDate = remember(original, zone) { Instant.ofEpochMilli(original.started).atZone(zone) }
    var date by remember { mutableStateOf(originalDate.toLocalDate().toString()) }
    val duration = original.ended!! - original.started
    val minutes = (duration / 60000).toString()
    var length by remember { mutableStateOf(minutes) }
    val rows = remember { source.toMutableStateList() }
    var edit by remember { mutableStateOf<Effort?>(null) }
    var pick by remember { mutableStateOf(false) }
    val day = runCatching { LocalDate.parse(date) }.getOrNull()
    val validDate = day != null && day.year >= 1971 && day <= LocalDate.now(zone)
    val validLength = length == minutes || (length.toLongOrNull() ?: -1L) in 0..10080
    Sheet(tr("Правка тренировки", "Edit workout"), close) {
        Field(tr("Название", "Title"), title) { title = it }
        Field(tr("Дата ГГГГ-ММ-ДД", "Date YYYY-MM-DD"), date) { date = it }
        Field(tr("Длительность, мин", "Duration, minutes"), length, number = true) { length = it }
        NoteInput(note, true) { note = it }
        if (!validDate || !validLength)
            Txt(
                tr(
                    "Укажи прошедшую или сегодняшнюю дату и целое число минут.",
                    "Use today or a past date and whole minutes.",
                ),
                13,
                Accent,
            )
        Txt(tr("Подходы", "Sets") + " · " + rows.size, 17, bold = true)
        rows.forEach { row ->
            Row(
                Modifier.fillMaxWidth().clickable { edit = row }.padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.weight(1f)) { SetRow(row) }
                Glyph(Mark.ARROW, Muted, 18)
            }
            HorizontalDivider(color = Line)
        }
        Pill(tr("Добавить подход", "Add set")) { pick = true }
        Primary(
            tr("Сохранить изменения", "Save changes"),
            validDate && validLength && title.isNotBlank() && rows.isNotEmpty(),
        ) {
            val start =
                if (day == originalDate.toLocalDate()) original.started
                else ZonedDateTime.ofLocal(day!!.atTime(originalDate.toLocalTime()), zone, originalDate.offset)
                    .toInstant().toEpochMilli()
            val span = if (length == minutes) duration else length.toLong() * 60000
            val revised =
                original.copy(
                    note = note.trim().ifBlank { null },
                    title = title.trim(),
                    started = start,
                    ended = start + span,
                )
            apply(
                revised,
                rows.map { it.copy(recorded = it.recorded + (start - original.started)) },
            )
        }
        Pill(tr("Отменить правку", "Discard changes"), action = close)
    }
    if (pick)
        MovementPicker(catalogue, source, { pick = false }) { m ->
            val name = m.name
            val muscle = m.muscle
            val last = rows.lastOrNull { it.name == name }
            edit =
                Effort(
                    session = original.id,
                    name = name,
                    movementId = m.id,
                    kind = m.defaultKind(),
                    arms = if (m.paired) Arms.BOTH else null,
                    muscle = muscle,
                    kg = last?.kg ?: 0.0,
                    reps = last?.reps ?: 10,
                    recorded = rows.lastOrNull()?.recorded ?: original.started,
                )
            pick = false
        }
    edit?.let { old ->
        val at = rows.indexOfFirst { it.id == old.id }
        var kg by remember {
            mutableStateOf(old.kg.toBigDecimal().stripTrailingZeros().toPlainString())
        }
        var reps by remember { mutableStateOf(old.reps.toString()) }
        var details by remember { mutableStateOf(old) }

        Sheet(exercise(old.name)?.label() ?: old.name, { edit = null }) {
            val staged=details.complex16()
            var showStages16 by rememberSaveable { mutableStateOf(false) }
            if(staged == null) SetModeEdit(details) { details = it }
            else Pill(tr("Этапы","Stages")) {showStages16=true}
            if(showStages16 && staged != null) SetStructureEditor16(details.link16(),staged,rows.mapNotNull(Effort::link16),
                null,null,true,{showStages16=false}) { l,c -> if(c!=null) details=details.withStructure16(l,c) }
            val typed = details.typedLoadJson != null
            if (!typed && staged == null) {
                Field(weightTitle(details.movement()), kg, number = true) { kg = it }
                Field(countTitle(details.kind, details.arms), reps, number = true) { reps = it }
            }
            SetDetails(details) { details = it }
            Primary(
                tr("Готово", "Done"),
                if(staged != null) true
                else if (typed) details.hasValidLoad15()
                else (kg.num() ?: -1.0) in 0.0..2000.0 && (reps.toIntOrNull() ?: 0) in 1..999,
            ) {
                val updated = if (typed || staged != null) details else details.copy(kg = kg.num()!!, reps = reps.toInt())
                if (at < 0) rows.add(updated) else rows[at] = updated
                edit = null
            }
            if (at >= 0)
                Pill(tr("Убрать подход", "Remove set")) {
                    rows.removeAt(at)
                    edit = null
                }
        }
    }
}
