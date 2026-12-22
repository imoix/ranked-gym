package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProgramFrozenMigration17Test {
    @Test fun schemaEightToNineRetainsLegacyAndModernSessionKeepsExactPlannedGoals()=runBlocking<Unit> {
        val ins=InstrumentationRegistry.getInstrumentation()
        val context=ins.targetContext
        val key="alpha17-program-isolated-"+uid()
        val oldDate=1_797_720_000_000L
        val movement=checkNotNull(exercise("Bench press"))
        suspend fun withDb(block:suspend (GymDb)->Unit) {
            val db=Room.databaseBuilder(context,GymDb::class.java,key).addMigrations(*GymDb.allMigrations()).build()
            try { block(db) } finally { db.close() }
        }
        try {
            val schema=ins.context.assets.open("dev.rankedgym.GymDb/8.json").bufferedReader()
                .use { JSONObject(it.readText()).getJSONObject("database") }
            context.openOrCreateDatabase(key,Context.MODE_PRIVATE,null).use { db ->
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    fun sql(raw:String)=raw.replace("${'$'}{TABLE_NAME}",entity.getString("tableName"))
                    db.execSQL(sql(entity.getString("createSql")))
                    val indices=entity.optJSONArray("indices")
                    if(indices!=null) for(j in 0 until indices.length()) db.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length()) db.execSQL(setup.getString(i))
                db.execSQL("INSERT INTO Session (id,title,started,ended,note,diaryZone,focus16,wellbeing16) VALUES (?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("history","Prior",oldDate,oldDate+60_000,"original","UTC",0,4))
                db.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,warmup,recorded,movementId) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("old-set","history",movement.name,movement.muscle.name,50.0,8,0,oldDate+500, movement.id))
                db.version=8
            }
            val original=LocalDate.of(2026,12,21)
            val trainingTime=oldDate+120_000
            val planned=migratePlan17("alpha17","Program",listOf(PlanDay("Upper",listOf(
                Target(movement.name,1,8,60.0,listOf(SetGoal(5,20.0,true),SetGoal(8,60.0)),movement.id)
            )))) { movement.id }
            val day=planned.days.single()
            val frozen=FrozenProgramDay17(planned.programId,planned.revision,original,day,scheduled=true)
            withDb { db ->
                val dao=db.journal()
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                val legacy=dao.readSessions().single()
                assertEquals("original",legacy.note)
                assertEquals(4,legacy.wellbeing16)
                assertNull(legacy.frozenProgram17)
                assertEquals(50.0,dao.readSets().single().kg,0.0)
                dao.start(Session(id="current",title=day.title,started=trainingTime,diaryZone="UTC",
                    frozenProgram17=encodeFrozenProgramDay17(frozen)))
                dao.start(Session(id="other-request",title="Duplicate",started=trainingTime,diaryZone="UTC"))
                assertEquals(2,dao.readSessions().size)
            }
            withDb { db ->
                val dao=db.journal()
                val session=dao.readSessions().first { it.id=="current" }
                val restored=checkNotNull(session.programDay17())
                assertTrue(restored.scheduled)
                assertEquals(original,restored.source)
                assertEquals(day,restored.day)
                assertEquals(20.0,restored.day.slots.single().steps.first().goal.kg!!,0.0)
                val w=ProgramWorkspace17(ledgers=mapOf(planned.programId to ProgramLedger17(listOf(planned))),activeId=planned.programId)
                val export=dao.snapshot(mapOf(PROGRAM_WORKSPACE_KEY17 to encodeProgramWorkspace17(w)))
                val archive=ArchiveCodec.decode(ArchiveCodec.encode(export))
                assertEquals(encodeFrozenProgramDay17(frozen),archive.sessions.first { it.id=="current" }.frozenProgram17)
                assertEquals(planned,decodeProgramWorkspace17(archive.settings.getValue(PROGRAM_WORKSPACE_KEY17)).active)
                assertTrue(runCatching { archive.copy(sessions=archive.sessions.map {
                    if(it.id==session.id) it.copy(frozenProgram17="{ }") else it }).validate() }.isFailure)
                assertEquals(day,dao.readSessions().first { it.id=="current" }.programDay17()?.day)
            }
        } finally { context.deleteDatabase(key) }
    }
}
