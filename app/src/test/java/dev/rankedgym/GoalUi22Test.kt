package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GoalUi22Test {
    @Test fun acceptsOnlyComparableDatedEvidenceAndPreservesExplicitZero() {
        val ref=LocalDate.parse("2026-10-14")
        val actual=GoalObservation22("body-old",GoalReading22(0.0,ref.minusDays(1),GoalUnit22.REPS))
        val baseline=actual.recordedBaseline(GoalUnit22.REPS,ref)!!
        assertEquals(0.0,baseline.value,0.0)
        assertEquals(ref.minusDays(1).toString(),baseline.day)
        assertEquals("body-old",baseline.sourceRecordId)
        assertEquals(GoalEvidence22.RECORDED,baseline.provenance)
        assertNull(actual.copy(partial=true).recordedBaseline(GoalUnit22.REPS,ref))
        assertNull(actual.recordedBaseline(GoalUnit22.KG,ref))
        assertNull(actual.recordedBaseline(GoalUnit22.REPS,ref.minusDays(2)))
        assertNull(actual.copy(sourceRecordId=" ").recordedBaseline(GoalUnit22.REPS,ref))
    }
}
