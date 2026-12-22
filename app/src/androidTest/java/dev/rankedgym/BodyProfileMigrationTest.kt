package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyProfileMigrationTest {
    @Test
    fun alpha13RoomMigratesWithoutLosingDiaryOrRankFacts() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ctx = instrumentation.targetContext
        val name = "qa-room5-body14-" + uid()
        val oldCheckpoint = """{"created":1767268800000,"settings":{"name":"QA alpha13","en":"true"}}"""
            .encodeToByteArray()
        val movement = exercise("Bench press")!!.id
        val date = "2026-01-01"
        val time = 1767268800000L
        try {
            val schema = instrumentation.context.assets.open("dev.rankedgym.GymDb/5.json")
                .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
            ctx.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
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
                db.execSQL(
                    "INSERT INTO Session (id,title,started,ended,note,repeatId,diaryZone) VALUES (?,?,?,?,?,?,?)",
                    arrayOf<Any?>("s13","QA Push",time,time+3600000,"kept note","prior","UTC"),
                )
                db.execSQL(
                    "INSERT INTO Effort (id,session,name,muscle,kg,reps,rir,warmup,recorded,note,restSec,rpe,movementId,kind,arms,rankZone,assisted,techniqueViolation) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("e13","s13","Bench press","CHEST",75.5,9,2,0,time+30000,"kept set",
                        102,8,movement,"TOP","ALTERNATE","UTC",1,0),
                )
                db.execSQL(
                    "INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("n13",date,"",0,0.0,0.0,0.0,320,time),
                )
                db.execSQL("INSERT INTO RankCalibrationRecord VALUES (?,?,?,?,?)",
                    arrayOf<Any?>("rc13",movement,time,"UTC",90.0))
                db.execSQL("INSERT INTO RankObservationRecord VALUES (?,?,?,?,?,?)",
                    arrayOf<Any?>("ro13",date,"CHEST",12,480,4))
                db.execSQL("INSERT INTO LocalSnapshot VALUES (?,?)", arrayOf<Any?>("rollback",oldCheckpoint))
                db.version = 5
            }
            withDb(ctx,name) { db ->
                val journal = db.journal()
                val archive = journal.snapshot(mapOf("en" to "true"))
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                val session = archive.sessions.single()
                assertEquals("s13", session.id)
                assertEquals("kept note", session.note)
                assertEquals("prior", session.repeatId)
                assertEquals(time, session.started)
                assertEquals(time + 3600000, session.ended)
                assertEquals("UTC", session.diaryZone)
                val effort = archive.sets.single()
                assertEquals("e13", effort.id)
                assertEquals(session.id, effort.session)
                assertEquals(movement, effort.movementId)
                assertEquals(75.5, effort.kg, 0.0)
                assertEquals(102L, effort.restSec)
                assertEquals(Arms.ALTERNATE, effort.arms)
                assertTrue(effort.assisted)
                assertEquals(320, archive.entries.single().water)
                assertEquals(RankCalibrationRecord("rc13",movement,time,"UTC",90.0), archive.rankCalibration.single())
                assertEquals(RankObservationRecord("ro13",date,"CHEST",12,480,4), archive.rankObservations.single())
                assertArrayEquals(oldCheckpoint, journal.slot("rollback"))
                val legacy = ArchiveCodec.decode(oldCheckpoint)
                assertEquals("QA alpha13", legacy.settings.getValue("name"))
                assertNull(legacy.profile14)
                assertTrue(legacy.bodyMeasurements.isEmpty())
                assertTrue(journal.readBody14().isEmpty())
            }
        } finally {
            ctx.deleteDatabase(name)
        }
    }

    @Test
    fun independentSidesAndMethodHistorySurviveEditTrashRestoreAndArchive() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-body14-" + uid()
        val stamp = 1767268800000L
        val left = BodyMeasurement14("arm-l","ARM","LEFT","2026-01-01",30.5,"CM","MANUAL","MANUAL",1,stamp)
        val right = left.copy(id = "arm-r", side = "RIGHT", value = 31.75)
        val prior = left.copy(id = "fat-manual", metric = "BODY_FAT", side = null, value = 20.0, unit = "PERCENT")
        val newer = prior.copy(id = "fat-rfm", day = "2026-01-03", value = 21.5, source = "CALCULATED",
            method = "RFM", recordedAtMs = stamp + 172800000)
        val corrected = left.copy(value = 30.75)
        val unsided = left.copy(id = "arm-unsided", side = null, value = 32.0)
        val initial = unsided.copy(id = "onboarding:${unsided.day}:WAIST", metric = "WAIST", value = 81.0)
        val expected = listOf(corrected, right, prior, newer, unsided, initial).associateBy(BodyMeasurement14::id)
        try {
            withDb(ctx,name) { db ->
                val journal = db.journal()
                listOf(left, right, prior, newer, unsided).forEach { journal.insertBody14(it) }
                assertTrue(journal.editBody14(corrected))
                // Retried setup must neither replace a regular entry nor rewrite its own saved row.
                val colliding = unsided.copy(id = "onboarding:${unsided.day}:${unsided.metric}", value = 40.0)
                journal.recordInitialBody14(listOf(colliding, initial))
                journal.recordInitialBody14(listOf(colliding, initial.copy(value = 85.0)))
                assertEquals(expected,
                    journal.readBody14().associateBy(BodyMeasurement14::id))
                assertTrue(journal.trashBody14(right.id,stamp+172900000))
                val archived = ArchiveCodec.decode(ArchiveCodec.encode(journal.snapshot(emptyMap())))
                val trashed = archived.bodyMeasurements.single { it.id == right.id }
                assertNotNull(trashed.deletedAtMs)
                assertEquals(right, trashed.copy(deletedAtMs = null))
                assertEquals(corrected, archived.bodyMeasurements.single { it.id == left.id })
                assertEquals("MANUAL", archived.bodyMeasurements.single { it.id == prior.id }.method)
                assertEquals("RFM", archived.bodyMeasurements.single { it.id == newer.id }.method)
                assertTrue(journal.restoreBody14(right.id))
            }
            withDb(ctx,name) { db ->
                val journal = db.journal()
                val rows = journal.readBody14().associateBy(BodyMeasurement14::id)
                assertEquals(expected, rows)
                assertTrue(journal.readSessions().isEmpty())
                assertTrue(journal.readSets().isEmpty())
            }
        } finally {
            ctx.deleteDatabase(name)
        }
    }

    private suspend fun <T> withDb(ctx: Context, name: String, action: suspend (GymDb) -> T): T {
        val db = Room.databaseBuilder(ctx, GymDb::class.java, name)
            .addMigrations(*GymDb.allMigrations())
            .build()
        return try {
            action(db)
        } finally {
            db.close()
        }
    }
}
