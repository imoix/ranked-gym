package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate

/** Turn a confirmed rule proposal into a new prospective program/block version plus the consumed
 * fact receipt, both in one workspace document. A stale preview or started journal yields no draft. */
fun applyWorkspaceProgress17(
    workspace:ProgramWorkspace17,programId:String,resolved:ResolvedProgramDay17,shown:ProgramProgress17,
):ProgramWorkspace17? {
    val ledger=workspace.ledgers[programId] ?: return null
    val active=ledger.current
    if(active.revision!=resolved.revision || workspace.receipts.size>=5000) return null
    val confirmed=confirmProgramProgress17(programId,resolved,shown,workspace.receipts) ?: return null
    val calendar=workspace.calendar(programId)
    val period=calendar.sequence.at(active,resolved.source)
    if(period.week?.id!=resolved.weekId || period.paused || shown.slotId in resolved.replacedSlots) return null
    // Preserve every unedited slot and keep other scoped replacements out of the persistent day.
    val underlying=resolveProgramDay17(active,calendar.sequence,resolved.day.id,resolved.source)?.day ?: return null
    val newSlot=confirmed.updated.slots.find { it.id==shown.slotId } ?: return null
    if(underlying.slots.none { it.id==shown.slotId && it.movementId==newSlot.movementId }) return null
    val merged=underlying.copy(slots=underlying.slots.map { if(it.id==shown.slotId) newSlot else it })
    if(resolved.weekId==null) {
        if(ledger.versions.size>=250) return null
        val updated=active.copy(days=active.days.map { if(it.id==merged.id) merged else it })
        val next=ledger.append(resolved.revision,updated) ?: return null
        return workspace.copy(ledgers=workspace.ledgers+(programId to next),receipts=confirmed.applied)
    }
    val block=period.block ?: return null
    val week=period.week ?: return null
    if(workspace.blocks.size>=120) return null
    val original=calendar.sequence.segments.lastOrNull { it.start<=resolved.source } ?: return null
    if(original.block!=block) return null
    val revision=maxOf(block.revision,workspace.blocks.filter { it.block.id==block.id }.maxOfOrNull { it.block.revision } ?: 0)
    if(revision==Long.MAX_VALUE) return null
    val updated=block.copy(revision=revision+1,weeks=block.weeks.map {
        if(it.id==week.id) it.copy(days=it.days+(merged.id to merged)) else it
    })
    // Preserve the historical block revision in the library. The active repeat now references
    // the revised week; already-started journal goals remain frozen by the journal adapter.
    val nextCalendar=calendar.copy(sequence=calendar.sequence.copy(segments=calendar.sequence.segments.map {
        if(it==original) it.copy(block=updated) else it
    }))
    val name=workspace.blocks.lastOrNull { it.block.id==block.id }?.title ?: active.name
    return workspace.copy(calendars=workspace.calendars+(programId to nextCalendar),
        blocks=workspace.blocks+NamedProgramBlock17(name,updated),receipts=confirmed.applied)
}

@Composable
private fun progressLabel17(mode:ProgramProgressMode17):String=when(mode) {
    ProgramProgressMode17.MANUAL -> tr("Вручную","Manual")
    ProgramProgressMode17.LINEAR -> tr("Линейная","Linear")
    ProgramProgressMode17.DOUBLE -> tr("Двойная","Double")
    ProgramProgressMode17.PERCENT -> tr("Проценты","Percent")
    ProgramProgressMode17.RIR_RPE -> "RIR / RPE"
}

@Composable
private fun progressIssue17(shown:ProgramProgress17):String = when(shown.reason) {
    ProgramProgressStop17.DELOAD -> tr("Разгрузка не увеличивает цель автоматически.","Deload does not increase targets automatically.")
    ProgramProgressStop17.FROZEN -> tr("Начатая тренировка сохраняет цели.","A started workout keeps its targets.")
    ProgramProgressStop17.DIFFERENT_MOVEMENT -> tr("Нет результата для этой замены и позиции.","No result for this replacement and slot.")
    ProgramProgressStop17.DUPLICATE_EVIDENCE -> tr("Этот результат уже применён.","That result was already applied.")
    ProgramProgressStop17.NO_BAR_INVENTORY -> tr("Не задан комплект штанги.","Barbell inventory is not configured.")
    ProgramProgressStop17.FUTURE_WEEK -> tr("Цикл ещё не начался.","The cycle has not started.")
    ProgramProgressStop17.ASSIST_OR_TECHNIQUE -> tr("Помощь и нарушение техники исключены.","Assistance and flagged technique are excluded.")
    else -> when(shown.formulaReason) {
        Block.REFERENCE -> tr("Нет подходящего подхода на 1–12 повторов.","No eligible set with 1–12 reps.")
        Block.RATING -> tr("Нет полной оценки усилия.","An effort rating is missing.")
        Block.LOAD,Block.SMALL -> tr("С доступными блинами такой вес не собирается.","That load is not possible with the available plates.")
        Block.HOLD -> tr("Оставить цель без изменений.","Keep the same target.")
        else -> tr("Не хватает подходящих данных или цель осталась прежней.","No eligible result or no target change.")
    }
}

/** Reusable release-17 preview hook: callers provide the latest completed, non-trashed evidence
 * for this stable source position and the existing verified rack. Nothing saves on editing inputs. */
