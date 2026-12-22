package dev.rankedgym

import android.content.SharedPreferences
import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val PROGRAM_WORKSPACE_KEY17="program17"
private const val MAX_PLAN_PAYLOAD17=1_000_000
private val programStoreGate17=Any()

data class NamedProgramBlock17(val title:String,val block:ProgramBlock17) {
    init { require(title.isNotBlank() && title.length<=40 && title.none { it.isISOControl() }) }
}

data class ProgramSlotRule17(val programId:String,val slotId:String,val selected:ProgramProgressRule17) {
    init {
        val r=selected
        require(listOf(programId,slotId).all { it.isNotBlank() && it.length<=120 })
        require(r.stepKg in .001..20.0 && r.minReps in 1..200 && r.maxReps in 1..200 &&
            r.minReps<r.maxReps && r.reserve in 0..5 &&
            r.percentages.size in 1..12 && r.percentages.all { it in 1..100 })
        require(r.mode!=ProgramProgressMode17.PERCENT || r.percentages.size==1 || r.cycleStart!=null)
    }
}

data class ProgramWorkspace17(
    val generation:Long=0,
    val ledgers:Map<String,ProgramLedger17> = emptyMap(),
    val activeId:String?=null,
    val blocks:List<NamedProgramBlock17> = emptyList(),
    val calendars:Map<String,ProgramCalendar17> = emptyMap(),
    val swaps:List<ProgramSwap17> = emptyList(),
    val receipts:Set<ProgressReceipt17> = emptySet(),
    val skipChoice:ProgramSkipChoice17 = ProgramSkipChoice17.ASK,
    val rules:List<ProgramSlotRule17> = emptyList(),
) {
    init {
        require(generation in 0..Long.MAX_VALUE && ledgers.size<=40 && blocks.size<=120 && swaps.size<=1000 && receipts.size<=5000)
        require(ledgers.all { (id,ledger) -> id==ledger.current.programId && ledger.versions.size<=250 })
        require(activeId==null || activeId in ledgers)
        require(blocks.distinctBy { it.block.id to it.block.revision }.size==blocks.size &&
            blocks.all { it.block.programId in ledgers })
        require(calendars.keys.all { it in ledgers } && calendars.all { (id,cal)->
            cal.sequence.segments.all { it.block.programId==id } && cal.changes.size<=3000 &&
                cal.sequence.baseVersions.size<=1000 && cal.sequence.pauses.size<=1000
        })
        require(swaps.distinctBy { it.id }.size==swaps.size && swaps.all { it.programId in ledgers })
        require(rules.size<=1000 && rules.distinctBy { it.programId to it.slotId }.size==rules.size && rules.all { it.programId in ledgers })
        require(receipts.all { it.programId in ledgers && it.sessionId.isNotBlank() && it.sessionId.length<=120 &&
            it.dayId.isNotBlank() && it.dayId.length<=120 && it.slotId.isNotBlank() && it.slotId.length<=120 })
    }
    val active:ProgramSnapshot17? get()=activeId?.let { ledgers[it]?.current }
    fun calendar(id:String)=calendars[id] ?: ProgramCalendar17(ProgramSequence17())
}

// An explicit, versioned on-disk document. No Java object serialization or arbitrary class tags.
@Serializable private data class WStep17(val id:String,val reps:Int,val kg:Double?,val warm:Boolean)
@Serializable private data class WSlot17(val id:String,val move:String,val name:String,val steps:List<WStep17>,val link:String?=null)
@Serializable private data class WDay17(val id:String,val title:String,val slots:List<WSlot17>)
@Serializable private data class WProgram17(val id:String,val revision:Long,val name:String,val days:List<WDay17>)
@Serializable private data class WWeek17(val id:String,val days:List<WDay17>,val fixed:Map<Int,String>?,val deload:Boolean)
@Serializable private data class WBlock17(val id:String,val revision:Long,val program:String,val weeks:List<WWeek17>)
@Serializable private data class WNamedBlock17(val title:String,val block:WBlock17)
@Serializable private data class WSegment17(val from:String,val block:WBlock17,val repeats:Int?)
@Serializable private data class WPause17(val from:String,val through:String?)
@Serializable private data class WCalendar17(val segments:List<WSegment17>,val base:Map<Int,String>?,val pauses:List<WPause17>,
    val baseVersions:Map<String,Map<Int,String>>,val changes:Map<String,String?>)
