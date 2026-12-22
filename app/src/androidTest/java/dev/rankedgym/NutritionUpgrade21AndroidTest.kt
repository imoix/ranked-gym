package dev.rankedgym

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Real old-schema files in isolated per-test database names; never opens GymDb.get or owner prefs. */
class NutritionUpgrade21AndroidTest {
    @Test fun roomTenDirectUpgradePreservesAlpha20FoodArchiveAndMoveReceipt() = runBlocking<Unit> {
        val catalogue = FoodCatalogueState20(
            custom = listOf(FoodProduct20(FoodSource20.CUSTOM, "qa-pantry", "Synthetic dry blend",
                nutrition = FoodNutrition20(FoodBasis20.PER_100_GRAMS, FoodNutrients20(200.0, 16.0, null, 30.0)),
                sourceRelease = "local-2")),
            favoriteKeys = setOf("custom:qa-pantry"),
            recentKeys = listOf("fdc-sr-legacy:173944", "custom:qa-pantry"),
        )
        val known = MealPortionSnapshot20(
            id = "a20-weighed", name = "Bananas, raw", source = "USDA_SR_LEGACY",
            productKey = "fdc-sr-legacy:173944", sourceRelease = "2018-04", basis = FoodBasis20.PER_100_GRAMS,
            amount = 125.0, unit = FoodUnit20.GRAM, grams = 125.0,
            macros = FoodMacrosSnapshot20(111.25, 1.3625, 0.4125, 28.55),
        )
        val unknown = MealPortionSnapshot20(
            id = "a20-volume", name = "Synthetic dry blend", source = "CUSTOM",
            productKey = "custom:qa-pantry", sourceRelease = "local-2", basis = FoodBasis20.PER_100_GRAMS,
            amount = 120.0, unit = FoodUnit20.MILLILITER, milliliters = 120.0,
        )
        val original = Meal20(id = "a20-meal", day = TODAY, category = "Synthetic lunch",
            portions = listOf(known, unknown), createdAtMs = STAMP)
        val moved = original.copy(day = TOMORROW, revision = 1)
        val operation = FoodOperation20.make("a20-move-op", "move:${original.id}:$TOMORROW", STAMP + 1,
            before = listOf(original), after = listOf(moved))
        val goal = ManualFoodGoal20("a20-goal", TODAY,
            FoodMacrosSnapshot20(1900.0, 0.0, null, null), createdAtMs = STAMP, version = 1)
        val template = MealTemplate20("a20-template", "Stored template", "Synthetic lunch", listOf(known), STAMP)
        val expected = FoodArchive20(listOf(moved), listOf(template), listOf(goal), listOf(operation), FoodShelf20.from(catalogue))
        // This old top-level shape intentionally has no recipe, supplement, barcode, OCR, or micro extension.
        val oldPayload = JSONObject().put("created", STAMP).put("entries", oldEntriesJson())
            .put("settings", JSONObject().put("glass", "250").put("water", "1600"))
            .put("profile14", JSONObject().put("profile", JSONObject().put("name", "Isolated QA")))
            .put("food20", JSONObject(FoodBackupCodec20.encode(expected))).toString().encodeToByteArray()
        withOldDb(10, initial = { old ->
            seedOldDiary(old, v10 = true)
            val mealRow = FoodMealRow20.from(moved)
            old.execSQL("INSERT INTO FoodMealRow20 (id,day,payload) VALUES (?,?,?)",
                arrayOf<Any?>(mealRow.id, mealRow.day, mealRow.payload))
            val templateRow = FoodTemplateRow20.from(template)
            old.execSQL("INSERT INTO FoodTemplateRow20 (id,payload) VALUES (?,?)",
                arrayOf<Any?>(templateRow.id, templateRow.payload))
            val goalRow = FoodGoalRow20.from(goal)
            old.execSQL("INSERT INTO FoodGoalRow20 (id,version,payload) VALUES (?,?,?)",
                arrayOf<Any?>(goalRow.id, goalRow.version, goalRow.payload))
            old.execSQL("INSERT INTO FoodOperation20 (id,action,changedAtMs,inverseJson,undoneAtMs) VALUES (?,?,?,?,?)",
                arrayOf<Any?>(operation.id, operation.action, operation.changedAtMs, operation.inverseJson, operation.undoneAtMs))
            old.execSQL("INSERT INTO FoodShelfRow20 (slot,payload) VALUES (?,?)",
                arrayOf<Any?>(0, FoodShelfCodec20.encode(catalogue)))
            old.execSQL("INSERT INTO LocalSnapshot (slot,content) VALUES (?,?)", arrayOf<Any?>("rollback", oldPayload))
        }) {
            open { db ->
                assertMigratedAndNewSectionsEmpty(db)
                assertDiary(db, oldZone = "Europe/Chisinau")
                val journal = db.journal()
                assertEquals(listOf(RankCalibrationRecord("keep-rank-cal", "rg001", STAMP, "Europe/Chisinau", 85.25)),
                    journal.readRankCalibration())
                assertEquals(listOf(BodyMeasurement14("keep-body", "ARM", "LEFT", TODAY, 32.25, "CM",
                    "MANUAL", "MANUAL", 1, STAMP, STAMP + 1000)), journal.readBody14())
                assertArrayEquals(oldPayload, journal.slot("rollback"))
                val old = ArchiveCodec.decode(checkNotNull(journal.slot("rollback")))
                assertEquals(expected, old.food20)
                assertEquals(oldEntries.toSet(), old.entries.toSet())
                assertEquals("Isolated QA", old.profile14?.profile?.name)
                val nutrition = db.foodJournal20()
                assertEquals(expected, nutrition.snapshotFood20())
                assertEquals(catalogue, nutrition.readCatalogue20())
                assertEquals(goal, nutrition.goalForDay20(TOMORROW))
                assertEquals(0.0, nutrition.goalForDay20(TOMORROW)!!.macros.proteinG!!, 0.0)
                assertNull(nutrition.goalForDay20(TOMORROW)!!.macros.fatG)
                assertEquals(listOf(moved), nutrition.mealsForDay20(TOMORROW))
                assertNull(moved.portions.last().grams)
                assertEquals(FoodMacrosSnapshot20(), moved.portions.last().macros)
                assertFalse(nutrition.moveMeal20(moved.id, TOMORROW, operation.id, STAMP + 2).applied)
                assertEquals(FoodUndoResult20.UNDONE, nutrition.undoFood20(operation.id, STAMP + 3))
                assertEquals(FoodUndoResult20.ALREADY_UNDONE, nutrition.undoFood20(operation.id, STAMP + 4))
            }
            open { db ->
                val journal = db.journal()
                val nutrition = db.foodJournal20()
                val snapshot = nutrition.snapshotFood20()
                assertEquals(listOf(original.copy(revision = 2)), nutrition.mealsForDay20(TODAY))
                assertTrue(nutrition.mealsForDay20(TOMORROW).isEmpty())
                assertEquals(listOf(operation.copy(undoneAtMs = STAMP + 3)), snapshot.operations)
                assertEquals(listOf(goal), snapshot.goals)
                assertEquals(listOf(template), snapshot.templates)
                assertEquals(oldEntries.toSet(), journal.readEntries().toSet())
                val totals = dailyFood20(TODAY, snapshot.meals, journal.readEntries())
                assertEquals(371.25, totals.energyKcal.known, 0.0)
                assertEquals(1, totals.energyKcal.unknownCount)
                assertNull(totals.energyKcal.exact)
                assertEquals(275L, totals.legacyWaterMl)
                val portable = ArchiveCodec.decode(ArchiveCodec.encode(journal.snapshot(emptyMap())))
                assertEquals(snapshot, portable.food20)
                assertEquals(oldEntries.toSet(), portable.entries.toSet())
            }
        }
    }

