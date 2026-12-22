package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Series23Test {
    private val mon = LocalDate.parse("2026-12-07")
    private val p = ProgramSnapshot17("p",1,"P",listOf(ProgramDay17("day","Day",listOf(ProgramSlot17("slot","rg001","Squat",listOf(ProgramStep17("step",SetGoal(5,null,false))))))))
    private fun fixed(n:Int) = SeriesRule23(p,ProgramCalendar17(ProgramSequence17(baseFixed=(1..n).associateWith { "day" })))
    private fun workout(i:Int,actual:Int=i) = SeriesWorkout23("s$i",mon.plusDays(actual.toLong()),SeriesOccurrence23("p","day",mon.plusDays(i.toLong())))
    private fun summary(last:Int,rule:SeriesRule23,work:List<SeriesWorkout23>,frozen:Set<LocalDate> = emptySet()) =
        Series23.replay(mapOf(mon to rule),work,frozen,mon.plusDays(last.toLong()))
    @Test fun actualPlanTwoThreeFive() {
        for(n in listOf(2,3,5)) {
            val a=summary(6,fixed(n),(0 until n).map{workout(it)})
            assertEquals(n,a.current.target); assertEquals(n,a.current.done); assertEquals(1,a.streak)
        }
    }
    @Test fun restIncompleteOpenAndClosedWeek() {
        val work=listOf(workout(0),workout(1))
        val pending=summary(7,fixed(2),work)
        assertEquals(1,pending.streak); assertEquals(SeriesStatus23.OPEN,pending.current.status)
        assertEquals(0,summary(14,fixed(2),work).streak)
        assertEquals(1,summary(14,fixed(2),work,setOf(mon.plusWeeks(1))).streak)
    }
    @Test fun backdatedRemovalAndRestoreIdempotent() {
        val full=listOf(workout(0),workout(1),workout(7),workout(8))
        assertEquals(2,summary(14,fixed(2),full).streak)
        assertEquals(1,summary(14,fixed(2),full.drop(1)).streak)
        assertEquals(2,summary(14,fixed(2),full+full).streak)
    }
    @Test fun crossWeekMoveAndCancelledSlot() {
        val cal=fixed(2).calendar!!.copy(changes=mapOf(mon to mon.plusDays(9),mon.plusDays(1) to null))
        val work=listOf(workout(0,9),workout(7),workout(8))
        val a=summary(13,SeriesRule23(p,cal),work)
        assertEquals(SeriesStatus23.NO_GOAL,a.weeks.first().status)
        assertEquals(3,a.current.target); assertEquals(3,a.current.done)
        assertEquals(1,a.streak)
    }
    @Test fun explicitLateMoveDoesNotChargeTwoWeeksOrCountOneCompletionTwice() {
        val old=fixed(1)
        val moved=old.copy(calendar=old.calendar!!.copy(changes=mapOf(mon to mon.plusDays(9))))
        val rules=mapOf(mon to old,mon.plusWeeks(1) to moved)
        val a=Series23.replay(rules,listOf(workout(0,9),workout(7)),emptySet(),mon.plusDays(10))
        assertEquals(listOf(0,2),a.weeks.map{it.target}); assertEquals(1,a.streak)
        val cancelled=old.copy(calendar=old.calendar.copy(changes=mapOf(mon to null)))
        val b=Series23.replay(rules + (mon.plusDays(10) to cancelled),listOf(workout(0,9),workout(7)),emptySet(),mon.plusDays(10))
        assertEquals(listOf(0,1),b.weeks.map{it.target})
    }
    @Test fun restoringExplicitMoveCanRestorePastRequirement() {
        val old=fixed(1)
        val moved=old.copy(calendar=old.calendar!!.copy(changes=mapOf(mon to mon.plusDays(9))))
        val a=Series23.replay(mapOf(mon to moved,mon.plusWeeks(1) to old),
            listOf(workout(0),workout(7)),emptySet(),mon.plusDays(10))
        assertEquals(listOf(1,1),a.weeks.map{it.target}); assertEquals(2,a.streak)
    }
    @Test fun pausedWeekAndDeloadUseActualSchedule() {
        val week=ProgramWeek17("light",fixed=mapOf(2 to "day"),deload=true)
        val block=ProgramBlock17("b",1,"p",listOf(week))
        val seq=ProgramSequence17(listOf(ProgramSegment17(mon,block,null)),pauses=listOf(ProgramPause17(mon.plusWeeks(1),mon.plusDays(13))))
        val a=summary(13,SeriesRule23(p,ProgramCalendar17(seq)),listOf(workout(1)))
        assertEquals(1,a.weeks.first().target); assertTrue(a.weeks.first().deload)
        assertEquals(SeriesStatus23.NO_GOAL,a.current.status); assertEquals(1,a.streak)
    }
    @Test fun neutralFreeWeekAndOptInTarget() {
        val workouts=listOf(SeriesWorkout23("a",mon),SeriesWorkout23("b",mon),SeriesWorkout23("c",mon.plusDays(1)))
        val free=SeriesRule23(p,ProgramCalendar17(ProgramSequence17()))
        assertEquals(SeriesStatus23.NO_GOAL,summary(6,free,workouts).current.status)
        assertEquals(2,summary(6,free.copy(freeTarget=2),workouts).current.done)
        assertEquals(0,summary(6,free.copy(freeTarget=3),workouts).streak)
    }
    @Test fun revisionsDontRegradeOlderDaysAndUnknownPastNeutral() {
        val end=mon.plusWeeks(2)
        val a=Series23.replay(mapOf(mon to fixed(2),mon.plusWeeks(1) to fixed(5)),
            listOf(workout(0),workout(1)),emptySet(),end)
        assertEquals(listOf(2,5,5),a.weeks.map{it.target})
        assertEquals(0,a.streak); assertEquals(1,a.longest)
        val none=Series23.replay(emptyMap(),emptyList(),emptySet(),mon)
        assertEquals(0,none.current.target)
    }
    @Test fun unfinishedWeekAndFutureCompletionDoNotCount() {
        val a=summary(0,fixed(2),listOf(workout(0),workout(1),workout(0)))
        assertEquals(1,a.current.done); assertEquals(SeriesStatus23.OPEN,a.current.status)
    }
    @Test fun duplicatesOnSameSlotAndWrongProgramDoNotCount() {
        val bad=SeriesWorkout23("wrong",mon.plusDays(1),SeriesOccurrence23("other","day",mon.plusDays(1)))
        val a=summary(6,fixed(2),listOf(workout(0),workout(0).copy(id="duplicate"),bad))
        assertEquals(1,a.current.done)
    }
}