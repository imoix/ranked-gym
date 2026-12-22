package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExchangeHistory25AndroidTest {
    @Test fun capReceiptsKeepOnlyOptedInTextAndDeleteClearExactly()=runBlocking {
        val c=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(c,GymDb::class.java).build()
        try {
            val dao=db.exchangeHistory25()
            for(i in 0..29) dao.append(previewReceipt25("CREATE_PLAN","secret-$i",Transfer25.COPIED,false).copy(id="r$i",atMs=i.toLong()))
            val rows=dao.observe().first()
            assertEquals(24,rows.size);assertTrue(rows.all { it.retainedText==null });assertEquals("r29",rows.first().id)
            assertNull(dao.byId("r5"));assertNotNull(dao.byId("r6"))
            dao.append(previewReceipt25("RECOVERY","explicit",Transfer25.SAVED_PREVIEW,true).copy(id="keep",atMs=35))
            assertEquals("explicit",dao.byId("keep")?.retainedText)
            assertEquals(1,dao.delete("keep"));assertEquals(0,dao.delete("keep"))
            assertEquals(23,dao.clear());assertEquals(0,dao.clear());assertTrue(dao.observe().first().isEmpty())
        } finally { db.close() }
    }
}
