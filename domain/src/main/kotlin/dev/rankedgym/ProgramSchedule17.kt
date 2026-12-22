package dev.rankedgym

import java.time.LocalDate

data class ProgramWeek17(
    val id:String, val days:Map<String,ProgramDay17> = emptyMap(),
    val fixed:Map<Int,String>? = null, val deload:Boolean = false,
) {
    init {
        require(programId17(id) && days.all { (id,day) -> id==day.id })
        require(fixed.orEmpty().all { (n,id) -> n in 1..7 && programId17(id) })
    }
}

data class ProgramBlock17(val id:String,val revision:Long,val programId:String,val weeks:List<ProgramWeek17>) {
    init { require(programId17(id) && programId17(programId) && revision>=1 && weeks.size in 1..12 &&
        weeks.map { it.id }.distinct().size==weeks.size) }
    fun compatible(program:ProgramSnapshot17):Boolean {
        if (program.programId!=programId) return false
        val ids=program.days.map { it.id }.toSet()
        return weeks.all { it.days.keys.all { day -> day in ids } && it.fixed.orEmpty().values.all { day -> day in ids } }
    }
}

data class ProgramSegment17(val start:LocalDate,val block:ProgramBlock17,val repeats:Int? = 1) {
    init { require(repeats==null || repeats in 1..100) }
}

data class ProgramPause17(val from:LocalDate,val through:LocalDate?) {
    init { require(through==null || through>=from) }
    fun covers(day:LocalDate)=day>=from && (through==null || day<=through)
}

data class ProgramPeriod17(
    val date:LocalDate,val week:ProgramWeek17?,val block:ProgramBlock17?,val pass:Long?,val fixed:Map<Int,String>?,
    val paused:Boolean=false,val incompatible:Boolean=false,
)

/** Block occurrences are dated, not relative to which day happened to be completed.
 * A pause suppresses planning in its inclusive interval without rewriting elapsed weeks.
 * A finite block returns to base after its last week; the next segment can end an infinite one.
 */
data class ProgramSequence17(
    val segments:List<ProgramSegment17> = emptyList(),val baseFixed:Map<Int,String>?=null,
    val pauses:List<ProgramPause17> = emptyList(),
    val baseVersions:Map<LocalDate,Map<Int,String>> = emptyMap(),
) {
    init {
        require(segments.size<=120 && segments.zipWithNext().all { (a,b) -> a.start<b.start })
        require((baseVersions.values + listOf(baseFixed.orEmpty())).all { rule ->
            rule.all { (n,id) -> n in 1..7 && programId17(id) }
        })
    }

    fun at(program:ProgramSnapshot17,day:LocalDate):ProgramPeriod17 {
        if(pauses.any { it.covers(day) }) return ProgramPeriod17(day,null,null,null,emptyMap(),paused=true)
        val scheduled=baseVersions.keys.filter { it<=day }.maxOrNull()?.let { baseVersions[it] } ?: baseFixed
        val base=scheduled?.takeIf { rule -> rule.values.all { program.day(it)!=null } }
        val segment=segments.lastOrNull { it.start<=day }
        if(segment==null) return ProgramPeriod17(day,null,null,null,base,incompatible=scheduled!=null && base==null)
        val total=(day.toEpochDay()-segment.start.toEpochDay())/7
        val index=total%segment.block.weeks.size
        val pass=total/segment.block.weeks.size
        if(segment.repeats?.let { pass>=it }==true)
            return ProgramPeriod17(day,null,null,null,base,incompatible=scheduled!=null && base==null)
        if(!segment.block.compatible(program)) return ProgramPeriod17(day,null,null,null,base,incompatible=true)
        val week=segment.block.weeks[index.toInt()]
        return ProgramPeriod17(day,week,segment.block,pass,week.fixed ?: base)
    }

    fun queue(program:ProgramSnapshot17,day:LocalDate,lastCompletedDayId:String?):ProgramDay17? {
        val period=at(program,day)
        if(period.paused || period.fixed!=null) return null
        val i=program.days.indexOfFirst { it.id==lastCompletedDayId }
        val chosen=program.days[(i+1)%program.days.size]
        return period.week?.days?.get(chosen.id) ?: chosen
    }
}

data class ProgramAppointment17(val programId:String,val dayId:String,val source:LocalDate,val date:LocalDate)

enum class ProgramCalendarConflict17 { STALE, PAST, SOURCE_MISSING, OCCUPIED, ALREADY_STARTED, PAUSED }
data class CalendarEdit17(val updated:ProgramCalendar17?=null,val conflict:ProgramCalendarConflict17?=null)

