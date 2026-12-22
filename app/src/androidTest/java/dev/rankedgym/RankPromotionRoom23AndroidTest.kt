package dev.rankedgym
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class RankPromotionRoom23AndroidTest {
    @Test fun queueSurvivesReopenIgnoresStaleAckAndDoesNotReplayOnArchiveRestore()= runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="qa-rank-queue23-"+UUID.randomUUID()
        fun open()=Room.databaseBuilder(context,GymDb::class.java,name).build()
        val rows=detectPromotions23("test-session-23",1234,
            mapOf(Muscle.CHEST to 296,Muscle.QUADS to 598),mapOf(Muscle.CHEST to 305,Muscle.QUADS to 605))
        var db=open()
        try {
            var ranks=db.promotions23()
            ranks.replace23(rows)
            val first=ranks.firstPending23().first()!!
            ranks.acknowledge23(first.eventKey,first.finishedAt+1)
            assertEquals(first,ranks.firstPending23().first())
            ranks.acknowledge23(first.eventKey,first.finishedAt)
            val second=ranks.firstPending23().first()!!
            assertNotEquals(first.eventKey,second.eventKey)
            db.close(); db=open(); ranks=db.promotions23()
            assertEquals(second,ranks.firstPending23().first())
            assertTrue(runCatching{ranks.replace23(rows+rows)}.isFailure)
            assertEquals(second,ranks.firstPending23().first())
            ranks.replace23(rows)
            assertEquals(second,ranks.firstPending23().first())
            ranks.acknowledge23(second.eventKey,second.finishedAt)
            assertNull(ranks.firstPending23().first())
            assertTrue(ranks.export23().all{it.seen})
            ranks.replace23(null);assertTrue(ranks.export23().isEmpty())
        } finally { db.close();context.deleteDatabase(name) }
    }
}