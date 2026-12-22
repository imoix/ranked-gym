package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** A13.01: immutable source metadata, replay order, midnight migration and archive round-trip. */
class RankFactsTest {
    private val start = Instant.parse("2026-01-01T22:30:00Z").toEpochMilli()
    private val session = Session("s", "Workout", start, start + 5000)
    private val lift = Effort("b", "s", "Bench press", Muscle.CHEST, 40.0, 8, recorded = start)
    private val prefs = mapOf("target:Bench press" to "100", "weight" to "80")
    @Test fun replayIsStableAndAnchoredToSessionInFrozenZone() {
        val row = lift.freezeRank(prefs, "Europe/Chisinau", inferred = true)
        val other = row.copy(id = "a")
        val actual = State(listOf(session), listOf(row, other), emptyList()).rankWork()
        assertEquals(listOf("a","b"), actual.map { it.eventId })
        assertEquals(LocalDate.parse("2026-01-02"), actual.first().date)
        assertEquals(100.0, actual.first().reference!!, 0.0)
        assertEquals(80.0, actual.first().bodyMassKg!!, 0.0)
        assertEquals(actual, State(listOf(session), listOf(other, row), emptyList()).rankWork())
        assertTrue(State(listOf(session.copy(deletedAt = start)), listOf(row), emptyList()).rankWork().isEmpty())
        val archive = Archive(sessions = listOf(session), sets = listOf(row), rankPauses = listOf(RankPauseRecord("pause","2026-01-02",null)), rankFloors = listOf(RankFloorRecord("CHEST", 100)))
        assertEquals(archive, ArchiveCodec.decode(ArchiveCodec.encode(archive)))
    }

    @Test fun oldSessionRetainsOneDayAcrossTravelAndDataEdits() {
        val utc = lift.copy(id="a").freezeRank(prefs, "UTC", false)
        val local = lift.copy(id="z").freezeRank(prefs, "Europe/Chisinau", false)
        val move = session.copy(diaryZone="Europe/Chisinau")
        val state = State(listOf(move),listOf(utc,local),emptyList())
        assertEquals(listOf(LocalDate.parse("2026-01-02"),LocalDate.parse("2026-01-02")),
            state.rankWork().map { it.date })
        val tomorrow = state.copy(sessions=listOf(move.copy(started = move.started + 86_400_000)))
        assertEquals(setOf(LocalDate.parse("2026-01-03")),tomorrow.rankWork().map { it.date }.toSet())
    }

    @Test fun observationsRemainOptionalAndNeverLeakFromFuture() {
        val opts = listOf(
            RankObservationRecord("2026-01-02:ALL", "2026-01-02", null, 8, 0, 0),
            RankObservationRecord("2026-01-02:CHEST","2026-01-02","CHEST",null,null,75),
            RankObservationRecord("2026-01-03:ALL","2026-01-03",null,12,500,88))
        val state = State(emptyList(), emptyList(), emptyList(), observations = opts)
        assertEquals(RecoveryContext13(8,0,75), state.recoveryContext13(Muscle.CHEST, LocalDate.parse("2026-01-02")))
        assertEquals(RecoveryContext13(8,0,0), state.recoveryContext13(Muscle.LATS, LocalDate.parse("2026-01-02")))
        assertEquals(RecoveryContext13(12,null,null), state.recoveryContext13(Muscle.CHEST, LocalDate.parse("2026-01-04")))
    }

    @Test fun rejectContradictoryFrozenIdentityAndAcceptLegacyWithoutContext() {
        val a = Archive(sessions=listOf(session),sets=listOf(lift))
        a.validate()
        val wrong = lift.freezeRank(prefs,"UTC",true).copy(muscle=Muscle.LATS)
        assertThrows(IllegalArgumentException::class.java) { a.copy(sets=listOf(wrong)).validate() }
    }

    @Test fun archiveFromNearLegacyLimitCanStillExportAndPrepareRollbackAfterEnrichment() {
        val large = Archive(sessions=listOf(session), sets=List(11_300) { i ->
            lift.copy(id="synthetic-$i", note="x".repeat(1000))
        })
        val alpha12Bytes = ArchiveCodec.encode(large)
        assertTrue(alpha12Bytes.size in (12 * 1024 * 1024)..(16 * 1024 * 1024))
        val meta = lift.freezeRank(prefs,"UTC",true)
        val enriched = large.copy(sets=large.sets.map { it.copy(rankContext=meta.rankContext,rankZone=meta.rankZone) })
        val portable = ArchiveCodec.encode(enriched)
        assertTrue(portable.size > 16 * 1024 * 1024)
        assertEquals(large.sets.size, ArchiveCodec.decode(portable).sets.size)
        assertTrue(ArchiveCodec.encodeCheckpoint(enriched).size <= ArchiveCodec.CHECKPOINT_LIMIT)
    }

    @Test fun unknownPolicyDoesNotGetMappedToAnotherGroup() {
        val invalid = Archive(rankFloors = listOf(RankFloorRecord("unknown",0)))
        assertThrows(IllegalArgumentException::class.java) { invalid.validate() }
    }
}
