package dev.rankedgym

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class XpPortable23Test {
    private class Fixture : XpJournal23() {
        var reads=0
        val row=MutableStateFlow<XpStateRow23?>(null)
        override suspend fun readState23()=row.value
        override fun stateRows23():Flow<XpStateRow23?> = row
        override suspend fun saveState23(row:XpStateRow23) { this.row.value=row }
        override suspend fun xpSessions23():List<XpSessionFact23> {
            reads++
            return (1..455).map{XpSessionFact23("s"+it,1,3)}
        }
        override suspend fun xpSets23()=(1..455).map{XpSetFact23("e"+it,"s"+it,2,false)}
    }
    @Test fun missingNewArchiveReadsLegacyOnceAndValidRestorePreservesExactFact()=runBlocking<Unit>{
        val db=Fixture()
        assertEquals(0L,db.bootstrap23(0).prestige)
        val first=db.claimPrestige23(1,123,99)
        assertEquals(XpClaimStatus23.AWARDED,first.status)
        val archive=db.exportPortable23(99)
        assertEquals(archive,XpStateRow23.from(archive).archive())
        val resumed=Fixture()
        resumed.replacePortable23(archive,80)
        assertEquals(1L,resumed.bootstrap23(80).prestige)
        val same=resumed.claimPrestige23(1,456,80)
        assertEquals(XpClaimStatus23.ALREADY_CONFIRMED,same.status)
        assertEquals(first.claim,same.claim)
        assertEquals(0,resumed.reads)
        resumed.replacePortable23(null,7)
        assertEquals(7L,resumed.bootstrap23(0).prestige)
        assertEquals(emptyList<XpClaimPortable23>(),resumed.exportPortable23(0).claims)
    }
    @Test fun corruptPayloadNeverReplacesExistingState()=runBlocking<Unit>{
        val db=Fixture(); db.bootstrap23(3)
        val original=db.exportPortable23(3)
        val bad=listOf(
            original.copy(format=77),
            original.copy(legacyPrestige=-1),
            original.copy(claims=listOf(XpClaimPortable23(7,175000,0))),
            original.copy(claims=listOf(XpClaimPortable23(4,100000,1,9))),
            original.copy(claims=listOf(XpClaimPortable23(4,0,1))),
        )
        for(candidate in bad) {
            assertTrue(runCatching { db.replacePortable23(candidate,0) }.isFailure)
            assertEquals(original,db.exportPortable23(0))
        }
        assertTrue(runCatching { XpStateRow23(payload="{invalid}").archive() }.isFailure)
    }
}

