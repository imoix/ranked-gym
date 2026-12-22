package dev.rankedgym

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Session.programDay17():FrozenProgramDay17? =
    frozenProgram17?.let { runCatching { decodeFrozenProgramDay17(it) }.getOrNull() }

internal fun State.programHistory17(programId:String):List<Pair<Session,FrozenProgramDay17>> =
    history.asSequence().filter { it.repeatId==null }.mapNotNull { session ->
        session.programDay17()?.takeIf { it.programId==programId }?.let { session to it }
    }.toList()

internal fun State.occupiedProgramDates17()=history.map { session->session.rankDiaryDay() }.toSet()

internal fun Session.rankDiaryDay():LocalDate =
    java.time.Instant.ofEpochMilli(started).atZone(rankDiaryZone()).toLocalDate()

internal fun State.recommendedProgram17(workspace:ProgramWorkspace17,today:LocalDate,book:ExerciseBook):ProgramStart17? {
    val p=workspace.active ?: return null
    val history=programHistory17(p.programId)
    val done=history.asSequence().filter { it.second.scheduled }.map { it.second.source to it.second.day.id }.toSet()
    val excluded=book.hidden + p.days.flatMap { d -> d.slots }
        .map { it.movementId }.filter { book.resolve(it)==null }
    val calendar=workspace.calendar(p.programId)
    if(calendar.sequence.at(p,today).fixed==null) {
        return resolveProgramStart17(workspace,today,lastCompletedDayId=history.firstOrNull()?.second?.day?.id,excluded=excluded)
    }
    return (0L..365L).asSequence().map { today.plusDays(it) }.mapNotNull { date->
        val appointment=calendar.appointment(p,date) ?: return@mapNotNull null
        if((appointment.source to appointment.dayId) in done) null
        else resolveProgramStart17(workspace,date,excluded=excluded)
    }.firstOrNull()
}

internal fun State.programEvidence17(programId:String,day:ProgramDay17,slot:ProgramSlot17):ProgramEvidence17? {
    val rows=programHistory17(programId)
    val source=rows.firstOrNull { (_, frozen) ->
        frozen.day.id==day.id && frozen.day.slots.any { it.id==slot.id && it.movementId==slot.movementId }
    } ?: return null
    val frozenSlot=source.second.day.slots.first { it.id==slot.id }
    val groupPosition=frozenSlot.linkId?.let { source.second.linkFor17(source.first.id,slot.movementId,0) }
    val measured=sets.filter { e-> e.session==source.first.id && e.movementId==slot.movementId &&
        (groupPosition==null || e.warmup || e.link16()?.let { it.id==groupPosition.id && it.slot==groupPosition.slot }==true) }
        .sortedWith(compareBy<Effort> { it.recorded }.thenBy { it.id })
        .map { e ->
            val kind=when {
                e.warmup -> SetKind.WARMUP
                !e.eligible() -> SetKind.HOLD
                else -> e.kind
            }
            ProgramAttempt17(e.id,Attempt(e.rankKg15(),e.rankReps15(),kind,e.rir,e.rpe),e.assisted,e.techniqueViolation)
        }
    return ProgramEvidence17(source.first.id,day.id,slot.id,slot.movementId,measured)
}

/** Phase-consistent grouping. Saved linked facts keep alpha16's session-local group identity,
 * while the immutable planned day retains stable group/slot identifiers. */
internal fun FrozenProgramDay17.linkFor17(sessionId:String,movementId:String?,workIndex:Int):LinkPosition16? {
    val s=day.slots.find { it.movementId==movementId } ?: return null
    val id=s.linkId ?: return null
    require(workIndex>=0)
    if(workIndex>=s.steps.count { !it.goal.warm }) return null
    val members=day.slots.filter { it.linkId==id }
    val slot=members.indexOfFirst { it.id==s.id }+1
    val scoped=java.util.UUID.nameUUIDFromBytes(("$sessionId/$id").toByteArray(Charsets.UTF_8)).toString()
    return LinkPosition16(scoped,if(members.size==2) GroupKind16.SUPERSET else GroupKind16.CIRCUIT,workIndex+1,slot)
}

@Composable
internal fun ProgramStartPreview17(plan:ProgramStart17,today:LocalDate,close:()->Unit,onSeparate:()->Unit) {
    val appointment=plan.appointment ?: return
    Sheet(tr("Начать отдельно от расписания?", "Start separately from the schedule?"),close) {
        Txt(plan.frozen.day.title,20,bold=true)
        PairLine(tr("Следующее занятие","Next appointment"),dayLabel(appointment.date,today))
        if(appointment.source!=appointment.date)
            PairLine(tr("Исходный день","Original day"),appointment.source.toString())
        Txt(tr("Можно начать отдельно сейчас. Плановая дата не изменится. Перенос делается в календаре.",
            "You can start a separate session now. It leaves the appointment in place. Move it from the calendar."),14,Muted)
        Primary(tr("Начать отдельно сейчас","Start a separate session now"),action=onSeparate)
        Pill(tr("Отмена","Cancel"),action=close)
    }
}

@Composable
internal fun ProgramGrowthScreen17(
    state:State,today:LocalDate,workspace:ProgramWorkspace17,recommended:ProgramStart17?,close:()->Unit,
) {
    val prefs=LocalContext.current.prefs()
    val book=LocalBook.current
    val scope=rememberCoroutineScope()
    val p=workspace.active ?: return
    var selected by rememberSaveable { mutableStateOf(recommended?.frozen?.day?.id ?: p.days.first().id) }
    val origin=recommended?.takeIf { it.frozen.day.id==selected }?.frozen?.source ?: today
    val r=resolveProgramDay17(p,workspace.calendar(p.programId).sequence,selected,origin,
        workspace.swaps,excluded=book.hidden)
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<ProgramSaveStatus17?>(null) }
    Sheet(tr("Прогрессия · текущая программа","Progression · active program"),{ if(!busy) close() }) {
        WrapActions {
            p.days.forEach { d->Pill(d.title,d.id==selected) { selected=d.id;status=null } }
        }
        if(r==null) Txt(tr("В этот день нет активной цели.","No active target for this date."),14,Muted)
        else r.day.slots.forEach { slot ->
            key(slot.id) {
                val evidence=state.programEvidence17(p.programId,r.day,slot)
                val movement=book.resolve(slot.movementId)
                if(slot.movementId in book.hidden || movement==null)
                    Txt(slot.recordedName+" · "+tr("Движение недоступно","Movement unavailable"),14,Muted)
                else ProgramProgressPanel17(workspace,p,r,slot.id,evidence,
                    runCatching { prefs.rack() }.getOrNull(),movement.equipment=="B",busy) { next ->
                    if(!busy) {
                        busy=true
                        scope.launch {
                            val applied=withContext(Dispatchers.IO) { prefs.saveProgramWorkspace17(workspace.generation,next) }
                            busy=false
                            status=applied.status
                        }
                    }
                }
            }
        }
        when(status) {
            ProgramSaveStatus17.SAVED -> Txt(tr("Сохранено.","Saved."),14,Accent)
            ProgramSaveStatus17.STALE -> Txt(tr("Цель уже изменилась. Повтори предпросмотр.","The target changed. Preview again."),14,Accent)
            ProgramSaveStatus17.INVALID,ProgramSaveStatus17.STORAGE_ERROR ->
                Txt(tr("Изменение не сохранено.","Change not saved."),14,Accent)
            null -> Unit
        }
    }
}