    @Test fun roomFourDirectUpgradeKeepsAlpha12ManualDaysWithoutInventingNutrition() = runBlocking<Unit> {
        val oldPayload = JSONObject().put("created", STAMP).put("entries", oldEntriesJson())
            .put("settings", JSONObject().put("glass", "250")).toString().encodeToByteArray()
        val upgradeZone = java.time.ZoneId.systemDefault().id
        withOldDb(4, initial = { old ->
            seedOldDiary(old, v10 = false)
            old.execSQL("INSERT INTO LocalSnapshot (slot,content) VALUES (?,?)", arrayOf<Any?>("rollback", oldPayload))
        }) {
            open { db ->
                assertMigratedAndNewSectionsEmpty(db)
                assertDiary(db, oldZone = upgradeZone)
                assertArrayEquals(oldPayload, db.journal().slot("rollback"))
                val old = ArchiveCodec.decode(checkNotNull(db.journal().slot("rollback")))
                assertEquals(oldEntries.toSet(), old.entries.toSet())
                assertNull(old.food20)
                assertEquals(FoodArchive20(), db.foodJournal20().snapshotFood20())
                assertNull(db.foodJournal20().goalForDay20(TODAY))
                val now = db.journal().snapshot(emptyMap())
                assertNull(now.food20)
                val first = dailyFood20(TODAY, emptyList(), now.entries)
                val second = dailyFood20(TOMORROW, emptyList(), now.entries)
                assertEquals(260.0, first.energyKcal.exact!!, 0.0)
                assertEquals(275L, first.legacyWaterMl)
                assertEquals(90.0, second.energyKcal.exact!!, 0.0)
                assertEquals(140L, second.legacyWaterMl)
            }
        }
    }

    private suspend fun assertDiary(db: GymDb, oldZone: String) {
        val journal = db.journal()
        val session = journal.readSessions().single()
        assertEquals("keep-session", session.id)
        assertEquals("Synthetic lift", session.title)
        assertEquals("stable workout note", session.note)
        assertEquals(STAMP + 60_000L, session.ended!!)
        assertEquals(STAMP + 62_000L, session.deletedAt!!)
        assertEquals(oldZone, session.diaryZone)
        val set = journal.readSets().single()
        assertEquals("keep-effort", set.id)
        assertEquals(session.id, set.session)
        assertEquals("rg001", set.movementId)
        assertEquals(67.5, set.kg, 0.0)
        assertEquals(8, set.reps)
        assertEquals(oldZone, set.rankZone)
        assertEquals("stable set note", set.note)
        assertEquals(oldEntries.toSet(), journal.readEntries().toSet())
    }