@Serializable private data class WSwap17(val id:String,val program:String,val day:String,val slot:String,val move:String,val name:String,val source:String,val scope:String)
@Serializable private data class WReceipt17(val session:String,val program:String,val day:String,val slot:String)
@Serializable private data class WRule17(val program:String,val slot:String,val mode:String,val step:Double,
    val min:Int,val max:Int,val reserve:Int,val percents:List<Int>,val date:String?)
@Serializable private data class WWorkspace17(
    val format:Int,val generation:Long,val ledgers:Map<String,List<WProgram17>>,val active:String?,
    val blocks:List<WNamedBlock17>,val calendars:Map<String,WCalendar17>,val swaps:List<WSwap17>,
    val receipts:List<WReceipt17>,val skip:String,val rules:List<WRule17> = emptyList(),
)

private fun ProgramDay17.wire()=WDay17(id,title,slots.map { slot ->
    WSlot17(slot.id,slot.movementId,slot.recordedName,slot.steps.map { WStep17(it.id,it.goal.reps,it.goal.kg,it.goal.warm) },slot.linkId)
})
private fun WDay17.domain()=ProgramDay17(id,title,slots.map { slot ->
    ProgramSlot17(slot.id,slot.move,slot.name,slot.steps.map { ProgramStep17(it.id,SetGoal(it.reps,it.kg,it.warm)) },slot.link)
})
private fun ProgramBlock17.wire()=WBlock17(id,revision,programId,weeks.map {
    WWeek17(it.id,it.days.toSortedMap().values.map { day -> day.wire() },it.fixed?.toSortedMap(),it.deload)
})
private fun WBlock17.domain()=ProgramBlock17(id,revision,program,weeks.map {
    require(it.days.map { d->d.id }.distinct().size==it.days.size)
    ProgramWeek17(it.id,it.days.associate { day->day.id to day.domain() },it.fixed,it.deload)
})
private fun ProgramCalendar17.wire()=WCalendar17(
    sequence.segments.map { WSegment17(it.start.toString(),it.block.wire(),it.repeats) },
    sequence.baseFixed?.toSortedMap(),
    sequence.pauses.map { WPause17(it.from.toString(),it.through?.toString()) },
    sequence.baseVersions.toSortedMap().mapKeys { it.key.toString() }.mapValues { it.value.toSortedMap() },
    changes.toSortedMap().mapKeys { it.key.toString() }.mapValues { it.value?.toString() },
)
private fun restoreDate17(raw:String):LocalDate=LocalDate.parse(raw).also { require(it.year in 1970..9999 && it.toString()==raw) }
private fun WCalendar17.domain()=ProgramCalendar17(
    ProgramSequence17(segments.map { ProgramSegment17(restoreDate17(it.from),it.block.domain(),it.repeats) },base,
        pauses.map { ProgramPause17(restoreDate17(it.from),it.through?.let(::restoreDate17)) },
        baseVersions.mapKeys { restoreDate17(it.key) }),
    changes.mapKeys { restoreDate17(it.key) }.mapValues { it.value?.let(::restoreDate17) },
)

fun encodeProgramWorkspace17(state:ProgramWorkspace17):String = with(state) {
    val w=WWorkspace17(1,generation,
        ledgers.toSortedMap().mapValues { it.value.versions.map { v -> WProgram17(v.programId,v.revision,v.name,v.days.map { d->d.wire() }) } },
        activeId,blocks.map { WNamedBlock17(it.title,it.block.wire()) },calendars.toSortedMap().mapValues { it.value.wire() },
        swaps.map { WSwap17(it.id,it.programId,it.dayId,it.slotId,it.moveId,it.recordedName,it.effectiveSource.toString(),it.scope.name) },
        receipts.sortedWith(compareBy({it.programId},{it.dayId},{it.slotId},{it.sessionId}))
            .map { WReceipt17(it.sessionId,it.programId,it.dayId,it.slotId) },skipChoice.name,
        rules.sortedWith(compareBy({it.programId},{it.slotId})).map { b->b.selected.let {
            WRule17(b.programId,b.slotId,it.mode.name,it.stepKg,it.minReps,it.maxReps,it.reserve,it.percentages,it.cycleStart?.toString())
        } })
    Json.encodeToString(w).also { require(it.toByteArray(Charsets.UTF_8).size<=MAX_PLAN_PAYLOAD17) }
}