@Composable
fun ProgramProgressPanel17(
    workspace:ProgramWorkspace17,program:ProgramSnapshot17,resolved:ResolvedProgramDay17,slotId:String,
    evidence:ProgramEvidence17?,rack:Rack?,barbell:Boolean,writesPending:Boolean=false,
    onConfirm:(ProgramWorkspace17)->Unit,
) {
    val slot=resolved.day.slots.find { it.id==slotId } ?: return
    val savedRule=workspace.rules.find { it.programId==program.programId && it.slotId==slotId }
    val initial=savedRule?.selected ?: ProgramProgressRule17(ProgramProgressMode17.LINEAR)
    var mode by remember(initial) { mutableStateOf(initial.mode) }
    var step by rememberSaveable(initial.stepKg) { mutableStateOf(initial.stepKg.toString()) }
    var low by rememberSaveable(initial.minReps) { mutableStateOf(initial.minReps.toString()) }
    var high by rememberSaveable(initial.maxReps) { mutableStateOf(initial.maxReps.toString()) }
    var reserve by rememberSaveable(initial.reserve) { mutableStateOf(initial.reserve.toString()) }
    var percents by rememberSaveable(initial.percentages.joinToString()) { mutableStateOf(initial.percentages.joinToString(",")) }
    var from by rememberSaveable(initial.cycleStart?.toString()) { mutableStateOf((initial.cycleStart ?: resolved.source).toString()) }
    var load by rememberSaveable { mutableStateOf("") }
    var shown by remember(workspace.generation,resolved,slotId,evidence) { mutableStateOf<ProgramProgress17?>(null) }
    Panel {
        Txt(slot.recordedName,18,bold=true)
        if(slotId in resolved.replacedSlots) Txt(tr("Разовая замена не перезаписывает исходный план.",
            "A scoped replacement cannot overwrite the original program."),13,Muted)
        if(resolved.deload) Txt(tr("Разгрузочная неделя: доступен ручной режим.",
            "Deload week: manual changes are available."),13,Muted)
        WrapActions {
            ProgramProgressMode17.entries.forEach { m->Pill(progressLabel17(m),m==mode) { mode=m;shown=null } }
        }
        if(mode==ProgramProgressMode17.MANUAL) {
            Field(tr("Вес рабочих подходов, кг","Work-set weight, kg"),load,number=true) { load=it;shown=null }
        } else {
            Field(tr("Шаг, кг","Step, kg"),step,number=true) { step=it;shown=null }
            when(mode) {
                ProgramProgressMode17.DOUBLE -> {
                    Field(tr("Мин. повторов","Minimum reps"),low,number=true) { low=it;shown=null }
                    Field(tr("Макс. повторов","Maximum reps"),high,number=true) { high=it;shown=null }
                }
                ProgramProgressMode17.RIR_RPE -> Field(tr("Целевой запас RIR","Target RIR"),reserve,number=true) { reserve=it;shown=null }
                ProgramProgressMode17.PERCENT -> {
                    Field(tr("Проценты по неделям · через запятую","Weekly percentages · comma separated"),percents) { percents=it;shown=null }
                    Field(tr("Старт цикла · ГГГГ-ММ-ДД","Cycle start · YYYY-MM-DD"),from) { from=it;shown=null }
                }
                else -> Unit
            }
        }
        val kg=load.num()
        val manual=if(mode==ProgramProgressMode17.MANUAL && (load.isBlank() || (kg ?: -1.0) in 0.0..2000.0))
            slot.target().let { b -> b.copy(kg=kg,steps=b.expanded().map { if(it.warm) it else it.copy(kg=kg) }) } else null
        val cycle=percents.split(',').map { it.trim().toIntOrNull() ?: 0 }
        val start=runCatching { LocalDate.parse(from).takeIf { it.year in 1970..9999 } }.getOrNull()
        val rule=ProgramProgressRule17(mode,step.num() ?: -1.0,low.toIntOrNull() ?: 0,
            high.toIntOrNull() ?: 0,reserve.toIntOrNull() ?: -1,cycle,start)
        val binding=runCatching { ProgramSlotRule17(program.programId,slotId,rule) }.getOrNull()
        WrapActions {
            if(!writesPending && binding!=null && binding!=savedRule && (savedRule!=null || workspace.rules.size<1000))
                Pill(tr("Сохранить правило","Save rule")) {
                    onConfirm(workspace.copy(rules=workspace.rules.filterNot {
                        it.programId==program.programId && it.slotId==slotId
                    }+binding))
                }
            if(!writesPending && savedRule!=null) Pill(tr("Сбросить правило","Reset rule")) {
                onConfirm(workspace.copy(rules=workspace.rules-savedRule))
            }
        }
        Primary(tr("Предпросмотр цели","Preview target"),!writesPending) {
            shown=suggestProgramProgress17(program.programId,resolved,slotId,rule,
                evidence,workspace.receipts,rack,barbell,manual)
        }
        shown?.let { preview ->
            val ref=preview.reference
            if(ref!=null) PairLine(tr("Исходная оценка 1ПМ","Source estimated 1RM"),
                preview.estimated1RmKg?.inputText().orEmpty()+" · "+ref.attempt.reps+" "+tr("повт.","reps"))
            val next=preview.goal
            if(next==null) Txt(progressIssue17(preview),14,Muted)
            else {
                next.steps.zip(slot.steps).forEachIndexed { index,(proposed,old) ->
                    if(proposed.goal!=old.goal)
                        PairLine("#${index+1} · "+tr("Новая цель","New target"),
                            (old.goal.kg?.inputText() ?: "—")+" → "+(proposed.goal.kg?.inputText() ?: "—")+
                                " · ${old.goal.reps} → ${proposed.goal.reps}")
                }
                val updated=applyWorkspaceProgress17(workspace,program.programId,resolved,preview)
                Primary(tr("Подтвердить цель","Confirm target"),!writesPending && updated!=null) {
                    updated?.let(onConfirm);shown=null
                }
            }
        }
    }
}
