package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun WorkoutFinishSheet16(
    session: Session, rows: List<Effort>, close: () -> Unit,
    commit: (FinishMode16, Long?, Boolean, (FinishResult16) -> Unit) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
        .withResolverStyle(java.time.format.ResolverStyle.STRICT)
    val last = rows.maxOfOrNull { it.recorded }
    var modeName by rememberSaveable { mutableStateOf(FinishMode16.NOW.name) }
    var manualOpen by rememberSaveable { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable {
        mutableStateOf(Instant.ofEpochMilli(now()).atZone(zone).format(formatter))
    }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val picked = runCatching { LocalDateTime.parse(manual,formatter).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    fun finish(mode: FinishMode16, at: Long? = null, confirm: Boolean = false) {
        if (busy) return
        modeName = mode.name; busy = true; failed = false
        commit(mode, at, confirm) { result ->
            busy = false
            failed = result == FinishResult16.INVALID || result == FinishResult16.NOT_FOUND
        }
    }
    Sheet(tr("Завершение тренировки", "Finish workout"), { if (!busy) close() }) {
        PairLine(tr("Рабочие подходы", "Work sets"), rows.count { !it.warmup }.toString())
        if (last != null) PairLine(tr("Последняя запись", "Last entry"),
            Instant.ofEpochMilli(last).atZone(zone).format(formatter))
        if (failed) Txt(tr("Не удалось завершить. Проверь дату и время.", "Could not finish. Check the date and time."),14,Accent)
        if (manualOpen) {
            Field(tr("Время окончания ГГГГ-ММ-ДД ЧЧ:ММ:СС", "End YYYY-MM-DD HH:MM:SS"),manual) { manual=it }
            Txt(tr("Время устройства: ", "Device time: ") + zone.id,13,Muted)
            Primary(tr("Завершить в указанное время", "Finish at this time"), !busy &&
                    picked != null && picked >= (last ?: session.started) && picked <= now()) {
                finish(FinishMode16.MANUAL,picked)
            }
            Pill(tr("Назад", "Back")) { manualOpen=false }
        } else if (discard) {
            Txt(tr("Тренировка и подходы останутся в корзине.", "The workout and sets will remain in Trash."),14)
            Primary(tr("Переместить в корзину", "Move to Trash"),!busy) { finish(FinishMode16.DISCARD,null,true) }
            Pill(tr("Не удалять", "Keep workout")) { discard=false }
        } else {
            Primary(tr("Завершить сейчас", "Finish now"), !busy) { finish(FinishMode16.NOW) }
            if (last != null) Pill(tr("Закончить последним подходом", "End at last set")) { finish(FinishMode16.LAST_RECORDED_SET) }
            Pill(tr("Указать время окончания", "Enter an end time")) { if(!busy) manualOpen=true }
            Pill(tr("Отменить и отправить в корзину", "Discard to Trash")) { if(!busy) discard=true }
            Pill(tr("Продолжить тренировку", "Keep training")) { if(!busy) close() }
        }
    }
}

@Composable
internal fun diaryReport16(s:State, item:Session, rows:List<Effort>, date:String): WorkoutReportContent16 {
    val book=LocalBook.current
    val completed=rows.filterNot { it.warmup }
    val records = remember(s,book,item.id) { s.achievements(book,null).filter { it.session.id==item.id } }
    val recordLines = records.map { record ->
        val label=when(record.result.type) {
            Best.REPS -> tr("повторы", "reps")
            Best.SECONDS -> tr("сек", "s")
            Best.WEIGHT -> tr("кг", "kg")
            Best.ESTIMATE -> tr("кг, оценка 1ПМ", "kg, est. 1RM")
        }
        (record.exercise?.label() ?: record.name) + " · " + record.result.value.inputText() + " " + label
    }
    val muscles=remember(completed) {
        buildMap<Muscle,Double> {
            completed.forEach { e -> e.frozenImpact15().groups.forEach { (muscle,weight) ->
                put(muscle,(get(muscle) ?: 0.0) + weight)
            } }
        }.toList().sortedByDescending { it.second }
    }
    val muscleLines=muscles.map { (m, factor) -> m.label() + " · " + factor.inputText() }
    return WorkoutReportContent16(item.title,date,clock(((item.ended ?: item.started)-item.started).coerceAtLeast(0)/1000),
        completed.size.toString(),recordLines,muscleLines,item.note)
}

