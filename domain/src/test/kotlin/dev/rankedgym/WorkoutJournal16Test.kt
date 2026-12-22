package dev.rankedgym

import java.time.Duration
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class WorkoutJournal16Test {
    @Test fun stagedVolumeSubstitutesParentAndEditKeepsOtherStages() {
        val initial = ComplexWorkoutSet16(ComplexKind16.DROP_SET, listOf(
            StrengthStage16("a", 60.0, StageMass16.KG, 5),
            StrengthStage16("b", 100.0, StageMass16.LB, 8, 10),
        ))
        assertEquals(1, initial.countedSets)
        assertEquals(13, initial.repetitions)
        assertEquals(662.873896, initial.volumeKg, 0.00001)
        assertFalse(initial.eligibleForStrengthRecord)
        val corrected = initial.revise("b", initial.stages[1].copy(repetitions = 6))
        assertEquals(initial.stages[0], corrected.stages[0])
        assertEquals(listOf("a","b"), corrected.stages.map { it.id })
        assertEquals(11, corrected.repetitions)
        assertThrows(IllegalArgumentException::class.java) {
            initial.copy(stages = listOf(initial.stages.first(), initial.stages.first()))
        }
    }

    @Test fun slotMatchSurvivesNewSessionAndPreservesPosition() {
        val old = PositionKey16("rg101", LinkPosition16("old", GroupKind16.SUPERSET, 2, 1))
        val new = PositionKey16("rg101", LinkPosition16("new", GroupKind16.SUPERSET, 2, 1))
        assertTrue(old.sameSlot(new))
        assertFalse(old.sameSlot(new.copy(link = new.link?.copy(round = 3))))
        assertFalse(old.sameSlot(new.copy(movementId = "rg102")))
    }

    @Test fun finishRespectsLastFactAndRequiresDiscardApproval() {
        val begin = Instant.ofEpochSecond(200)
        val last = begin.plusSeconds(120)
        val now = begin.plusSeconds(300)
        assertEquals(last, WorkoutFinish16.decide(begin, listOf(last), FinishMode16.LAST_RECORDED_SET, now)?.end)
        assertNull(WorkoutFinish16.decide(begin, listOf(last), FinishMode16.MANUAL, now, last.minusSeconds(1)))
        assertNull(WorkoutFinish16.decide(begin, emptyList(), FinishMode16.DISCARD, now))
        assertTrue(WorkoutFinish16.decide(begin, listOf(last), FinishMode16.DISCARD, now, confirmDiscard = true)!!.discard)
        assertNull(WorkoutFinish16.decide(begin, emptyList(), FinishMode16.LAST_RECORDED_SET, now))
    }

    @Test fun restCanResumeAfterBackgroundAndSkipsNegativeTime() {
        val begin = Instant.ofEpochSecond(2_000)
        val pause = RestClock16(begin.plusSeconds(100)).pause(begin.plusSeconds(10))
        assertEquals(Duration.ofSeconds(90), pause.remaining(begin.plusSeconds(100)))
        val resumed = pause.shift(-15, begin).resume(begin.plusSeconds(500))
        assertEquals(begin.plusSeconds(575), resumed.deadline)
        assertEquals(Duration.ZERO, resumed.remaining(begin.plusSeconds(700)))
    }
}
