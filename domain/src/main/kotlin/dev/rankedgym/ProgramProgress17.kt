package dev.rankedgym

import java.time.LocalDate

enum class ProgramProgressMode17 { MANUAL, LINEAR, DOUBLE, PERCENT, RIR_RPE }
data class ProgramProgressRule17(
    val mode:ProgramProgressMode17,val stepKg:Double=2.5,val minReps:Int=8,val maxReps:Int=12,
    val reserve:Int=2,val percentages:List<Int> = listOf(65),val cycleStart:LocalDate?=null,
)

data class ProgramAttempt17(val factId:String,val attempt:Attempt,val assisted:Boolean=false,val techniqueViolation:Boolean=false)
data class ProgramEvidence17(
    val sessionId:String,val dayId:String,val slotId:String,val moveId:String,val rows:List<ProgramAttempt17>,
    val completed:Boolean=true,val trashed:Boolean=false,val repeatFromHistory:Boolean=false,
) {
    init { require(listOf(sessionId,dayId,slotId,moveId).all(::programId17) &&
        rows.map { it.factId }.distinct().size==rows.size && rows.all { programId17(it.factId) }) }
}

data class ProgressReceipt17(val sessionId:String,val programId:String,val dayId:String,val slotId:String)
enum class ProgramProgressStop17 {
    FROZEN, SLOT_MISSING, DELOAD, NO_EVIDENCE, DIFFERENT_MOVEMENT, SESSION_EXCLUDED, DUPLICATE_EVIDENCE,
    ASSIST_OR_TECHNIQUE, NO_BAR_INVENTORY, INVALID_PERCENT_CYCLE, FUTURE_WEEK, INVALID_MANUAL, NO_CHANGE,
}
data class ProgramProgress17(
    val revision:Long,val slotId:String,val movementId:String?,val goal:ProgramSlot17?=null,val reason:ProgramProgressStop17?=null,
    val formulaReason:Block?=null,val receipt:ProgressReceipt17?=null,val reference:ProgramAttempt17?=null,
    val estimated1RmKg:Double?=null,val percent:Int?=null,
    val original:ProgramSlot17?=null,val source:LocalDate?=null,val weekId:String?=null,
)

/** Priority: frozen started-day goals cannot be altered; resolve week's chosen day and scoped swap
 * first; only a matching result is evidence for automatic progression. The user may deliberately
 * override a non-started slot with a manual target. Deload never auto-escalates.
 */
