package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GoalStorage22Test {
    private val baseline=GoalBaseline22(80.25,"2026-10-02",GoalUnit22.CM,GoalEvidence22.RECORDED,"measurement-original")
    private val first=GoalRevision22("waist",1,"body:WAIST:TOTAL:MEASURED:1","Manual goal",baseline,
        GoalDirection22.DECREASE,76.25,"2026-12-30","2026-10-03",1000)
    private val changed=first.copy(revision=2,target=78.25,recordedDay="2026-11-01",createdAtMs=2000)
    private val archived=changed.copy(revision=3,recordedDay="2026-12-01",createdAtMs=3000,archived=true)

    @Test fun historySelectsOnlyTheVersionKnownOnThatDateAndArchiveRetainsBaseline() {
        val archive=GoalArchive22(listOf(first,changed,archived))
        assertEquals(archive,GoalArchiveCodec22.decode(GoalArchiveCodec22.encode(archive)))
        assertEquals(80.25,GoalRow22.from(first).record22().baseline.value,0.0)
        assertEquals(first,goalsAt22(archive.versions,LocalDate.parse("2026-10-20")).single())
        assertEquals(changed,goalsAt22(archive.versions,LocalDate.parse("2026-11-20")).single())
        assertTrue(goalsAt22(archive.versions,LocalDate.parse("2026-12-01")).isEmpty())
        assertTrue(goalsAt22(archive.versions,LocalDate.parse("2026-10-01")).isEmpty())
    }

    @Test fun oversizedOrContradictoryRestoreCannotReplaceRecordedBaseline() {
        assertThrows(IllegalArgumentException::class.java) {
            GoalArchive22(listOf(first,changed.copy(baseline=baseline.copy(value=79.0)))).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            GoalArchive22(listOf(first,changed.copy(metricKey="body:HIP:TOTAL:MEASURED:1"))).validate()
        }
        assertThrows(IllegalArgumentException::class.java) { GoalArchive22(listOf(changed)).validate() }
        assertThrows(IllegalArgumentException::class.java) {
            GoalRow22.from(first).copy(goalId="different").record22()
        }
        assertThrows(IllegalArgumentException::class.java) {
            baseline.copy(sourceRecordId=null).reading()
        }
    }
}
