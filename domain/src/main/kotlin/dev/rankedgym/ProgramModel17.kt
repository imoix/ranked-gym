package dev.rankedgym

import java.util.Collections

internal fun programId17(id:String):Boolean =
    id.length in 1..120 && id.all { it.isLetterOrDigit() || it in "._:-" }
private fun title17(title:String)=title.length in 1..40 && title == title.trim() && title.none { it.isISOControl() }

data class ProgramStep17(val id:String,val goal:SetGoal) {
    init { require(programId17(id) && goal.valid()) }
}

data class ProgramSlot17(
    val id:String, val movementId:String, val recordedName:String,
    val steps:List<ProgramStep17>, val linkId:String?=null,
) {
    init {
        require(programId17(id) && programId17(movementId) && (linkId==null || programId17(linkId)))
        require(recordedName.isNotBlank() && recordedName.length<=80 && recordedName.none { it.isISOControl() })
        require(steps.map { it.id }.distinct().size==steps.size)
        val warm=steps.takeWhile { it.goal.warm }.size
        require(warm<=8 && steps.size-warm in 1..20 && steps.drop(warm).none { it.goal.warm })
    }

    fun target():Target =
        steps.first { !it.goal.warm }.goal.let { Target(recordedName,steps.count { !it.goal.warm },it.reps,it.kg,steps.map { row -> row.goal },movementId) }

    fun replaceMovement(id:String,name:String):ProgramSlot17 =
        if (movementId==id) copy(recordedName=name)
        else copy(movementId=id,recordedName=name,steps=steps.map { it.copy(goal=it.goal.copy(kg=null)) })
}

data class ProgramDay17(val id:String,val title:String,val slots:List<ProgramSlot17>) {
    init {
        require(programId17(id) && title17(title) && slots.size in 1..30)
        require(slots.map { it.id }.distinct().size==slots.size)
        require(slots.map { it.movementId }.distinct().size==slots.size)
        val members=slots.mapIndexedNotNull { i,s -> s.linkId?.let { it to i } }.groupBy({ it.first },{ it.second })
        require(members.values.all { it.size>=2 && it.last()-it.first()+1==it.size })
    }

    fun asLegacy()=PlanDay(title,slots.map { it.target() })
}

data class ProgramSnapshot17(val programId:String,val revision:Long,val name:String,val days:List<ProgramDay17>) {
    init {
        require(programId17(programId) && revision in 1..Long.MAX_VALUE && title17(name) && days.size in 1..31)
        require(days.map { it.id }.distinct().size==days.size)
        require(days.flatMap { it.slots }.map { it.id }.distinct().size==days.sumOf { it.slots.size })
        val steps=days.flatMap { it.slots }.flatMap { it.steps }
        require(steps.map { it.id }.distinct().size==steps.size)
        val links=days.flatMap { d -> d.slots.mapNotNull { it.linkId }.distinct() }
        require(links.distinct().size==links.size)
    }
    fun day(id:String):ProgramDay17?=days.firstOrNull { it.id==id }
}

data class ProgramDiff17(
    val addedDays:Set<String>, val removedDays:Set<String>, val changedDays:Set<String>, val dayOrderChanged:Boolean,
    val nameChanged:Boolean=false,
)
fun comparePrograms17(before:ProgramSnapshot17,after:ProgramSnapshot17):ProgramDiff17 {
    require(before.programId==after.programId)
    val old=before.days.associateBy { it.id }
    val new=after.days.associateBy { it.id }
    val common=old.keys intersect new.keys
    return ProgramDiff17(new.keys-old.keys,old.keys-new.keys,common.filter { old[it]!=new[it] }.toSet(),
        old.keys.filter { it in common } != new.keys.filter { it in common },before.name!=after.name)
}

/** Pure revision transitions: preview leaves the ledger unchanged. Confirm with the revision
 * originally shown, preventing a stale overwrite. Historical records keep their snapshot ID. */
class ProgramLedger17(versions:List<ProgramSnapshot17>) {
    val versions:List<ProgramSnapshot17> = Collections.unmodifiableList(versions.map { it.freeze17() })
    init {
        require(this.versions.isNotEmpty())
        require(this.versions.all { it.programId==this.versions.first().programId })
        require(this.versions.zipWithNext().all { (old,new) -> old.revision<new.revision })
    }
    val current:ProgramSnapshot17 get()=versions.last()
    fun previewRestore(revision:Long):ProgramDiff17? =
        versions.find { it.revision==revision }?.let { comparePrograms17(current,it) }
    fun append(expectedCurrent:Long,draft:ProgramSnapshot17):ProgramLedger17? =
        if (expectedCurrent!=current.revision || draft.programId!=current.programId ||
            current.revision==Long.MAX_VALUE || (draft.name==current.name && draft.days==current.days)) null
        else ProgramLedger17(versions + draft.copy(revision=current.revision+1))
    fun restore(expectedCurrent:Long,revision:Long):ProgramLedger17? =
        versions.find { it.revision==revision }?.let { append(expectedCurrent,it) }
}

/** Bridge after existing strict v1 JSON decoder; generate IDs under the caller's stable program
 * ID once. A renamed legacy title is not used to derive any permanent identifier. */
fun migratePlan17(programId:String,name:String,legacy:List<PlanDay>,resolveMovement:(String)->String?):ProgramSnapshot17 {
    require(programId17(programId) && programId.length<=80)
    return ProgramSnapshot17(programId,1,name,legacy.mapIndexed { d,day ->
        val dayId="$programId:d${d+1}"
        ProgramDay17(dayId,day.title,day.items.mapIndexed { i,slot ->
            require(slot.valid())
            val slotId="$dayId:m${i+1}"
            ProgramSlot17(slotId,slot.movementId ?: requireNotNull(resolveMovement(slot.name)),slot.name,
                slot.expanded().mapIndexed { j,step -> ProgramStep17("$slotId:s${j+1}",step) })
        })
    })
}

internal fun ProgramDay17.freeze17():ProgramDay17 = copy(slots=Collections.unmodifiableList(slots.map {
    it.copy(steps=Collections.unmodifiableList(it.steps.toList()))
}))
private fun ProgramSnapshot17.freeze17():ProgramSnapshot17 = copy(days=Collections.unmodifiableList(days.map { it.freeze17() }))
