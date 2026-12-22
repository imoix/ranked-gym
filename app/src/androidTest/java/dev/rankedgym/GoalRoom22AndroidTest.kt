package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Uses the actual alpha21 exported Room schema and production DAO/migrations. Every fixture
 * has a fresh random test database name, never the app's own database or profile. */
class GoalRoom22AndroidTest {
    private val row = BodyMeasurement14("waist-med","WAIST",null,"2026-10-20",72.5,"CM","MANUAL","MANUAL",1,1000L)
    private val entry = Entry("water-before","2026-10-20","Water",0,0.0,0.0,0.0,250,1100L)
    private val draft = GoalRevision22("personal",0,"body:WAIST:TOTAL:MANUAL:1","Goal",
        GoalBaseline22(72.5,row.day,GoalUnit22.CM,GoalEvidence22.RECORDED,row.id),
        GoalDirection22.DECREASE,70.0,"2026-12-01","2026-10-21",2000)

    private suspend fun fixture(test:suspend (GymDb)->Unit) {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val name="qa-alpha22-goal-migration-"+goalId22()
        try {
            val schema=ins.context.assets.open("dev.rankedgym.GymDb/11.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONObject("database")
            }
            ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { old ->
                val entities=schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    fun sql(template:String)=template.replace("${'$'}{TABLE_NAME}",entity.getString("tableName"))
                    old.execSQL(sql(entity.getString("createSql")))
                    val indices=entity.optJSONArray("indices") ?: continue
                    for(j in 0 until indices.length()) old.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length())old.execSQL(setup.getString(i))
                old.execSQL("INSERT INTO BodyMeasurement14 (id,metric,side,day,value,unit,source,method,methodVersion,recordedAtMs) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>(row.id,row.metric,null,row.day,row.value,row.unit,row.source,row.method,row.methodVersion,row.recordedAtMs))
                old.execSQL("INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>(entry.id,entry.day,entry.name,entry.kcal,entry.protein,entry.fat,entry.carbs,entry.water,entry.stamped))
                old.version=11
            }
            val db=Room.databaseBuilder(ctx,GymDb::class.java,name).addMigrations(*GymDb.allMigrations()).build()
            try { test(db) } finally { db.close() }
        } finally { ctx.deleteDatabase(name) }
    }

    @Test fun productionUpgradePreservesRowsAndLegacyRestoreCanUndo() = runBlocking<Unit> {
        fixture { db ->
            val journal=db.journal()
            val goals=db.goals22()
            assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
            assertTrue(GymDb.SCHEMA_VERSION>=12)
            assertEquals(listOf(row),journal.readBody14())
            assertEquals(listOf(entry),journal.readEntries())
            assertNull(journal.snapshot(emptyMap()).goals22)
            val one=checkNotNull(goals.saveGoal22(draft,0))
            assertNull(goals.saveGoal22(draft,0))
            val two=checkNotNull(goals.saveGoal22(one.copy(target=71.0,recordedDay="2026-10-23",createdAtMs=3000),1))
            assertTrue(runCatching { goals.saveGoal22(two.copy(baseline=two.baseline.copy(value=30.0)),2) }.isFailure)
            assertEquals(listOf(row),journal.readBody14())
            val exported=journalSnapshotRoundTrip(journal)
            assertEquals(GoalArchive22(listOf(one,two)),exported.goals22)
            val archived=checkNotNull(goals.saveGoal22(two.copy(archived=true,recordedDay="2026-10-24",createdAtMs=4000),2))
            val before=listOf(one,two,archived)
            // Simulate the pre-alpha22 top-level shape; do not merely construct an empty GoalArchive22.
            val raw=JSONObject(ArchiveCodec.encode(exported).decodeToString())
            raw.remove("goals22")
            val legacy=ArchiveCodec.decode(raw.toString().encodeToByteArray())
            assertNull(legacy.goals22)
            journal.replaceAll(legacy,emptyMap())
            assertEquals(GoalArchive22(),goals.snapshotGoals22())
            assertEquals(listOf(row),journal.readBody14())
            assertEquals(listOf(entry),journal.readEntries())
            val rollback=ArchiveCodec.decode(checkNotNull(journal.slot("rollback")))
            assertEquals(before,rollback.goals22!!.versions)
            journal.applied()
            journal.replaceAll(rollback,emptyMap())
            assertEquals(before,goals.snapshotGoals22().versions)
            assertEquals(listOf(row),journal.readBody14())
        }
    }

    @Test fun malformedArchiveAndInterruptedGoalInsertBothLeaveEntireDiaryUntouched() = runBlocking<Unit> {
        fixture { db ->
            val journal=db.journal()
            val goals=db.goals22()
            val one=checkNotNull(goals.saveGoal22(draft,0))
            val snapshot=journalSnapshotRoundTrip(journal)
            val next=snapshot.copy(entries=emptyList(),bodyMeasurements=emptyList())
            val gap=next.copy(goals22=GoalArchive22(listOf(one.copy(revision=2))))
            assertTrue(runCatching { journal.replaceAll(gap,emptyMap()) }.isFailure)
            assertNull(journal.slot("rollback")); assertNull(journal.slot("pending"))
            // Force failure at the last table, after legacy tables and checkpoints have been written.
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER qa_reject_goal BEFORE INSERT ON GoalRow22 BEGIN SELECT RAISE(ABORT,'QA insert failure'); END")
            assertTrue(runCatching { journal.replaceAll(next,emptyMap()) }.isFailure)
            assertEquals(listOf(entry),journal.readEntries())
            assertEquals(listOf(row),journal.readBody14())
            assertEquals(listOf(one),goals.snapshotGoals22().versions)
            assertNull(journal.slot("rollback")); assertNull(journal.slot("pending"))
        }
    }

    private suspend fun journalSnapshotRoundTrip(journal:Journal)=
        ArchiveCodec.decode(ArchiveCodec.encode(journal.snapshot(emptyMap())))
}
