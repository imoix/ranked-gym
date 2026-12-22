package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ProgramWorkspace17Test {
    private val date=LocalDate.of(2026,12,28)
    private val old=listOf(PlanDay("Upper",listOf(Target("Bench press",1,8,60.0,
        listOf(SetGoal(5,20.0,true),SetGoal(8,60.0))))))
    private val p=migratePlan17("program","Program",old) { "rg001" }
    private val day=p.days.single()
    private val slot=day.slots.single()
    private val seq=ProgramSequence17(baseVersions=mapOf(date to mapOf(1 to day.id)))
    private val calendar=ProgramCalendar17(seq,mapOf(date to date.plusDays(2)))
    private val root=ProgramWorkspace17(8,mapOf(p.programId to ProgramLedger17(listOf(p))),p.programId,
        calendars=mapOf(p.programId to calendar),skipChoice=ProgramSkipChoice17.MOVE)

    @Test fun portableWorkspaceRoundTripKeepsMovesBlocksTargetsVersionAndReceipt() {
        val block=ProgramBlock17("block",1,p.programId,listOf(ProgramWeek17("week",mapOf(day.id to day),deload=true)))
        val withBlock=calendar.copy(sequence=seq.copy(segments=listOf(ProgramSegment17(date,block,null))))
        val receipt=ProgressReceipt17("session",p.programId,day.id,slot.id)
        val rule=ProgramSlotRule17(p.programId,slot.id,ProgramProgressRule17(ProgramProgressMode17.PERCENT,
            percentages=listOf(60,85),cycleStart=date))
        val before=root.copy(blocks=listOf(NamedProgramBlock17("Block",block)),
            calendars=mapOf(p.programId to withBlock),receipts=setOf(receipt),rules=listOf(rule))
        val raw=encodeProgramWorkspace17(before)
        val after=decodeProgramWorkspace17(raw)
        assertEquals(raw,encodeProgramWorkspace17(after))
        assertEquals(date,after.calendar(p.programId).appointment(p,date.plusDays(2))!!.source)
        assertEquals(20.0,after.blocks.single().block.weeks.single().days.getValue(day.id).slots.single().steps.first().goal.kg!!,0.0)
        assertEquals(ProgramSkipChoice17.MOVE,after.skipChoice)
        assertEquals(setOf(receipt),after.receipts)
        assertEquals(listOf(rule),after.rules)
    }

    @Test fun restoreRejectsUnknownFormatAndOversizeRatherThanReplacing() {
        val raw=encodeProgramWorkspace17(root)
        assertTrue(runCatching { decodeProgramWorkspace17(raw.replace("\"format\":1","\"format\":9")) }.isFailure)
        assertTrue(runCatching { decodeProgramWorkspace17(" ".repeat(1_000_001)) }.isFailure)
    }

    @Test fun startSnapshotRoundTripAndSwapDenyHiddenMovement() {
        val future=ProgramSwap17("swap",p.programId,day.id,slot.id,"rg003","Push-ups",date,ProgramSwapScope17.FUTURE)
        val program=root.copy(swaps=listOf(future))
        val started=resolveProgramStart17(program,date.plusDays(2))!!
        assertEquals(date,started.frozen.source)
        assertEquals("rg003",started.frozen.day.slots.single().movementId)
        assertTrue(started.frozen.day.slots.single().steps.all { it.goal.kg==null })
        val cold=decodeFrozenProgramDay17(encodeFrozenProgramDay17(started.frozen))
        assertEquals(started.frozen.day,cold.day)
        assertNull(resolveProgramStart17(root,date.plusDays(2),excluded=setOf("rg001")))
    }

    @Test fun applyProgressChangesOneVersionAndConsumesReceiptTogether() {
        val initial=resolveProgramStart17(root,date.plusDays(2))!!.resolved
        val result=ProgramEvidence17("session",day.id,slot.id,slot.movementId,
            listOf(ProgramAttempt17("effort",Attempt(60.0,8,SetKind.WORK))))
        val shown=suggestProgramProgress17(p.programId,initial,slot.id,
            ProgramProgressRule17(ProgramProgressMode17.LINEAR),result)
        val after=applyWorkspaceProgress17(root,p.programId,initial,shown)!!
        assertEquals(2L,after.active!!.revision)
        assertEquals(60.0,after.ledgers.getValue(p.programId).versions.first().days.single().slots.single().steps.last().goal.kg!!,0.0)
        assertEquals(62.5,after.active!!.days.single().slots.single().steps.last().goal.kg!!,0.0)
        assertEquals(setOf(shown.receipt),after.receipts)
        assertNull(applyWorkspaceProgress17(after,p.programId,initial,shown))
        assertEquals(after.receipts,decodeProgramWorkspace17(encodeProgramWorkspace17(after)).receipts)
    }

    @Test fun legacyMirrorRetainsWarmupAndUnsetKgAndMakesTitleCollisionsClear() {
        val prior=ProgramLedger17(listOf(p))
        val second=day.copy(id="second",slots=day.slots.map { s ->s.copy(id="other",steps=s.steps.mapIndexed { i,w->w.copy(id="other:$i") }) })
        val book=ExerciseBook()
        val draft=prior.append(1L,p.copy(days=listOf(day,second)))!!.current
        val legacy=parsePlan(legacyProgramMirror17(draft,book),book)
        assertEquals(listOf("Upper","Upper 2"),legacy.map { it.title })
        assertEquals(listOf(SetGoal(5,20.0,true),SetGoal(8,60.0)),legacy.first().items.single().expanded())
    }
}
