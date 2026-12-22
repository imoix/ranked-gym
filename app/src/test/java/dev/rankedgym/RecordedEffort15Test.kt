package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecordedEffort15Test {
    private val move = checkNotNull(exercise("Bench press"))
    private val day = LocalDate.parse("2026-12-20")
    private val stamp = day.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    private val session = Session("session", "Push", stamp, stamp+1000, diaryZone="UTC")
    private val lift = Effort("old", session.id, move.name, move.muscle, 45.0, 5,
        movementId=move.id, recorded=stamp)

    @Test fun storedImpactAndRevisionSurviveAnEditButNewEffortCapturesActiveRevision() {
        val first=ExerciseBook()
        val old=lift.prepareRank15(null,mapOf("library" to first.encode()),"UTC")
        assertEquals(0,old.movementRevision)
        val changed=first.revision(move.id,0)!!.copy(number=1, name="Новое название",
            factors=mapOf(move.muscle to 1.0, Muscle.TRICEPS to .4))
        val later = first.copy(revisions=listOf(changed),activeRevisions=mapOf(move.id to 1))
        val prefs = mapOf("library" to later.encode())
        val edited=old.copy(kg=48.0).prepareRank15(old,prefs,"Europe/Chisinau")
        val subsequent=lift.copy(id="new",side15=TrainingSide15.BOTH)
            .prepareRank15(null,prefs,"Europe/Chisinau")
        assertEquals(old.rankContext,edited.rankContext)
        assertEquals(0,edited.movementRevision)
        assertEquals(1,subsequent.movementRevision)
        assertEquals(.4,subsequent.frozenImpact15().groups.getValue(Muscle.TRICEPS),0.0)
        assertEquals(old.frozenImpact15(),edited.frozenImpact15())
        val backup=Archive(created=1,sessions=listOf(session), sets=listOf(edited,subsequent),settings=prefs)
        assertEquals(backup,ArchiveCodec.decode(ArchiveCodec.encode(backup)))
        assertThrows(IllegalArgumentException::class.java) { backup.copy(settings=emptyMap()).validate() }
    }

    @Test fun oldSetIsNotReclassifiedAndTypedDurationCannotBeARepOrARecord() {
        val old = lift.freezeRank(emptyMap(),"UTC",true)
        val typed = lift.copy(id="timer",side15=TrainingSide15.LEFT).withLoad15(
            TypedLoad15(LoadKind15.WEIGHT_AND_TIME,20.0,MassUnit15.LB,MassEntry15.EQUIPMENT,seconds=40),
        ).prepareRank15(null,emptyMap(),"UTC")
        val archive = Archive(created=2,sessions=listOf(session),sets=listOf(old,typed))
        val saved=ArchiveCodec.decode(ArchiveCodec.encode(archive))
        assertEquals(old,saved.sets.first())
        assertNull(saved.sets.first().movementRevision)
        assertNull(saved.sets.first().side15)
        assertNull(saved.sets.first().typedLoadJson)
        val timed=saved.sets.last()
        assertEquals(MassUnit15.LB,timed.typedLoad15()?.massUnit)
        assertEquals(40,timed.typedLoad15()?.seconds)
        assertEquals(0,timed.repCount())
        assertNull(timed.estimate())
        val work=State(saved.sessions,saved.sets,emptyList()).rankWork().single { it.eventId == timed.id }
        assertFalse(work.strengthEligible)
        assertEquals(0,work.reps)
        assertEquals(TrainingSide15.LEFT,work.side15)
        assertThrows(IllegalArgumentException::class.java) {
            archive.copy(sets=listOf(typed.copy(reps=40))).validate()
        }
    }

    @Test fun duplicateDetectionDoesNotConfuseDifferentUnitsOrSides() {
        val load=TypedLoad15(LoadKind15.EXTERNAL,20.0,MassUnit15.KG,MassEntry15.EQUIPMENT,reps=5)
        val left=lift.copy(side15=TrainingSide15.LEFT).withLoad15(load)
        val pounds=lift.copy(side15=TrainingSide15.LEFT).withLoad15(load.inMassUnit(MassUnit15.LB))
        assertFalse(matchingSets(listOf(left), listOf(left.copy(side15=TrainingSide15.RIGHT))))
        assertFalse(matchingSets(listOf(left), listOf(pounds)))
        assertTrue(matchingSets(listOf(left), listOf(left.copy(id="repeat"))))
    }
}
