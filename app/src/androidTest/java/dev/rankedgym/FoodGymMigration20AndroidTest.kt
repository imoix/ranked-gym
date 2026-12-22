package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Run only on the integrated alpha20 APK, where both exported app schemas are available. */
class FoodGymMigration20AndroidTest {
    @Test fun actualGymSchemaNineToTenKeepsLegacyManualDiary() = runBlocking<Unit> {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val name="qa-food-gym-"+foodId20()
        val day="2026-12-20"
        try {
            val schema=ins.context.assets.open("dev.rankedgym.GymDb/9.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONObject("database")
            }
            ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { old ->
                val entities=schema.getJSONArray("entities")
                for(i in 0 until entities.length()) {
                    val entity=entities.getJSONObject(i)
                    fun sql(raw:String)=raw.replace("${'$'}{TABLE_NAME}",entity.getString("tableName"))
                    old.execSQL(sql(entity.getString("createSql")))
                    val indices=entity.optJSONArray("indices")
                    if(indices!=null) for(j in 0 until indices.length())
                        old.execSQL(sql(indices.getJSONObject(j).getString("createSql")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length()) old.execSQL(setup.getString(i))
                old.execSQL("INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("actual-v9-entry",day,"Old",260,11.25,5.1,23.8,333,1_797_720_000_000L))
                old.version=9
            }
            val db=Room.databaseBuilder(ctx,GymDb::class.java,name)
                .addMigrations(*GymDb.allMigrations()).build()
            try {
                val old=db.journal().readEntries().single()
                assertEquals(GymDb.SCHEMA_VERSION,db.openHelper.readableDatabase.version)
                assertEquals("actual-v9-entry",old.id);assertEquals(day,old.day)
                val combined=dailyFood20(day,emptyList(),listOf(old))
                assertEquals(260.0,combined.energyKcal.exact!!,0.0)
                assertEquals(11.25,combined.proteinG.exact!!,0.0)
                assertEquals(5.1,combined.fatG.exact!!,0.0)
                assertEquals(23.8,combined.carbsG.exact!!,0.0)
                assertEquals(333L,combined.legacyWaterMl)
                val names=listOf("FoodMealRow20","FoodTemplateRow20","FoodGoalRow20","FoodOperation20","FoodShelfRow20")
                names.forEach { table ->
                    db.openHelper.readableDatabase.query("SELECT count(*) FROM "+table).use {
                        assertTrue(it.moveToFirst())
                        assertEquals(0,it.getInt(0))
                    }
                }
            } finally { db.close() }
        } finally { ctx.deleteDatabase(name) }
    }

    @Test fun foodAndLegacyRollbackAreOneTransactionAndRestoreBothWithProfile() = runBlocking<Unit> {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="qa-food-atomic-"+foodId20()
        val day="2026-12-21"
        val stamp=1_797_720_000_000L
        val db=Room.databaseBuilder(ctx,GymDb::class.java,name).addMigrations(*GymDb.allMigrations()).build()
        val preferences=ctx.getSharedPreferences(name,Context.MODE_PRIVATE)
        val profileFile=java.io.File(ctx.cacheDir,name+".preferences_pb")
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        try {
            val store=ProfileStore14.forTest(profileFile,preferences,scope)
            store.update { it.copy(profile=Profile14(name="Before")) }
            val journal=db.journal()
            journal.profileStore=store
            val oldEntry=Entry("old",day,"Old",260,11.25,5.1,23.8,333,stamp)
            journal.add(oldEntry)
            val previousMeal=Meal20("old-meal",day,"Before meal",
                listOf(MealPortionSnapshot20.manual("Originally logged",FoodMacrosSnapshot20(80.0))),stamp)
            assertTrue(db.foodJournal20().saveMeal20(previousMeal,"old-op",stamp).applied)
            val before=db.foodJournal20().snapshotFood20()

            val afterMeal=Meal20("new-meal",day,"After meal",
                listOf(MealPortionSnapshot20.manual("Explicit label",FoodMacrosSnapshot20(35.0))),stamp)
            val afterGoal=ManualFoodGoal20("new-goal",day,FoodMacrosSnapshot20(1600.0),stamp,version=1)
            val afterFood=FoodArchive20(meals=listOf(afterMeal),goals=listOf(afterGoal))
            val replacement=Archive(entries=listOf(oldEntry.copy(id="new-legacy",kcal=100)),
                settings=mapOf("name" to "After"),profile14=ProfileState14(profile=Profile14(name="After")),
                food20=afterFood)
            assertEquals(afterFood,ArchiveCodec.decode(ArchiveCodec.encode(replacement)).food20)

            // Controlled failure inside the food DAO after it has rewritten meals; the outer
            // Journal transaction must unwind both DAOs and the pending/rollback checkpoints.
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER qa_fail_food_goal BEFORE INSERT ON FoodGoalRow20 BEGIN SELECT RAISE(ABORT, 'synthetic validation fixture'); END")
            assertTrue(runCatching { journal.replaceAll(replacement,preferences.portable()) }.isFailure)
            assertEquals(listOf(oldEntry),journal.readEntries())
            assertEquals(before,db.foodJournal20().snapshotFood20())
            assertEquals("Before",store.read().profile.name)
            assertNull(journal.slot("pending"))
            assertNull(journal.slot("rollback"))
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER qa_fail_food_goal")

            journal.replaceAll(replacement,preferences.portable())
            assertEquals(afterFood,db.foodJournal20().snapshotFood20())
            assertNotNull(journal.slot("pending"))
            assertEquals("Before",store.read().profile.name)
            journal.finishRestore(preferences)
            assertEquals("After",store.read().profile.name)
            val prior=ArchiveCodec.decode(journal.slot("rollback")!!)
            assertEquals(before,prior.food20)
            assertEquals(listOf(oldEntry),prior.entries)
            assertEquals("Before",prior.profile14?.profile?.name)
            journal.replaceAll(prior,preferences.portable())
            journal.finishRestore(preferences)
            assertEquals(before,db.foodJournal20().snapshotFood20())
            assertEquals(listOf(oldEntry),journal.readEntries())
            assertEquals("Before",store.read().profile.name)
        } finally {
            val job=scope.coroutineContext[Job]
            scope.cancel();job?.join()
            db.close()
            ctx.deleteDatabase(name)
            ctx.deleteSharedPreferences(name)
            profileFile.delete()
        }
    }
}
