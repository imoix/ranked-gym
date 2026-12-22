package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Uses two overlapping UI confirmation callbacks against the *production* Room DAO. */
class XpJournal23AndroidTest {
    @Test fun conflictingClaimsSerializeAndSurviveReopenAndPortableRestore()=runBlocking<Unit> {
        val cx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="xp23-"+UUID.randomUUID()
        fun open()=Room.databaseBuilder(cx,GymDb::class.java,name).build()
        val stamp=1_750_000_000_000L
        try{
            val db=open()
            val saved:XpArchive23
            try{
                val journal=db.journal()
                journal.insertSessions((1..455).map{Session("s"+it,"QA",stamp+it,stamp+it+2)})
                journal.insertSets((1..455).map{Effort(id="e"+it,session="s"+it,name="QA",muscle=Muscle.CHEST,kg=1.0,reps=1,recorded=stamp+it+1)})
                val dao=db.xpJournal23()
                val before=dao.snapshot23(0)
                assertEquals(25_025L,before.ledger.totalXp)
                val rowsBefore=journal.readSets().associateBy { it.id }
                val outcomes=(0..1).map { n->async {dao.claimPrestige23(1,stamp+n,0)} }.awaitAll()
                assertEquals(1,outcomes.count{it.status==XpClaimStatus23.AWARDED})
                assertEquals(1,outcomes.count{it.status==XpClaimStatus23.ALREADY_CONFIRMED})
                assertEquals(1,outcomes.map{it.claim}.distinct().size)
                assertEquals(rowsBefore,journal.readSets().associateBy{it.id})
                val after=dao.snapshot23(0)
                assertEquals(before.ledger.awards,after.ledger.awards)
                saved=dao.exportPortable23(0)
                assertEquals(1,saved.claims.size)
            }finally{db.close()}
            val reopened=open()
            try{
                val dao=reopened.xpJournal23()
                assertEquals(saved,dao.exportPortable23(77))
                dao.replacePortable23(null,8)
                assertEquals(8L,dao.snapshot23(0).progress.prestige)
                dao.replacePortable23(saved,8)
                assertEquals(saved,dao.exportPortable23(0))
                assertTrue(runCatching{dao.replacePortable23(saved.copy(format=9),0)}.isFailure)
                assertEquals(saved,dao.exportPortable23(0))
            }finally{reopened.close()}
        }finally{cx.deleteDatabase(name)}
    }
}