fun decodeProgramWorkspace17(raw:String):ProgramWorkspace17 {
    require(raw.length<=MAX_PLAN_PAYLOAD17 && raw.toByteArray(Charsets.UTF_8).size<=MAX_PLAN_PAYLOAD17)
    val w=Json.decodeFromString<WWorkspace17>(raw)
    require(w.format==1 && w.receipts.distinct().size==w.receipts.size)
    return ProgramWorkspace17(w.generation,w.ledgers.mapValues { l ->
        ProgramLedger17(l.value.map { ProgramSnapshot17(it.id,it.revision,it.name,it.days.map { d->d.domain() }) })
    },w.active,w.blocks.map { NamedProgramBlock17(it.title,it.block.domain()) },w.calendars.mapValues { it.value.domain() },
        w.swaps.map { ProgramSwap17(it.id,it.program,it.day,it.slot,it.move,it.name,restoreDate17(it.source),ProgramSwapScope17.valueOf(it.scope)) },
        w.receipts.map { ProgressReceipt17(it.session,it.program,it.day,it.slot) }.toSet(),ProgramSkipChoice17.valueOf(w.skip),
        w.rules.map { ProgramSlotRule17(it.program,it.slot,ProgramProgressRule17(ProgramProgressMode17.valueOf(it.mode),
            it.step,it.min,it.max,it.reserve,it.percents,it.date?.let(::restoreDate17))) })
}

fun SharedPreferences.readProgramWorkspace17():ProgramWorkspace17? =
    getString(PROGRAM_WORKSPACE_KEY17,null)?.let(::decodeProgramWorkspace17)

enum class ProgramSaveStatus17 { SAVED, STALE, INVALID, STORAGE_ERROR }
data class ProgramSaveResult17(val status:ProgramSaveStatus17,val saved:ProgramWorkspace17?=null)

/** The receipt, updated goal, active choice and optional legacy plan mirror use one preference edit.
 * Read old values inside the gate to reject a stale preview. Caller invokes off the UI thread. */
fun SharedPreferences.saveProgramWorkspace17(
    expectedGeneration:Long?,draft:ProgramWorkspace17,mirrorLegacyPlan:Boolean=false,book:ExerciseBook=ExerciseBook(),
    importedExchange25:ExchangeDoc25?=null,
):ProgramSaveResult17 = synchronized(programStoreGate17) {
    fun fail(status:ProgramSaveStatus17)=ProgramSaveResult17(status)
    val actual=try { readProgramWorkspace17() } catch (_:Exception) { return@synchronized fail(ProgramSaveStatus17.INVALID) }
    if(actual?.generation!=expectedGeneration || draft.generation!=(actual?.generation ?: 0L))
        return@synchronized fail(ProgramSaveStatus17.STALE)
    val next=runCatching { draft.copy(generation=Math.addExact(draft.generation,1L)) }.getOrNull()
        ?: return@synchronized fail(ProgramSaveStatus17.INVALID)
    val raw=runCatching { encodeProgramWorkspace17(next).also { decodeProgramWorkspace17(it) } }.getOrNull()
        ?: return@synchronized fail(ProgramSaveStatus17.INVALID)
    val priorPlan=getString("plan",null)
    val mirror=if(mirrorLegacyPlan && next.active!=null) {
        runCatching { legacyProgramMirror17(next.active!!,book) }.getOrNull()
            ?: return@synchronized fail(ProgramSaveStatus17.INVALID)
    } else null
    val edit=edit().putString(PROGRAM_WORKSPACE_KEY17,raw)
    if(importedExchange25!=null) {
        val snapshot=next.active ?: return@synchronized fail(ProgramSaveStatus17.INVALID)
        val saved=runCatching {
            val old=decodeProgramExchangeMap25(getString(PROGRAM_EXCHANGE_MAP_KEY25,null))
            encodeProgramExchangeMap25(old+("${snapshot.programId}:${snapshot.revision}" to importedExchange25))
        }.getOrNull() ?: return@synchronized fail(ProgramSaveStatus17.INVALID)
        edit.putString(PROGRAM_EXCHANGE_MAP_KEY25,saved)
    }
    if(mirror!=null && mirror!=priorPlan) {
        if(priorPlan!=null) edit.putString("priorPlan",priorPlan)
        edit.putString("plan",mirror)
    }
    if(edit.commit()) ProgramSaveResult17(ProgramSaveStatus17.SAVED,next) else fail(ProgramSaveStatus17.STORAGE_ERROR)
}

/** Legacy JSON remains a plan-view compatibility adapter. The typed store's day IDs are never
 * replaced by these titles; display titles are disambiguated only for old consumers. */