    private fun assertMigratedAndNewSectionsEmpty(db: GymDb) {
        assertTrue("This regression must run against an actual post-alpha20 schema", GymDb.SCHEMA_VERSION > 10)
        val conn = db.openHelper.readableDatabase
        assertEquals(GymDb.SCHEMA_VERSION, conn.version)
        listOf("RecipeRow21", "SupplementCard21", "SupplementEvent21").forEach { table ->
            conn.query("SELECT COUNT(*) FROM " + table).use {
                assertTrue(it.moveToFirst())
                assertEquals("$table should not fabricate any legacy rows", 0, it.getInt(0))
            }
        }
    }

    private class OpenFixture(val context: Context, val name: String) {
        suspend fun open(use: suspend (GymDb) -> Unit) {
            val db = Room.databaseBuilder(context, GymDb::class.java, name)
                .addMigrations(*GymDb.allMigrations()).build()
            try { use(db) } finally { db.close() }
        }
    }

    private suspend fun withOldDb(
        version: Int,
        initial: (SQLiteDatabase) -> Unit,
        check: suspend OpenFixture.() -> Unit,
    ) {
        val ins = InstrumentationRegistry.getInstrumentation()
        val ctx = ins.targetContext
        val name = "qa-nutrition-upgrade-$version-" + uid()
        try {
            val schema = ins.context.assets.open("dev.rankedgym.GymDb/$version.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONObject("database")
            }
            ctx.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun sql(template: String) = template.replace("${'$'}{TABLE_NAME}", table.getString("tableName"))
                    old.execSQL(sql(table.getString("createSql")))
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) old.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup = schema.getJSONArray("setupQueries")
                for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
                initial(old)
                old.version = version
            }
            OpenFixture(ctx, name).check()
        } finally {
            ctx.deleteDatabase(name)
        }
    }

    private fun seedOldDiary(old: SQLiteDatabase, v10: Boolean) {
        old.execSQL("INSERT INTO Session (id,title,started,ended,deletedAt,note,repeatId) VALUES (?,?,?,?,?,?,?)",
            arrayOf<Any?>("keep-session", "Synthetic lift", STAMP, STAMP + 60_000L, STAMP + 62_000L,
                "stable workout note", null))
        old.execSQL("INSERT INTO Effort (id,session,name,muscle,kg,reps,warmup,recorded,note,movementId) VALUES (?,?,?,?,?,?,?,?,?,?)",
            arrayOf<Any?>("keep-effort", "keep-session", "Bench press", "CHEST", 67.5, 8, 0, STAMP + 20_000,
                "stable set note", "rg001"))
        if (v10) {
            old.execSQL("UPDATE Session SET diaryZone=?", arrayOf<Any?>("Europe/Chisinau"))
            old.execSQL("UPDATE Effort SET rankZone=?", arrayOf<Any?>("Europe/Chisinau"))
            old.execSQL("INSERT INTO RankCalibrationRecord (id,movementId,atMs,zoneId,referenceKg) VALUES (?,?,?,?,?)",
                arrayOf<Any?>("keep-rank-cal", "rg001", STAMP, "Europe/Chisinau", 85.25))
            old.execSQL("INSERT INTO BodyMeasurement14 (id,metric,side,day,value,unit,source,method,methodVersion,recordedAtMs,deletedAtMs) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>("keep-body", "ARM", "LEFT", TODAY, 32.25, "CM", "MANUAL", "MANUAL", 1, STAMP, STAMP + 1000))
        }
        oldEntries.forEach { e ->
            old.execSQL("INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                arrayOf<Any?>(e.id, e.day, e.name, e.kcal, e.protein, e.fat, e.carbs, e.water, e.stamped))
        }
    }

    private fun oldEntriesJson() = JSONArray().apply {
        oldEntries.forEach { e ->
            put(JSONObject().put("id", e.id).put("day", e.day).put("name", e.name)
                .put("kcal", e.kcal).put("protein", e.protein).put("fat", e.fat).put("carbs", e.carbs)
                .put("water", e.water).put("stamped", e.stamped))
        }
    }

    private companion object {
        const val TODAY = "2025-11-04"
        const val TOMORROW = "2025-11-05"
        const val STAMP = 1_762_257_600_000L
        val oldEntries = listOf(
            Entry("keep-food-a", TODAY, "Original manual macros", 260, 11.25, 5.1, 23.8, 0, STAMP),
            Entry("keep-water-a", TODAY, "", 0, 0.0, 0.0, 0.0, 275, STAMP + 1),
            Entry("keep-food-b", TOMORROW, "Other day mixed", 90, 0.0, 3.0, 6.0, 140, STAMP + 2),
        )
    }
}
