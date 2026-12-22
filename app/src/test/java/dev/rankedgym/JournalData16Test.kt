package dev.rankedgym

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class JournalData16Test {
    private val day = LocalDate.parse("2026-12-21")
    private val stamp = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val move = checkNotNull(exercise("Bench press"))
    private val session = Session("s","Push",stamp,stamp+60_000,diaryZone="UTC",wellbeing16=4)
    private val basic = Effort("a","s",move.name,move.muscle,50.0,8,recorded=stamp+1000,movementId=move.id)
    private val stage1 = StrengthStage16("heavy",100.0,StageMass16.LB,4,10)
    private val stage2 = StrengthStage16("light",30.0,StageMass16.KG,8,0)
    private val complex = ComplexWorkoutSet16(ComplexKind16.DROP_SET,listOf(stage1,stage2))
    private val link = LinkPosition16("pair",GroupKind16.SUPERSET,1,1)

    @Test fun stagesAreLosslessButParentCountsExactlyOnce() {
        val row = basic.withStructure16(link,complex).prepareRank15(null,emptyMap(),"UTC")
        val portable = Archive(created=1,sessions=listOf(session),sets=listOf(row))
        val restored=ArchiveCodec.decode(ArchiveCodec.encode(portable))
        assertEquals(portable,restored)
        val saved=restored.sets.single()
        assertEquals(link,saved.link16())
        assertEquals(complex,saved.complex16())
        assertEquals(StageMass16.LB,saved.complex16()!!.stages.first().unit)
        assertEquals(12,saved.repCount())
        assertNull(saved.estimate())
        val state=State(restored.sessions,restored.sets,emptyList())
        assertEquals(55,state.xp)
        assertEquals(1,state.rankWork().size)
        assertFalse(state.rankWork().single().strengthEligible)
        assertEquals(0,state.rankWork().single().reps)
        assertEquals(1.0,state.weekly(day).getValue(move.muscle),0.0)
        val after=complex.revise("light",stage2.copy(repetitions=9))
        assertEquals(stage1,after.stages.first())
        assertEquals(13,after.repetitions)
    }

    @Test fun duplicateSlotsAndMixedLinkKindsFailBeforeRestoringOrWriting() {
        val a=basic.withStructure16(link,null)
        val b=basic.copy(id="b").withStructure16(link,null)
        assertThrows(IllegalArgumentException::class.java) {
            Archive(sessions=listOf(session),sets=listOf(a,b)).validate()
        }
        val badKind=b.withStructure16(link.copy(kind=GroupKind16.CIRCUIT,slot=2),null)
        assertThrows(IllegalArgumentException::class.java) {
            Archive(sessions=listOf(session),sets=listOf(a,badKind)).validate()
        }
        val revised=b.withStructure16(link.copy(slot=2),null)
        Archive(sessions=listOf(session),sets=listOf(a,revised)).validate()
    }

    @Test fun olderBackupsStayPlainAndPrivateNotesKeepTheirScopes() {
        val legacy=ArchiveCodec.decode("""{"sessions":[{"id":"s","title":"Push","started":1,"ended":2}],"sets":[{"id":"e","session":"s","name":"Bench press","muscle":"CHEST","kg":50,"reps":8}]}""".encodeToByteArray())
        assertNull(legacy.sets.single().link16Json)
        assertNull(legacy.sets.single().complex16Json)
        assertFalse(legacy.sessions.single().touchLock16)
        assertNull(legacy.sessions.single().wellbeing16)
        val notes=listOf(WorkoutNote16("PROGRAM","program-main","private p"),WorkoutNote16("MOVEMENT",move.id,"private m"))
        val archive=legacy.copy(workoutNotes16=notes)
        assertEquals(notes,ArchiveCodec.decode(ArchiveCodec.encode(archive)).workoutNotes16)
        assertThrows(IllegalArgumentException::class.java) { archive.copy(workoutNotes16=notes+notes.first()).validate() }
    }
}
