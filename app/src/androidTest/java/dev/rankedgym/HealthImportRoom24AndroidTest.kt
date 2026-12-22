package dev.rankedgym

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HealthImportRoom24AndroidTest{
    @Test fun actualRoomStagingScopeRaceExpiryAndManualDiaryIndependence()=runBlocking<Unit>{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(ctx,GymDb::class.java).build()
        try {
            val sql=db.openHelper.writableDatabase
            fun count(query:String)=sql.query(query).use{assertTrue(it.moveToFirst());it.getInt(0)}
            // Synthetic fixture only; no personal health records, app DB or platform manager accessed.
            sql.execSQL("INSERT INTO Entry(id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES ('manual24','2026-10-10','manual',0,0,0,0,501,1)")
            val dao=db.healthImport24();val k=HealthKind24.WEIGHT;dao.setLinked24(k,true)
            val start=dao.link24(k.name)!!
            fun row(batch:String,id:String,stamp:Long)=HealthRow24(k.name,batch,id,"qa.provider",stamp,null,0,null,65.0,stamp,0,"{}",false)
            dao.prepare24(start);dao.stage24(start,"generationA",listOf(row("generationA","old",1),row("generationA","in-window",4)))
            assertEquals(0,count("SELECT COUNT(*) FROM HealthRow24 r JOIN HealthLink24 l ON l.kind=r.kind AND l.batch=r.batch"))
            val first=dao.commitSnapshot24(start,"generationA","1",7,0,7)
            val complete=dao.commitChanges24(first,emptyList(),"2",false,8)
            dao.prepare24(complete);dao.stage24(complete,"generationB",listOf(row("generationB","new",6)))
            val upgraded=dao.commitSnapshot24(complete,"generationB","3",9,3,8)
            assertEquals(1,count("SELECT COUNT(*) FROM HealthRow24 WHERE id='old' AND historicalUnverified=1"))
            assertEquals(0,count("SELECT COUNT(*) FROM HealthRow24 WHERE id='in-window'"))
            assertEquals(1,count("SELECT COUNT(*) FROM HealthRow24 WHERE id='new' AND historicalUnverified=0"))
            val done=dao.commitChanges24(upgraded,emptyList(),"4",false,10)
            dao.setLinked24(k,false)
            try {dao.commitChanges24(done,listOf(row("generationB","zombie",9)),"5",false,11);fail("revoked epoch must not write")}
            catch(_:HealthScopeChanged24){}
            assertEquals(0,count("SELECT COUNT(*) FROM HealthRow24"))
            assertEquals(1,count("SELECT COUNT(*) FROM Entry WHERE id='manual24' AND water=501"))
            dao.forgetAll24()
            assertEquals(0,count("SELECT COUNT(*) FROM HealthLink24"))
            assertEquals(1,count("SELECT COUNT(*) FROM Entry WHERE id='manual24'"))
        } finally { db.close() }
    }
}