fun suggestProgramProgress17(
    programId:String,resolved:ResolvedProgramDay17,slotId:String,rule:ProgramProgressRule17,
    evidence:ProgramEvidence17?=null,applied:Set<ProgressReceipt17> = emptySet(),
    rack:Rack?=null,barbellInventoryRequired:Boolean=false,manual:Target?=null,
):ProgramProgress17 {
    val slot=resolved.day.slots.find { it.id==slotId }
    fun stop(why:ProgramProgressStop17)=ProgramProgress17(resolved.revision,slotId,slot?.movementId,reason=why)
    if(resolved.frozen) return stop(ProgramProgressStop17.FROZEN)
    if(slot==null) return stop(ProgramProgressStop17.SLOT_MISSING)
    val plan=slot.target()
    fun adapted(target:Target):ProgramSlot17? {
        if(!target.valid() || target.name!=slot.recordedName) return null
        val rows=target.expanded()
        // Reweighting keeps step IDs. New manually inserted steps are the caller's explicit edit
        // and must already have stable IDs in an updated draft, not inferred from an evidence row.
        if(rows.size!=slot.steps.size || rows.indices.any { rows[it].warm!=slot.steps[it].goal.warm }) return null
        return slot.copy(steps=rows.mapIndexed { i,x -> slot.steps[i].copy(goal=x) })
    }
    if(rule.mode==ProgramProgressMode17.MANUAL) {
        val next=manual?.let(::adapted) ?: return stop(ProgramProgressStop17.INVALID_MANUAL)
        if(next==slot) return stop(ProgramProgressStop17.NO_CHANGE)
        return ProgramProgress17(resolved.revision,slotId,slot.movementId,goal=next,original=slot,source=resolved.source,weekId=resolved.weekId)
    }
    if(resolved.deload) return stop(ProgramProgressStop17.DELOAD)
    if(evidence==null) return stop(ProgramProgressStop17.NO_EVIDENCE)
    if(evidence.dayId!=resolved.day.id || evidence.slotId!=slotId || evidence.moveId!=slot.movementId)
        return stop(ProgramProgressStop17.DIFFERENT_MOVEMENT)
    if(!evidence.completed || evidence.trashed || evidence.repeatFromHistory)
        return stop(ProgramProgressStop17.SESSION_EXCLUDED)
    val receipt=ProgressReceipt17(evidence.sessionId,programId,resolved.day.id,slotId)
    if(receipt in applied) return stop(ProgramProgressStop17.DUPLICATE_EVIDENCE)
    if(barbellInventoryRequired && rack==null) return stop(ProgramProgressStop17.NO_BAR_INVENTORY)
    val measured=evidence.rows.filter { it.attempt.kind!=SetKind.WARMUP }
    if(measured.any { it.assisted || it.techniqueViolation })
        return stop(ProgramProgressStop17.ASSIST_OR_TECHNIQUE)
    if(measured.any { !it.attempt.kg.isFinite() || it.attempt.kg !in 0.0..2000.0 || it.attempt.reps !in 1..999 })
        return ProgramProgress17(resolved.revision,slotId,slot.movementId,formulaReason=Block.KIND)
    val rows=measured.map { it.attempt }
    var ref:ProgramAttempt17?=null
    var percent:Int?=null
    val proposal=when(rule.mode) {
        ProgramProgressMode17.LINEAR -> propose(plan,rows,rule.stepKg,rack)
        ProgramProgressMode17.DOUBLE -> propose(plan,rows,rule.stepKg,rack,rule.minReps..rule.maxReps)
        ProgramProgressMode17.RIR_RPE -> regulate(plan,rows,rule.reserve,rule.stepKg,rack)
        ProgramProgressMode17.PERCENT -> {
            if(rule.percentages.size !in 1..12 || !rule.percentages.all { it in 1..100 } ||
                (rule.percentages.size>1 && rule.cycleStart==null)) return stop(ProgramProgressStop17.INVALID_PERCENT_CYCLE)
            if(rule.cycleStart?.let { resolved.source<it }==true) return stop(ProgramProgressStop17.FUTURE_WEEK)
            val index=cycleIndex(resolved.source.toEpochDay(),rule.cycleStart?.toEpochDay() ?: 0,rule.percentages.size)
                ?: return stop(ProgramProgressStop17.INVALID_PERCENT_CYCLE)
            percent=rule.percentages[index]
            val best=reference(rows)
            ref=measured.firstOrNull { it.attempt==best }
            percentage(plan,best,percent,rule.stepKg,rack)
        }
        ProgramProgressMode17.MANUAL -> error("Handled above")
    }
    val next=proposal.target?.let(::adapted)
    return ProgramProgress17(resolved.revision,slotId,slot.movementId,goal=next,formulaReason=proposal.reason,
        receipt=receipt.takeIf { next!=null },reference=ref,
        estimated1RmKg=ref?.let { Metrics.maxKg(it.attempt.kg,it.attempt.reps) },percent=percent,
        original=slot,source=resolved.source,weekId=resolved.weekId)
}

/** The caller supplies the shown/current snapshot. Persist the returned receipt and goals in the
 * same transaction; no preview, retry, or process restart consumes evidence by itself.
 */
data class AppliedProgramProgress17(val updated:ProgramDay17,val applied:Set<ProgressReceipt17>)
fun confirmProgramProgress17(
    programId:String,current:ResolvedProgramDay17,shown:ProgramProgress17,receipts:Set<ProgressReceipt17>,
):AppliedProgramProgress17? {
    val target=shown.goal ?: return null
    if(current.frozen || current.revision!=shown.revision || current.source!=shown.source ||
        current.weekId!=shown.weekId || current.day.slots.none {
            it==shown.original && it.id==shown.slotId && it.movementId==shown.movementId &&
                it.steps.map { s->s.id }==target.steps.map { s->s.id }
        }) return null
    val receipt=shown.receipt
    if(receipt!=null && (receipt in receipts || receipt.programId!=programId || receipt.dayId!=current.day.id ||
        receipt.slotId!=shown.slotId || current.deload)) return null
    val updated=current.day.copy(slots=current.day.slots.map { if(it.id==shown.slotId) target else it })
    return AppliedProgramProgress17(updated,if(receipt==null) receipts else receipts+receipt)
}
