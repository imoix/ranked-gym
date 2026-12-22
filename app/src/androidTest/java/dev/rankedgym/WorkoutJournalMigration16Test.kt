package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WorkoutJournalMigration16Test {
    @Test fun directSevenToEightPreservesSetsAndTransactionalFinishIsIdempotent() = runBlocking<Unit> {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val key="alpha16-isolated-"+uid()
        val stamp=1_797_720_000_000L
        val movement=checkNotNull(exercise("Bench press"))
        suspend fun withDb(block:suspend (GymDb)->Unit) {
            val db=Room.databaseBuilder(context,GymDb::class.java,key)
                 .addMigrations(*GymDb.allMigrations()).build()
            try { block(db) } finally { db.close() }
        }
        try {
            val schema=ins.context.assets.open("dev.rankedgym.GymDb/7.json").bufferedReader()
                .use { JSONObject(it.readText()).getJSONObject("database") }
            context.openOrCreateDatabase(key,Context.MODE_PRIVATE,null).use { old ->
                val tables=schema.getJSONArray("entities")
                for(i in 0 until tables.length()) {
                    val row=tables.getJSONObject(i)
                    fun sql(field:String)=field.replace("${'$'}{TABLE_NAME}",row.getString("tableName"))
                    old.execSQL(sql(row.getString("createSql")))
                    val indexes=row.optJSONArray("indices")
                    if(indexes!=null) for(j in 0 until indexes.length()) old.execSQL(sql(indexes.getJSONObject(j).getString("createSql")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length()) old.execSQL(setup.getString(i))
                old.execSQL("INSERT INTO Session (id,title,started,note,diaryZone) VALUES (?,?,?,?,?)",
                    arrayOf<Any?>("old","Push",stamp,"original note","UTC"))
                old.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,warmup,recorded,movementId) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("set-a","old",movement.name,movement.muscle.name,50.0,8,0,stamp+2_000,movement.id))
                old.version=7
            }
            withDb { db ->
                val dao=db.journal()
                val original=dao.readSets().single()
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                assertNull(original.link16Json);assertNull(original.complex16Json)
                assertEquals(8,original.reps)
                assertEquals("original note",dao.readSessions().single().note)
                dao.setSessionModes16("old",focus=true,touchLock=true)
                dao.setWellbeing16("old",4)
                dao.saveNote16(WorkoutNote16("MOVEMENT",movement.id,"private"))
                val first=StrengthStage16("first",80.0,StageMass16.LB,5,6)
                val second=StrengthStage16("second",25.0,StageMass16.KG,7,0)
                dao.save(original.withStructure16(LinkPosition16("g",GroupKind16.SUPERSET,1,1),
                    ComplexWorkoutSet16(ComplexKind16.DROP_SET,listOf(first,second))))
                assertTrue(dao.reviseStage16(original.id,"second",second.copy(repetitions=8)))
                assertEquals(first,dao.readSets().single().complex16()!!.stages.first())
                assertEquals(13,dao.readSets().single().repCount())
            }
            withDb { db ->
                val dao=db.journal()
                assertTrue(dao.readSessions().single().touchLock16)
                assertEquals(4,dao.readSessions().single().wellbeing16)
                assertEquals("private",dao.note16("MOVEMENT",movement.id)?.text)
                assertEquals(FinishResult16.INVALID,
                    dao.finishWorkout16("old",FinishMode16.MANUAL,stamp+5000,stamp+1000))
                assertEquals(FinishResult16.FINISHED,
                    dao.finishWorkout16("old",FinishMode16.LAST_RECORDED_SET,stamp+5000))
                assertEquals(FinishResult16.ALREADY_CLOSED,
                    dao.finishWorkout16("old",FinishMode16.NOW,stamp+6500))
                assertEquals(stamp+2000,dao.readSessions().single().ended)
                assertFalse(dao.readSessions().single().touchLock16)
                val archive=dao.snapshot(emptyMap())
                assertEquals(archive,ArchiveCodec.decode(ArchiveCodec.encode(archive)))
                assertEquals(55,State(archive.sessions,archive.sets,emptyList()).xp)
                dao.start(Session("discard","Pull",stamp+10_000,diaryZone="UTC"))
                dao.save(Effort("safe","discard",movement.name,movement.muscle,45.0,8,
                    movementId=movement.id,recorded=stamp+11_000))
                assertEquals(FinishResult16.INVALID,
                    dao.finishWorkout16("discard",FinishMode16.DISCARD,stamp+12000))
                assertEquals(FinishResult16.DISCARDED,
                    dao.finishWorkout16("discard",FinishMode16.DISCARD,stamp+12000,confirmDiscard=true))
                assertEquals(FinishResult16.ALREADY_CLOSED,
                    dao.finishWorkout16("discard",FinishMode16.DISCARD,stamp+14000,confirmDiscard=true))
                assertEquals(1,dao.forSession("discard").size)
                assertEquals(stamp+12000,dao.readSessions().single { it.id=="discard" }.deletedAt)
                assertEquals(1,State(dao.readSessions(),dao.readSets(),emptyList()).history.size)
                val duplicate = Session("import","Notes",stamp+15_000,stamp+15_000,diaryZone="UTC")
                val pounds = TypedLoad15(LoadKind15.EXTERNAL,45.0,MassUnit15.KG,MassEntry15.EQUIPMENT,reps=8)
                    .inMassUnit(MassUnit15.LB)
                val imported = Effort("import-set",duplicate.id,movement.name,movement.muscle,0.0,0,
                    movementId=movement.id,recorded=duplicate.started).withLoad15(pounds)
                assertFalse(dao.importHistory(duplicate,listOf(imported)))
                assertEquals(2,dao.readSessions().size)
            }
        } finally {
            context.deleteDatabase(key)
        }
    }
}
