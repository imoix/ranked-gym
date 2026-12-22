package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogueLoadMigration15Test {
    @Test
    fun alpha14StoredHistorySurvivesWithUnknownNewContext() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "qa-catalogue15-" + uid()
        val date = "2026-01-03"
        val time = 1767441600000L
        val movement = exercise("Bench press")!!.id
        val frozen = """{"format":1,"movement":"$movement","primary":"CHEST","factors":{"CHEST":1.0,"TRICEPS":0.35},"zone":"UTC","inferredZone":false,"referenceKg":90.0}"""
        val oldCheckpoint = """{"created":1767441600000,"settings":{"name":"QA alpha14","en":"true"}}""".encodeToByteArray()
        try {
            val schema = instrumentation.context.assets.open("dev.rankedgym.GymDb/6.json")
                .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun sql(template: String) = template.replace("$" + "{TABLE_NAME}", table.getString("tableName"))
                    db.execSQL(sql(table.getString("createSql")))
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) db.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                db.execSQL("INSERT INTO Session (id,title,started,ended,note,repeatId,diaryZone) VALUES (?,?,?,?,?,?,?)",
                    arrayOf<Any?>("s14","QA previous workout",time,time+3600000,"untouched","parent","UTC"))
                db.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,rir,warmup,recorded,note,restSec,rpe,movementId,kind,rankZone,rankContext,assisted,techniqueViolation) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("e14","s14","Bench press","CHEST",72.25,7,2,0,time+30000,"old effort",
                        91,null,movement,"TOP","UTC",frozen,0,0))
                db.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,warmup,recorded,kind) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("e14-legacy","s14","Original custom timed name","ABS",2.5,37,0,time+40000,"HOLD"))
                db.execSQL("INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("n14",date,"",0,0.0,0.0,0.0,290,time))
                db.execSQL("INSERT INTO RankCalibrationRecord VALUES (?,?,?,?,?)",
                    arrayOf<Any?>("rc14",movement,time,"UTC",90.0))
                db.execSQL("INSERT INTO BodyMeasurement14 VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("b14","ARM","RIGHT",date,31.25,"CM","MANUAL","MANUAL",1,time,time+60000))
                db.execSQL("INSERT INTO LocalSnapshot VALUES (?,?)",arrayOf<Any?>("rollback",oldCheckpoint))
                db.version = 6
            }
            withDb(context,name) { db ->
                val dao = db.journal()
                val rows = dao.readSets().associateBy(Effort::id)
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                assertEquals(setOf("e14","e14-legacy"), rows.keys)
                rows.values.forEach {
                    assertNull(it.typedLoadJson)
                    assertNull(it.movementRevision)
                    assertNull(it.side15)
                }
                val known = rows.getValue("e14")
                val unknown = rows.getValue("e14-legacy")
                assertEquals(72.25, known.kg, 0.0)
                assertEquals(7, known.reps)
                assertEquals("old effort", known.note)
                assertEquals(91L, known.restSec)
                assertEquals(movement, known.movementId)
                assertEquals(frozen, known.rankContext)
                assertEquals("Original custom timed name", unknown.name)
                assertEquals(2.5, unknown.kg, 0.0)
                assertEquals(37, unknown.reps)
                assertEquals(SetKind.HOLD, unknown.kind)
                assertNull(unknown.movementId)
                assertNull(unknown.rankContext)
                assertEquals("untouched", dao.readSessions().single().note)
                assertEquals(290, dao.readEntries().single().water)
                val body = dao.readBody14().single()
                assertEquals(BodyMeasurement14("b14","ARM","RIGHT",date,31.25,"CM","MANUAL","MANUAL",1,time,time+60000), body)
                assertArrayEquals(oldCheckpoint, dao.slot("rollback"))
                val snapshot = dao.snapshot(emptyMap())
                assertEquals(RankCalibrationRecord("rc14",movement,time,"UTC",90.0),snapshot.rankCalibration.single())
                val encoded = ArchiveCodec.decode(ArchiveCodec.encode(snapshot))
                assertEquals(frozen, encoded.sets.single { it.id == known.id }.rankContext)
                assertEquals(body, encoded.bodyMeasurements.single())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private suspend fun <T> withDb(context: Context, name: String, block: suspend (GymDb) -> T): T {
        val db = Room.databaseBuilder(context, GymDb::class.java, name)
            .addMigrations(*GymDb.allMigrations())
            .build()
        return try {
            block(db)
        } finally {
            db.close()
        }
    }
}
