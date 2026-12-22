package dev.rankedgym

import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class Beta01ArchiveInteropTest {
    private fun old()=checkNotNull(javaClass.getResourceAsStream("/beta01/alpha02-synthetic.rgym")).use { it.readBytes() }
    private val pass="qa-fixture-alpha02"
    @Test fun releasedAlpha02WriterIsReadableTodayWithExactIdsDatesAndValues() {
        val raw=old()
        assertEquals("fa22f66631ea3bb3f58b97154b4a81a92bd6e5d4742f872fc80c0549f672b461",
            MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) })
        val a=ArchiveCodec.decrypt(raw,pass)
        assertEquals(1730721600000L,a.created)
        val s=a.sessions.single();assertEquals("old-s",s.id);assertEquals("QA alpha02",s.title);assertEquals(1730721690000L,s.ended)
        val e=a.sets.single();assertEquals(s.id,e.session);assertEquals("old-e",e.id);assertEquals(67.5,e.kg,0.0);assertEquals(8,e.reps);assertEquals(2,e.rir)
        assertEquals(Entry("old-f","2024-11-04","QA meal",250,10.5,5.25,28.0,200,1730721600000L),a.entries.single())
        assertEquals("2",a.settings["goal"])
        assertEquals(a,ArchiveCodec.decrypt(ArchiveCodec.encrypt(a,pass),pass))
    }
    @Test fun damagedAndTruncatedArchivedFilesAreRejectedWithoutApplying() {
        val original=old()
        val damaged=original.copyOf().also { it[it.lastIndex]=(it.last().toInt() xor 1).toByte() }
        for(b in listOf(damaged,original.copyOf(12),byteArrayOf())) assertThrows(Exception::class.java){ArchiveCodec.decrypt(b,pass)}
        assertThrows(Exception::class.java){ArchiveCodec.decrypt(original,"qa-wrong-fixture-password")}
        assertEquals("old-s",ArchiveCodec.decrypt(original,pass).sessions.single().id)
    }
    @Test fun legacyJsonPlanRoundTripsAndInvalidFutureVersionFails() {
        val raw="""{"version":1,"days":[{"title":"Push","items":[{"exercise":"Bench press","sets":3,"reps":8}]}]}"""
        val p=parsePlan(raw);val item=p.single().items.single();assertEquals("rg001",legacyCode(item.name));assertEquals(3,item.sets);assertEquals(8,item.reps)
        assertEquals(p,parsePlan(planJson(p)))
        assertThrows(Exception::class.java){parsePlan(raw.replace("\"version\":1","\"version\":999"))}
    }
}
