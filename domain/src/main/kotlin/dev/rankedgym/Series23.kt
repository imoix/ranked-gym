package dev.rankedgym

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.TreeMap

fun seriesMonday23(day:LocalDate):LocalDate = day.with(DayOfWeek.MONDAY)
data class SeriesOccurrence23(val programId:String,val dayId:String,val source:LocalDate)
data class SeriesWorkout23(val id:String,val date:LocalDate,val occurrence:SeriesOccurrence23?=null,
    val allowDateMatch:Boolean=true)
data class SeriesRule23(val program:ProgramSnapshot17?, val calendar:ProgramCalendar17?, val freeTarget:Int?=null) {
    init { require((program==null)==(calendar==null) && (freeTarget==null || freeTarget in 1..7)) }
}
enum class SeriesStatus23 { NO_GOAL, OPEN, COMPLETE, FROZEN, MISSED }
data class SeriesWeek23(val monday:LocalDate,val target:Int,val done:Int,val status:SeriesStatus23,val deload:Boolean)
data class SeriesSummary23(val weeks:List<SeriesWeek23>,val streak:Int,val longest:Int) {
    val current:SeriesWeek23 get()=weeks.last()
}

/** Monday–Sunday in diary dates. Each known plan applies from its explicit local effective date.
 * Unknown weeks never inherit the current template. Count only actual scheduled occurrences,
 * by original stable source plus program/day IDs; moving across a Sunday moves the weekly goal.
 * A manual legacy finish can match one slot on its diary date, never another weekday.
 * In free mode a full week at an explicit, unchanged cadence counts distinct training dates.
 * No-goal, paused and frozen weeks bridge successful weeks without awarding another one.
 * A current week can succeed early, but is never marked missed until the following Monday.
 */
object Series23 {
    fun replay(rules:Map<LocalDate,SeriesRule23>, workouts:List<SeriesWorkout23>,
               freezes:Set<LocalDate>, today:LocalDate):SeriesSummary23 {
        val timeline=TreeMap(rules)
        val thisMonday=seriesMonday23(today)
        val first=timeline.floorKey(today)?.let { seriesMonday23(timeline.firstKey()) } ?: thisMonday
        var monday=first
        val byDate=hashSetOf<LocalDate>()
        val manual=hashSetOf<LocalDate>()
        val scheduled=hashSetOf<SeriesOccurrence23>()
        val ids=hashSetOf<String>()
        for(w in workouts) {
            if(w.date>today || !ids.add(w.id)) continue
            byDate+=w.date
            if(w.occurrence!=null) scheduled+=w.occurrence
            else if(w.allowDateMatch) manual+=w.date
        }
        // A dated calendar edit may intentionally move/cancel an old uncompleted source.
        // Interpret only explicit exceptions backwards, never a newer recurring schedule.
        val desired=mutableMapOf<Pair<String,LocalDate>,LocalDate?>()
        val additions=mutableMapOf<Pair<String,LocalDate>,SeriesOccurrence23>()
        val priorChanges=mutableMapOf<String,Map<LocalDate,LocalDate?>>()
        for((effective,rule) in timeline.headMap(today,true)) {
            val p=rule.program ?: continue
            val c=rule.calendar ?: continue
            val prev=priorChanges[p.programId].orEmpty()
            for(source in prev.keys + c.changes.keys) {
                if(prev.containsKey(source)==c.changes.containsKey(source) && prev[source]==c.changes[source]) continue
                val key=p.programId to source
                val destination=if(c.changes.containsKey(source)) c.changes[source] else source
                desired[key]=destination
                additions.remove(key)
                if(destination!=null && destination<effective) c.sourceDay(p,source)?.let {
                    additions[key]=SeriesOccurrence23(p.programId,it,source)
                }
            }
            priorChanges[p.programId]=c.changes
        }
        val addByDate=additions.entries.groupBy { desired[it.key] }
        val weeks=mutableListOf<SeriesWeek23>()
        var streak=0; var best=0
        while(monday<=thisMonday) {
            val slots=linkedMapOf<SeriesOccurrence23,LocalDate>()
            val opted=mutableListOf<Int?>()
            var deload=false
            for(i in 0L..6L) {
                val d=monday.plusDays(i)
                val rule=timeline.floorEntry(d)?.value
                val p=rule?.program; val c=rule?.calendar
                if(p==null || c==null) { opted+=rule?.freeTarget; continue }
                val period=c.sequence.at(p,d)
                if(period.paused || period.incompatible) { opted+=null; continue }
                val a=c.appointment(p,d)
                if(a!=null) {
                    val key=a.programId to a.source
                    if(!desired.containsKey(key) || desired[key]==d)
                        slots[SeriesOccurrence23(a.programId,a.dayId,a.source)]=d
                }
                for(change in addByDate[d].orEmpty())
                    if(change.value.programId==p.programId) slots[change.value]=d
                opted+=if(period.fixed==null && a==null) rule.freeTarget else null
                if(period.week?.deload==true) deload=true
            }
            val free=if(slots.isEmpty() && opted.distinct().size==1) opted.first() else null
            val target=free ?: slots.size
            val done=if(free!=null) (0L..6L).count{monday.plusDays(it) in byDate}.coerceAtMost(free)
                else slots.count { (key,date) -> date<=today && (key in scheduled || date in manual) }
            val state=when {
                target==0 -> SeriesStatus23.NO_GOAL
                done>=target -> SeriesStatus23.COMPLETE
                monday in freezes -> SeriesStatus23.FROZEN
                monday==thisMonday -> SeriesStatus23.OPEN
                else -> SeriesStatus23.MISSED
            }
            if(state==SeriesStatus23.COMPLETE) {streak++; best=maxOf(streak,best)}
            if(state==SeriesStatus23.MISSED) streak=0
            weeks+=SeriesWeek23(monday,target,done,state,deload)
            if(monday==thisMonday) break
            monday=monday.plusWeeks(1)
        }
        return SeriesSummary23(weeks,streak,best)
    }
}