package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HealthExerciseExportRoom24AndroidTest {
    /** Isolated Room fixture only; this test never calls Health Connect or requests a grant. */
    @Test fun productionDaoReservesAndDeduplicatesSyntheticSessions()=runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),GymDb::class.java).build()
        try{
            val journal=db.journal();val dao=db.healthExports24()
            journal.insertSessions(listOf(Session("a","synthetic",100,200),Session("b","draft",100),
                Session("c","removed",100,150,175)))
            assertEquals(listOf("a"),dao.idsAfter24(null,100))
            val first=requireNotNull(dao.reserve24("a",1000))
            assertEquals(first,dao.reserve24("a",5000));dao.acknowledge24(first)
            assertNull(dao.reserve24("a",7000))
            db.openHelper.writableDatabase.execSQL("UPDATE Session SET ended = 300 WHERE id='a'")
            val second=requireNotNull(dao.reserve24("a",10));assertEquals(first.payload.clientId,second.payload.clientId)
            assertTrue(second.payload.version>first.payload.version);dao.acknowledge24(first)
            assertFalse(dao.receipt24("a")!!.ack)
        } finally{db.close()}
    }
}
