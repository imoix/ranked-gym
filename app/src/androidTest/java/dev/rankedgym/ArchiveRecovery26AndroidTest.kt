package dev.rankedgym

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ArchiveRecovery26AndroidTest {
    private class Interrupted:Exception()
    @Test fun eachInterruptedStageRecoversExactlyOneCompleteProfile() = runBlocking {
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val time=1767268800000L
        val old=Session(id="before-workout",title="Original",started=time,ended=time+1000,diaryZone="UTC")
        val next=old.copy(id="replacement-workout",title="Replacement")
        val receipt=ExchangeHistoryRow25("retained-a26",time,"prompt","COPIED",9,"Synthetic")
        val link=ExchangeHistoryRow25("linked-a26",time,"program","PLAN_APPLIED",0,resultId="old-program",resultRevision=1)
        val award=AchievementUnlock23(Achievements23.catalogue.first().id,time)
        val awards=AchievementArchive23(true,listOf(award))
        val body=BodyMeasurement14("new-measure","ARM","LEFT","2026-01-01",34.0,"CM","MANUAL","MANUAL",1,time)
        val profile=ProfileState14(profile=Profile14(name="Synthetic replacement"),settings=ProfileSettings14(glassMl=410))
        val replacement=Archive(created=time,sessions=listOf(next),profile14=profile,bodyMeasurements=listOf(body),achievements23=awards)
        for(phase in RestorePhase26.entries) {
            val tag="rg-a26-injected-"+uid()
            val prefs=c.getSharedPreferences(tag,Context.MODE_PRIVATE)
            val file=File(c.cacheDir,"$tag.preferences_pb")
            val early=phase==RestorePhase26.ROOM_PENDING_WRITTEN || phase==RestorePhase26.ROOM_BEFORE_COMMIT
            try {
                assertTrue(prefs.edit().putString("name","Synthetic original").putInt("glass",320)
                    .putString("devicePinFake","not-a-credential").commit())
                open(c,tag,prefs,file) { journal,_->
                    journal.insertSessions(listOf(old))
                    checkNotNull(journal.exchangeStore25).append(receipt)
                    checkNotNull(journal.exchangeStore25).append(link)
                    journal.restoreTestBoundary26={ if(it==phase) throw Interrupted() }
                    assertTrue(runCatching { journal.replaceAndFinish26(replacement,prefs) }.exceptionOrNull() is Interrupted)
                    assertEquals(early,journal.slot("pending")==null)
                    assertEquals(early,journal.slot("rollback")==null)
                    if(!early) assertTrue(runCatching { journal.snapshot(prefs.portable()) }.isFailure)
                }
                open(c,tag,prefs,file) { journal,store->
                    journal.finishRestore(prefs,store)
                    journal.finishRestore(prefs,store)
                    assertNull(journal.slot("pending"))
                    assertEquals(receipt,journal.exchangeStore25?.byId(receipt.id))
                    assertEquals(if(early) link else null,journal.exchangeStore25?.byId(link.id))
                    val value=journal.snapshot(prefs.portable())
                    assertEquals(listOf(if(early) old else next),value.sessions)
                    assertEquals(if(early) "Synthetic original" else "Synthetic replacement",value.profile14?.profile?.name)
                    assertEquals(if(early) 320 else 410,prefs.getInt("glass",0))
                    assertEquals("not-a-credential",prefs.getString("devicePinFake",null))
                    assertFalse("devicePinFake" in value.settings)
                    assertEquals(if(early) emptyList<BodyMeasurement14>() else listOf(body),value.bodyMeasurements)
                    assertEquals(if(early) emptyList<AchievementUnlock23>() else listOf(award),value.achievements23?.unlocked.orEmpty())
                    if(!early) {
                        val rollback=ArchiveCodec.decode(checkNotNull(journal.slot("rollback")))
                        journal.replaceAndFinish26(rollback,prefs)
                        val restored=journal.snapshot(prefs.portable())
                        assertEquals(listOf(old),restored.sessions)
                        assertEquals("Synthetic original",restored.profile14?.profile?.name)
                        assertTrue(restored.achievements23?.unlocked.orEmpty().isEmpty())
                        assertEquals(receipt,journal.exchangeStore25?.byId(receipt.id))
                    }
                }
            } finally {
                c.deleteDatabase(tag);c.deleteSharedPreferences(tag);file.delete()
            }
        }
    }

    private suspend fun open(c:Context,tag:String,prefs:SharedPreferences,file:File,block:suspend(Journal,ProfileStore14)->Unit) {
        val lifecycle=SupervisorJob()
        val store=ProfileStore14.forTest(file,prefs,CoroutineScope(lifecycle+Dispatchers.IO))
        val db=Room.databaseBuilder(c,GymDb::class.java,tag).build()
        try { block(db.journal().apply { profileStore=store },store) }
        finally { db.close();lifecycle.cancelAndJoin() }
    }
}