data class ProgramCalendar17(val sequence:ProgramSequence17,val changes:Map<LocalDate,LocalDate?> = emptyMap()) {
    init {
        val targets=changes.values.filterNotNull()
        require(targets.size==targets.distinct().size && changes.none { (s,d) -> s==d })
    }
    fun sourceDay(program:ProgramSnapshot17,source:LocalDate):String? =
        sequence.at(program,source).fixed?.get(source.dayOfWeek.value)
    fun appointment(program:ProgramSnapshot17,date:LocalDate):ProgramAppointment17? {
        val inbound=changes.entries.singleOrNull { it.value==date }?.key
        if(inbound!=null) return sourceDay(program,inbound)?.let { ProgramAppointment17(program.programId,it,inbound,date) }
        if(date in changes) return null
        return sourceDay(program,date)?.let { ProgramAppointment17(program.programId,it,date,date) }
    }
    fun change(program:ProgramSnapshot17,source:LocalDate,expectedDate:LocalDate,destination:LocalDate?,
        today:LocalDate,busy:Set<LocalDate> = emptySet()):CalendarEdit17 {
        fun fail(conflict:ProgramCalendarConflict17)=CalendarEdit17(conflict=conflict)
        if (sourceDay(program,source)==null) return fail(ProgramCalendarConflict17.SOURCE_MISSING)
        val current=if(source in changes) changes[source] else source
        if (current!=expectedDate) return fail(ProgramCalendarConflict17.STALE)
        if (source in busy || current in busy) return fail(ProgramCalendarConflict17.ALREADY_STARTED)
        if(destination!=null) {
            if(destination<today) return fail(ProgramCalendarConflict17.PAST)
            if(sequence.at(program,destination).paused) return fail(ProgramCalendarConflict17.PAUSED)
            if(destination in busy) return fail(ProgramCalendarConflict17.ALREADY_STARTED)
            if(destination!=source && (sourceDay(program,destination)!=null ||
                    changes.any { (s,d) -> s!=source && d==destination }))
                return fail(ProgramCalendarConflict17.OCCUPIED)
        }
        return CalendarEdit17(copy(changes=if(destination==source) changes-source else changes+(source to destination)))
    }
    fun restore(program:ProgramSnapshot17,source:LocalDate,busy:Set<LocalDate> = emptySet()):CalendarEdit17 {
        if (source !in changes) return CalendarEdit17(conflict=ProgramCalendarConflict17.STALE)
        if (sourceDay(program,source)==null) return CalendarEdit17(conflict=ProgramCalendarConflict17.SOURCE_MISSING)
        if (source in busy || changes[source] in busy) return CalendarEdit17(conflict=ProgramCalendarConflict17.ALREADY_STARTED)
        if (changes.any { (s,d) -> s!=source && d==source }) return CalendarEdit17(conflict=ProgramCalendarConflict17.OCCUPIED)
        return CalendarEdit17(copy(changes=changes-source))
    }
    fun nextOpen(program:ProgramSnapshot17,from:LocalDate,days:Int=28,busy:Set<LocalDate> = emptySet()):LocalDate? {
        require(days in 0..366)
        return (0..days).asSequence().map { from.plusDays(it.toLong()) }
            .firstOrNull { it !in busy && !sequence.at(program,it).paused && sourceDay(program,it)==null &&
                appointment(program,it)==null }
    }
}

enum class ProgramSwapScope17 { OCCURRENCE, WEEK, FUTURE }
data class ProgramSwap17(
    val id:String,val programId:String,val dayId:String,val slotId:String,val moveId:String,val recordedName:String,
    val effectiveSource:LocalDate,val scope:ProgramSwapScope17,
) {
    init {
        require(listOf(id,programId,dayId,slotId,moveId).all(::programId17) &&
            recordedName.isNotBlank() && recordedName.length<=80 && recordedName.none { it.isISOControl() })
    }
    private fun monday(date:LocalDate)=date.minusDays((date.dayOfWeek.value-1).toLong())
    fun matches(date:LocalDate)=when(scope) {
        ProgramSwapScope17.OCCURRENCE -> date==effectiveSource
        ProgramSwapScope17.WEEK -> monday(date)==monday(effectiveSource) && date>=effectiveSource
        ProgramSwapScope17.FUTURE -> date>=effectiveSource
    }
}

class FrozenProgramDay17(val programId:String,val revision:Long,val source:LocalDate,day:ProgramDay17,
    val scheduled:Boolean=false) {
    val day:ProgramDay17=day.freeze17()
    init { require(programId17(programId) && revision>=1) }
}
data class ResolvedProgramDay17(
    val day:ProgramDay17,val revision:Long,val source:LocalDate,val weekId:String?,val deload:Boolean,
    val replacedSlots:Set<String> = emptySet(),val blockedSwaps:Set<String> = emptySet(),val frozen:Boolean = false,
)

