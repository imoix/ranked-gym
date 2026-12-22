package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ProgramDomain17Test {
    private val start=LocalDate.of(2026,12,28)
    private val old=listOf(
        PlanDay("Upper",listOf(Target("Bench press",2,8,60.0,
            listOf(SetGoal(5,20.0,true),SetGoal(8,60.0),SetGoal(8,60.0))))),
        PlanDay("Lower",listOf(Target("Squat",3,5,80.0))),
    )
    private fun id(name:String)=when(name) { "Bench press"->"rg001"; "Squat"->"rg029"; "Push-ups"->"rg003"; else->null }
    private val base=migratePlan17("p","Example",old,::id)
    private val day=base.days.first()
    private val slot=day.slots.single()
    private val sequence=ProgramSequence17(baseFixed=mapOf(1 to day.id,3 to base.days.last().id))

    @Test fun migrationStableIdsRenameRepeatAndAtomicRestore() {
        assertEquals(old.first().items.first().expanded(),slot.steps.map { it.goal })
        assertEquals(old.last().items.first().expanded(),base.days.last().slots.single().steps.map { it.goal })
        val rename=base.copy(days=listOf(day.copy(title="A"),base.days.last()))
        val ledger=ProgramLedger17(listOf(base))
        assertEquals(setOf(day.id),comparePrograms17(base,rename).changedDays)
        val accepted=ledger.append(1,rename)!!
        assertNull(accepted.append(1,base))
        assertEquals("Upper",ledger.current.day(day.id)!!.title)
        val calendar=ProgramCalendar17(ProgramSequence17(baseFixed=mapOf(1 to day.id,5 to day.id)))
        assertEquals(day.id,calendar.appointment(accepted.current,start)!!.dayId)
        assertEquals(day.id,calendar.appointment(accepted.current,start.plusDays(4))!!.dayId)
        val undo=accepted.restore(2,1)!!
        assertEquals("A",undo.versions[1].day(day.id)!!.title)
        assertEquals("Upper",undo.current.day(day.id)!!.title)
        assertEquals(3L,undo.current.revision)
        val mutableSteps=slot.steps.toMutableList()
        val inProgress=day.copy(slots=listOf(slot.copy(steps=mutableSteps)))
        val frozen=FrozenProgramDay17(base.programId,base.revision,start,inProgress)
        val history=ProgramLedger17(listOf(base.copy(days=listOf(inProgress))))
        mutableSteps[0]=mutableSteps[0].copy(goal=SetGoal(10,40.0,true))
        assertEquals(20.0,frozen.day.slots.single().steps.first().goal.kg!!,0.0)
        assertEquals(20.0,history.current.days.single().slots.single().steps.first().goal.kg!!,0.0)
    }

    @Test fun allTemplateDraftsAreDistinctAndNoPrescribedWeightsOrHiddenMoves() {
        val templates=ProgramTemplates17.all
        assertEquals(13,templates.size)
        assertEquals(13,templates.map { it.id }.distinct().size)
        assertEquals(12,templates.filter { it.id!="custom" }.map { t -> t.days.map { it.items } }.distinct().size)
        for(t in templates) {
            for(english in listOf(false,true)) {
                val draft=ProgramTemplates17.open(t.id,"copy:${t.id}",english,resolveTitle={ it })
                if(t.id=="custom") {
                    assertNull(draft.plan)
                    assertEquals(1,draft.emptyDayNames.size)
                    assertNotNull(completeTemplate17("copy:custom",t.en,draft.editableDays.map { it.copy(slots=listOf(slot)) }))
                } else {
                    assertNotNull(draft.plan)
                    assertTrue(draft.plan!!.days.flatMap { it.slots }.flatMap { it.steps }.all { it.goal.kg==null })
                }
            }
        }
        val hidden=ProgramTemplates17.open("five-three-one","isolated",true,setOf("rg001"),resolveTitle={ it })
        assertEquals(setOf("rg001"),hidden.omitted)
        assertTrue(hidden.plan!!.days.all { it.slots.none { s->s.movementId=="rg001" } })
    }

    @Test fun legacyCalendarBlockPreferenceAndOriginSurviveNewYear() {
        val friday=start.plusDays(4)
        val nextMonday=start.plusWeeks(1)
        val raw=GymCalendar(mapOf(start to mapOf(1 to "Upper",3 to "Lower")),
            mapOf(start to friday,start.plusWeeks(2) to null))
        val changed=old.mapIndexed { i,d -> if(i==0) d.copy(items=listOf(Target("Push-ups",3,10))) else d }
        val block=migrateLegacyBlock17("block",base,listOf(changed,old),::id)
        val restored=migrateLegacyCalendar17(raw,ProgramSequence17(listOf(ProgramSegment17(start,block))),{
            when(it) { "Upper"->day.id; "Lower"->base.days.last().id; else->null }
        })
        assertEquals(start,restored.appointment(base,friday)!!.source)
        assertNull(restored.appointment(base,start))
        assertEquals("rg003",resolveProgramDay17(base,restored.sequence,day.id,start)!!.day.slots.single().movementId)
        assertEquals("rg001",resolveProgramDay17(base,restored.sequence,day.id,nextMonday)!!.day.slots.single().movementId)
        assertEquals("rg001",resolveProgramDay17(base,restored.sequence,day.id,start.plusWeeks(3))!!.day.slots.single().movementId)
        assertNull(restored.appointment(base,start.plusWeeks(2)))
        assertEquals(ProgramSkipChoice17.MOVE,legacySkipChoice17("move"))
        assertEquals(ProgramSkipChoice17.SKIP,legacySkipChoice17("skip"))
        assertEquals(6,plannedProgramSets17(base,restored,start,start.plusDays(6)))
    }

    @Test fun blocksObserveTwelfthWeekTransitionPauseAndIncompatiblePlan() {
        val weeks=(1..12).map { ProgramWeek17("w$it",deload=it==12) }
        val block=ProgramBlock17("block",1,base.programId,weeks)
        val after=ProgramBlock17("after",1,base.programId,listOf(ProgramWeek17("week-first",fixed=emptyMap())))
        val dates=ProgramSequence17(listOf(ProgramSegment17(start,block,null),ProgramSegment17(start.plusWeeks(13),after)),
            sequence.baseFixed,listOf(ProgramPause17(start.plusDays(2),start.plusDays(3))))
        val last=start.plusWeeks(11)
        assertEquals("w12",dates.at(base,last).week!!.id)
        val reduced=resolveProgramDay17(base,dates,day.id,last)!!
        assertTrue(reduced.deload)
        assertEquals(2,reduced.day.slots.single().steps.size)
        assertEquals(20.0,reduced.day.slots.single().steps.first().goal.kg!!,0.0)
        assertEquals(1L,dates.at(base,start.plusWeeks(12)).pass)
        assertEquals("after",dates.at(base,start.plusWeeks(13)).block!!.id)
        assertNull(dates.at(base,start.plusWeeks(14)).block)
        assertTrue(dates.at(base,start.plusDays(2)).paused)
        assertNotNull(dates.at(base.copy(programId="new"),start).takeIf { it.incompatible })
        val queue=ProgramSequence17()
        assertEquals(base.days.last(),queue.queue(base,start,day.id))
    }

    @Test fun conflictsDoNotRewriteMovesAndScopedSwapsDoNotRewriteFrozenJournal() {
        val calendar=ProgramCalendar17(sequence)
        val occupied=start.plusDays(2)
        val free=start.plusDays(1)
        assertEquals(ProgramCalendarConflict17.OCCUPIED,calendar.change(base,start,start,occupied,start).conflict)
        val moved=calendar.change(base,start,start,free,start).updated!!
        assertEquals(start,moved.appointment(base,free)!!.source)
        assertEquals(ProgramCalendarConflict17.STALE,moved.change(base,start,start,null,start).conflict)
        assertEquals(ProgramCalendarConflict17.ALREADY_STARTED,moved.restore(base,start,setOf(free)).conflict)
        assertEquals(calendar,moved.restore(base,start).updated)
        val all=ProgramSwap17("all","p",day.id,slot.id,"rg002","Incline Dumbbell Press",start,ProgramSwapScope17.FUTURE)
        val one=all.copy(id="one",moveId="rg003",recordedName="Push-ups",scope=ProgramSwapScope17.OCCURRENCE)
        val week=all.copy(id="week",moveId="rg004",recordedName="Cable fly",scope=ProgramSwapScope17.WEEK)
        val current=resolveProgramDay17(base,sequence,day.id,start,listOf(all,week,one))!!.day.slots.single()
        assertEquals("rg003",current.movementId)
        assertEquals(slot.steps.map { it.id },current.steps.map { it.id })
        assertTrue(current.steps.all { it.goal.kg==null })
        assertEquals("rg004",resolveProgramDay17(base,sequence,day.id,start.plusDays(3),listOf(all,week,one))!!.day.slots.single().movementId)
        assertEquals("rg002",resolveProgramDay17(base,sequence,day.id,start.plusWeeks(1),listOf(all,week,one))!!.day.slots.single().movementId)
        val frozen=FrozenProgramDay17(base.programId,base.revision,start,day)
        assertEquals(day,resolveProgramDay17(base,sequence,day.id,start,listOf(all,week,one),frozen)!!.day)
    }

    private fun fact(reps:Int=8,rir:Int?=null) = ProgramEvidence17("session",day.id,slot.id,slot.movementId,
        listOf(ProgramAttempt17("a",Attempt(60.0,reps,SetKind.WORK,rir)),
            ProgramAttempt17("b",Attempt(60.0,reps,SetKind.WORK,rir))))
    private val resolved=resolveProgramDay17(base,sequence,day.id,start)!!

    @Test fun progressionPrecedenceAndEvidenceReceipts() {
        val linear=ProgramProgressRule17(ProgramProgressMode17.LINEAR)
        val draft=suggestProgramProgress17("p",resolved,slot.id,linear,fact())
        assertEquals(62.5,draft.goal!!.steps.last().goal.kg!!,0.0)
        assertEquals(20.0,draft.goal!!.steps.first().goal.kg!!,0.0)
        val confirmed=confirmProgramProgress17("p",resolved,draft,emptySet())!!
        assertEquals(ProgramProgressStop17.DUPLICATE_EVIDENCE,
            suggestProgramProgress17("p",resolved,slot.id,linear,fact(),confirmed.applied).reason)
        assertNull(confirmProgramProgress17("p",resolved,draft,confirmed.applied))
        assertNull(confirmProgramProgress17("p",resolved.copy(day=confirmed.updated),draft,emptySet()))
        assertNull(confirmProgramProgress17("p",resolved.copy(source=start.plusDays(1)),draft,emptySet()))
        assertEquals(ProgramProgressStop17.DELOAD,suggestProgramProgress17("p",resolved.copy(deload=true),slot.id,linear,fact()).reason)
        assertEquals(ProgramProgressStop17.FROZEN,suggestProgramProgress17("p",resolved.copy(frozen=true),slot.id,linear,fact()).reason)
        assertEquals(ProgramProgressStop17.DIFFERENT_MOVEMENT,suggestProgramProgress17("p",resolved,slot.id,linear,fact().copy(moveId="rg003")).reason)
        assertEquals(ProgramProgressStop17.NO_BAR_INVENTORY,suggestProgramProgress17("p",resolved,slot.id,linear,fact(),barbellInventoryRequired=true).reason)
        assertEquals(Block.LOAD,suggestProgramProgress17("p",resolved,slot.id,linear,fact(),rack=Rack(20.0,emptyMap())).formulaReason)
        val manual=ProgramProgressRule17(ProgramProgressMode17.MANUAL)
        val lower=slot.target().copy(steps=slot.target().steps.map { if(it.warm) it else it.copy(kg=50.0) })
        assertEquals(50.0,suggestProgramProgress17("p",resolved.copy(deload=true),slot.id,manual,manual=lower).goal!!.steps.last().goal.kg!!,0.0)
    }

    @Test fun doublePercentAndRirRulesRetainOriginalFailureExplanations() {
        val double=ProgramProgressRule17(ProgramProgressMode17.DOUBLE)
        assertEquals(9,suggestProgramProgress17("p",resolved,slot.id,double,fact()).goal!!.steps.last().goal.reps)
        val percent=ProgramProgressRule17(ProgramProgressMode17.PERCENT,percentages=listOf(65,50),cycleStart=start)
        val estimated=suggestProgramProgress17("p",resolved,slot.id,percent,fact())
        assertEquals("a",estimated.reference!!.factId)
        assertEquals(76.0,estimated.estimated1RmKg!!,1e-6)
        assertEquals(65,estimated.percent)
        assertEquals(Block.REFERENCE,suggestProgramProgress17("p",resolved,slot.id,percent,fact(13)).formulaReason)
        assertEquals(ProgramProgressStop17.FUTURE_WEEK,suggestProgramProgress17("p",resolved.copy(source=start.minusDays(1)),slot.id,percent,fact()).reason)
        val reserve=ProgramProgressRule17(ProgramProgressMode17.RIR_RPE)
        assertEquals(Block.RATING,suggestProgramProgress17("p",resolved,slot.id,reserve,fact()).formulaReason)
        val rpe=fact().copy(rows=fact().rows.map { it.copy(attempt=it.attempt.copy(rpe=9)) })
        assertEquals(57.5,suggestProgramProgress17("p",resolved,slot.id,reserve,rpe).goal!!.steps.last().goal.kg!!,0.0)
    }
}
