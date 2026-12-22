package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Exercises every production migration in one actual Android Room open, in a unique fixture. */
class FoodFullUpgrade20AndroidTest {
    @Test fun roomFourDirectToTenPreservesHistoryAndWritesPinnedPortionsWithoutNetwork() = runBlocking<Unit> {
        val ins = InstrumentationRegistry.getInstrumentation()
        val ctx = ins.targetContext
        val key = "qa-food-full-" + uid()
        val day = "2025-11-04"
        val stamp = 1_762_257_600_000L
        val legacy = Entry("stable-old-food", day, "Alpha12 manual", 260, 11.25, 5.1, 23.8, 0, stamp)
        val water = Entry("stable-old-water", day, "", 0, 0.0, 0.0, 0.0, 275, stamp + 1)
        val rollback = """{"created":1762257600000,"settings":{"name":"Synthetic QA"}}""".encodeToByteArray()
        val zone = java.time.ZoneId.systemDefault().id
        fun open() = Room.databaseBuilder(ctx, GymDb::class.java, key)
            .addMigrations(*GymDb.allMigrations()).build()
        suspend fun withDb(block: suspend (GymDb) -> Unit) {
            val db = open()
            try { block(db) } finally { db.close() }
        }
        try {
            val schema = ins.context.assets.open("dev.rankedgym.GymDb/4.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONObject("database")
            }
            ctx.openOrCreateDatabase(key, Context.MODE_PRIVATE, null).use { old ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    fun sql(raw: String) = raw.replace("${'$'}{TABLE_NAME}", entity.getString("tableName"))
                    old.execSQL(sql(entity.getString("createSql")))
                    val indices = entity.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) old.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
                old.execSQL("INSERT INTO Session (id,title,started,ended,deletedAt,note,repeatId) VALUES (?,?,?,?,?,?,?)",
                    arrayOf<Any?>("old-session", "Alpha12 workout", stamp, stamp + 90_000, stamp + 100_000, "keep", "old-parent"))
                old.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,rir,warmup,recorded,note,restSec,rpe,movementId,kind,arms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("old-effort", "old-session", "Bench press", "CHEST", 67.5, 8, 2, 0, stamp + 30_000, "retain", 90L, null, "rg001", "TOP", null))
                listOf(legacy, water).forEach { e ->
                    old.execSQL("INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                        arrayOf<Any?>(e.id, e.day, e.name, e.kcal, e.protein, e.fat, e.carbs, e.water, e.stamped))
                }
                old.execSQL("INSERT INTO LocalSnapshot (slot,content) VALUES (?,?)", arrayOf<Any?>("rollback", rollback))
                old.version = 4
            }
            lateinit var expectedMeal: Meal20
            withDb { db ->
                val diary = db.journal()
                val food = db.foodJournal20()
                assertEquals(GymDb.SCHEMA_VERSION, db.openHelper.readableDatabase.version)
                val session = diary.readSessions().single()
                assertEquals("old-session", session.id)
                assertEquals("Alpha12 workout", session.title)
                assertEquals("keep", session.note)
                assertEquals("old-parent", session.repeatId)
                assertEquals(stamp + 100_000, session.deletedAt!!)
                assertEquals(zone, session.diaryZone)
                assertNull(session.frozenProgram17)
                val set = diary.readSets().single()
                assertEquals("old-effort", set.id)
                assertEquals(session.id, set.session)
                assertEquals("rg001", set.movementId)
                assertEquals(67.5, set.kg, 0.0)
                assertEquals(8, set.reps)
                assertNull(set.typedLoadJson)
                assertNull(set.movementRevision)
                assertNull(set.complex16Json)
                assertEquals(setOf(legacy, water), diary.readEntries().toSet())
                assertArrayEquals(rollback, diary.slot("rollback"))
                assertEquals(FoodArchive20(), food.snapshotFood20())
                assertNull(food.goalForDay20(day))

                // Direct asset open deliberately cannot use network or a default density.
                val banana = ctx.assets.open(FDC_SR_LEGACY_ASSET20).bufferedReader().use { asset ->
                    parseFdcCatalogue20(asset.readText()).single { it.key == "fdc-sr-legacy:173944" }
                }
                assertEquals("2018-04", banana.sourceRelease)
                assertEquals("Bananas, raw", banana.nameEn)
                val weighed = checkNotNull(MealPortionSnapshot20.capture(banana, FoodPortion20(125.0, FoodUnit20.GRAM), true))
                assertEquals(111.25, weighed.macros.energyKcal!!, 0.0)
                assertEquals(125.0, weighed.grams!!, 0.0)
                assertNull(weighed.milliliters)
                val volume = FoodPortion20(120.0, FoodUnit20.MILLILITER)
                assertNull(MealPortionSnapshot20.capture(banana, volume, true))
                val unmeasured = checkNotNull(MealPortionSnapshot20.capture(banana, volume, true, allowUnknown = true))
                assertEquals(120.0, unmeasured.milliliters!!, 0.0)
                assertNull(unmeasured.grams)
                assertEquals(FoodMacrosSnapshot20(), unmeasured.macros)
                expectedMeal = Meal20(id = "local-offline-meal", day = day, category = "Lunch",
                    portions = listOf(weighed, unmeasured), createdAtMs = stamp + 10)
                assertTrue(food.saveMeal20(expectedMeal, "qa-insert", stamp + 10).applied)
                assertFalse(food.saveMeal20(expectedMeal, "qa-insert", stamp + 11).applied)
                val saved = diary.snapshot(emptyMap())
                val portable = ArchiveCodec.decode(ArchiveCodec.encode(saved))
                assertEquals(setOf(legacy, water), portable.entries.toSet())
                assertEquals(listOf(expectedMeal), portable.food20!!.meals)
            }
            withDb { db ->
                val diary = db.journal()
                val food = db.foodJournal20()
                assertEquals(listOf(expectedMeal), food.mealsForDay20(day))
                val total = dailyFood20(day, food.mealsForDay20(day), diary.readEntries())
                assertEquals(371.25, total.energyKcal.known, 0.0)
                assertNull(total.energyKcal.exact)
                assertEquals(1, total.energyKcal.unknownCount)
                assertEquals(275L, total.legacyWaterMl)
                assertEquals(setOf(legacy, water), diary.readEntries().toSet())
                assertArrayEquals(rollback, diary.slot("rollback"))
            }
        } finally {
            ctx.deleteDatabase(key)
        }
    }
}