fun resolveProgramDay17(
    program:ProgramSnapshot17, sequence:ProgramSequence17, dayId:String, source:LocalDate,
    swaps:List<ProgramSwap17> = emptyList(),previouslyStarted:FrozenProgramDay17?=null,
    excluded:Set<String> = emptySet(),
):ResolvedProgramDay17? {
    if (previouslyStarted!=null) {
        require(previouslyStarted.programId==program.programId && previouslyStarted.day.id==dayId &&
            previouslyStarted.source==source)
        return ResolvedProgramDay17(previouslyStarted.day,previouslyStarted.revision,source,null,false,frozen=true)
    }
    val base=program.day(dayId) ?: return null
    val state=sequence.at(program,source)
    if(state.paused) return null
    val week=state.week
    val chosen=week?.days?.get(dayId) ?: if(week?.deload==true) deloadProgramDay17(base) else base
    val swapped=linkedSetOf<String>()
    val blocked=linkedSetOf<String>()
    val slots=chosen.slots.toMutableList()
    for(i in slots.indices) {
        val slot=slots[i]
        val rule=swaps.asSequence().filter { it.programId==program.programId && it.dayId==dayId &&
            it.slotId==slot.id && it.matches(source) }
            .sortedWith(compareBy<ProgramSwap17> { it.scope.ordinal }.thenByDescending { it.effectiveSource }.thenByDescending { it.id })
            .firstOrNull() ?: continue
        if(rule.moveId in excluded || slots.withIndex().any { (j,x) -> i!=j && x.movementId==rule.moveId }) {
            blocked+=rule.id
            continue
        }
        if(rule.moveId!=slot.movementId) {
            slots[i]=slot.replaceMovement(rule.moveId,rule.recordedName)
            swapped+=slot.id
        }
    }
    return ResolvedProgramDay17(chosen.copy(slots=slots),program.revision,source,week?.id,week?.deload==true,swapped,blocked)
}

fun deloadProgramDay17(day:ProgramDay17):ProgramDay17 = day.copy(slots=day.slots.map { slot ->
    val warm=slot.steps.takeWhile { it.goal.warm }.size
    slot.copy(steps=slot.steps.take(warm+(slot.steps.size-warm+1)/2))
})

/** Planned calendar workload, not the sum of template days or completed real sets. */
fun plannedProgramSets17(
    program:ProgramSnapshot17, calendar:ProgramCalendar17,from:LocalDate,through:LocalDate,
    swaps:List<ProgramSwap17> = emptyList(),
):Int {
    val count=through.toEpochDay()-from.toEpochDay()
    require(count in 0..(366L*5))
    return (0..count).sumOf { offset ->
        val row=calendar.appointment(program,from.plusDays(offset))
        row?.let { resolveProgramDay17(program,calendar.sequence,it.dayId,it.source,swaps) }?.day
            ?.slots?.sumOf { it.steps.count { step -> !step.goal.warm } } ?: 0
    }
}

enum class ProgramSkipChoice17 { ASK, SKIP, MOVE, CALENDAR }
fun legacySkipChoice17(raw:String?):ProgramSkipChoice17 = when(raw) {
    null,"" -> ProgramSkipChoice17.ASK
    "skip" -> ProgramSkipChoice17.SKIP
    "move" -> ProgramSkipChoice17.MOVE
    else -> error("Invalid saved skip choice")
}

/** Convert every old dated weekly rule and exception without moving worked or skipped dates.
 * Resolve titles by the original version's exact day IDs, including prior aliases if needed.
 * Unresolved source data must be retained by the caller; this adapter fails rather than dropping it.
 */
fun migrateLegacyCalendar17(legacy:GymCalendar,sequence:ProgramSequence17,
    resolveDayId:(String)->String?):ProgramCalendar17 =
    ProgramCalendar17(sequence.copy(baseVersions=legacy.weeks.mapValues { (_,week) ->
        week.mapValues { (_,title)->requireNotNull(resolveDayId(title)) }
    }),legacy.changes)

/** Bridge after decoding all weeks with the original app adapter. Legacy recurring weekdays and
 * day positions are preserved; a replacement gets its own stable slot, not the other lift's ID.
 * Keeps every baseline step including warm-up and unset weights.
 */
fun migrateLegacyBlock17(
    id:String,base:ProgramSnapshot17,legacy:List<List<PlanDay>>,resolveMovement:(String)->String?,
):ProgramBlock17 {
    require(id.length in 1..70)
    val titleOrder=base.days.map { it.title }
    val weeks=legacy.mapIndexed { wi,week ->
        require(week.map { it.title }==titleOrder)
        val weekId="$id:w${wi+1}"
        ProgramWeek17(weekId,week.zip(base.days).associate { (day,stable) ->
            val slotsByMovement=stable.slots.associateBy { it.movementId }
            stable.id to ProgramDay17(stable.id,stable.title,day.items.mapIndexed { i,t ->
                require(t.valid())
                val move=t.movementId ?: requireNotNull(resolveMovement(t.name))
                val original=slotsByMovement[move]
                val slotId=original?.id ?: "$weekId:d${base.days.indexOf(stable)+1}:m${i+1}"
                ProgramSlot17(slotId,move,t.name,t.expanded().mapIndexed { j,goal ->
                    val old=original?.steps?.getOrNull(j)?.takeIf { it.goal.warm==goal.warm }
                    ProgramStep17(old?.id ?: "$weekId:d${base.days.indexOf(stable)+1}:m${i+1}:s${j+1}",goal)
                })
            })
        })
    }
    return ProgramBlock17(id,1,base.programId,weeks)
}