fun legacyProgramMirror17(plan:ProgramSnapshot17,book:ExerciseBook):String {
    val titles=mutableListOf<String>()
    val all=book.all.associateBy { it.id }
    val legacy=plan.days.map { day ->
        val title=freshTitle(day.title,titles)
        titles+=title
        PlanDay(title,day.slots.map { slot ->
            val actual=requireNotNull(all[slot.movementId])
            require(actual.id !in book.hidden)
            slot.target().copy(name=actual.name,movementId=actual.id)
        })
    }
    return planJson(legacy).also { parsePlan(it,book) }
}

/** Non-mutating import for the actual v1 plan, older block and calendar. Calling it never starts
 * an effort/session, replaces an archive, or changes current plan/preferences. */
fun migrateProgramWorkspace17(prefs:SharedPreferences,book:ExerciseBook,programId:String,name:String):ProgramWorkspace17 {
    val v1Block=readBlock(prefs.getString("block",null),book)
    val raw=prefs.getString("plan",null) ?: v1Block?.base ?: error("No legacy plan")
    val activeLegacy=parsePlan(raw,book)
    val base=migratePlan17(programId,name,activeLegacy) { book.find(it)?.id }
    val oldBlockBase=v1Block?.let { parsePlan(it.base,book) }
    val priorBlockPlan=oldBlockBase?.takeIf { it!=activeLegacy }?.let {
        migratePlan17(programId+":old",name.take(30)+" · 1",it) { movement -> book.find(movement)?.id }
    }
    val importedBlock=v1Block?.let { b ->
        val owner=priorBlockPlan ?: base
        val domain=migrateLegacyBlock17("$programId:block",owner,b.weeks.map { parsePlan(it,book) }) { book.find(it)?.id }
        NamedProgramBlock17(name,domain)
    }
    val segment=if(importedBlock!=null && v1Block?.enabled==true && priorBlockPlan==null)
        listOf(ProgramSegment17(LocalDate.ofEpochDay(v1Block.start),importedBlock.block,if(v1Block.repeating) null else 1)) else emptyList()
    val legacyCal=prefs.schedule()
    val cal=migrateLegacyCalendar17(legacyCal,ProgramSequence17(segments=segment)) { title ->
        base.days.singleOrNull { it.title==title }?.id
    }
    val ledgers=listOfNotNull(base,priorBlockPlan).associate { it.programId to ProgramLedger17(listOf(it)) }
    return ProgramWorkspace17(ledgers=ledgers,activeId=programId,calendars=mapOf(programId to cal),
        blocks=listOfNotNull(importedBlock),skipChoice=legacySkipChoice17(prefs.getString("missChoice",null)))
}

@Serializable private data class WFrozenDay17(val version:Int,val program:String,val revision:Long,val source:String,val day:WDay17,val scheduled:Boolean=false)

fun encodeFrozenProgramDay17(value:FrozenProgramDay17):String =
    Json.encodeToString(WFrozenDay17(1,value.programId,value.revision,value.source.toString(),value.day.wire(),value.scheduled))
        .also { require(it.toByteArray(Charsets.UTF_8).size<=200_000) }

fun decodeFrozenProgramDay17(raw:String):FrozenProgramDay17 {
    require(raw.length<=200_000 && raw.toByteArray(Charsets.UTF_8).size<=200_000)
    val w=Json.decodeFromString<WFrozenDay17>(raw)
    require(w.version==1)
    return FrozenProgramDay17(w.program,w.revision,restoreDate17(w.source),w.day.domain(),w.scheduled)
}

data class ProgramStart17(val appointment:ProgramAppointment17?,val resolved:ResolvedProgramDay17,val frozen:FrozenProgramDay17)

/** The diary calls this only after the user's start choice. Persist frozen in the same operation
 * as the new session; on resume use its stored content rather than resolving current rules again.
 */
fun resolveProgramStart17(
    workspace:ProgramWorkspace17,date:LocalDate,requestedDayId:String?=null,lastCompletedDayId:String?=null,
    excluded:Set<String> = emptySet(),
):ProgramStart17? {
    val program=workspace.active ?: return null
    val cal=workspace.calendar(program.programId)
    val app=cal.appointment(program,date)?.takeIf { requestedDayId==null || it.dayId==requestedDayId }
    val dayId=app?.dayId ?: requestedDayId ?: cal.sequence.queue(program,date,lastCompletedDayId)?.id ?: return null
    val source=app?.source ?: date
    val resolved=resolveProgramDay17(program,cal.sequence,dayId,source,workspace.swaps,excluded=excluded) ?: return null
    if(resolved.day.slots.any { it.movementId in excluded }) return null
    return ProgramStart17(app,resolved,FrozenProgramDay17(program.programId,program.revision,source,resolved.day,scheduled=app!=null))
}
