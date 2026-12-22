package dev.rankedgym

import android.content.Context
import androidx.room.Database
import androidx.room.Dao
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@Dao
abstract class FoodTestDao20:FoodJournal20()

@Database(
    entities=[Entry::class,FoodMealRow20::class,FoodTemplateRow20::class,FoodGoalRow20::class,
        FoodOperation20::class,FoodShelfRow20::class],
    version=2,exportSchema=false,
)
abstract class FoodTestDb20:RoomDatabase() {
    abstract fun food():FoodTestDao20
}

class FoodJournal20AndroidTest {
    @Test fun copyMoveUndoAndRestoreKeepLegacyAndNewRecordsSeparate() = runBlocking<Unit> {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val key="qatest-food-"+foodId20()
        val oldDay="2026-12-20";val newDay="2026-12-21";val stamp=1_797_720_000_000L
        val oldMacros=FoodMacrosSnapshot20(180.0,10.0,5.0,12.0)
        val oldEntry=Entry("legacy",oldDay,"Legacy",180,10.0,5.0,12.0,275,stamp)
        fun open()=Room.databaseBuilder(context,FoodTestDb20::class.java,key)
            .addMigrations(object : Migration(1,2) {
                override fun migrate(db:SupportSQLiteDatabase)=createFoodJournal20(db)
            }).build()
        try {
            context.openOrCreateDatabase(key,Context.MODE_PRIVATE,null).use { sql ->
                sql.execSQL("CREATE TABLE Entry (id TEXT NOT NULL PRIMARY KEY, day TEXT NOT NULL, name TEXT NOT NULL, kcal INTEGER NOT NULL, protein REAL NOT NULL, fat REAL NOT NULL, carbs REAL NOT NULL, water INTEGER NOT NULL, stamped INTEGER NOT NULL)")
                sql.execSQL("INSERT INTO Entry VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>("legacy",oldDay,"Legacy",180,10.0,5.0,12.0,275,stamp))
                sql.version=1
            }
            val first=open()
            val saved:FoodArchive20
            try {
                val dao=first.food()
                val meal=Meal20("new",oldDay,"My lunch",listOf(MealPortionSnapshot20.manual("Soup",
                    FoodMacrosSnapshot20(80.0,3.0,null,7.0))),stamp)
                assertTrue(dao.saveMeal20(meal,"save-one",stamp).applied)
                assertFalse(dao.saveMeal20(meal,"save-one",stamp).applied)
                val initial=dailyFood20(oldDay,dao.snapshotFood20().meals,listOf(oldEntry))
                assertEquals(260.0,initial.energyKcal.exact!!,0.0)
                assertEquals(1,initial.fatG.unknownCount)
                val copy=dao.copyDay20(oldDay,newDay,"copy-day",stamp+10,
                    listOf(MealPortionSnapshot20.manual("Old recorded macros",oldMacros)))
                assertTrue(copy.applied);assertEquals(2,copy.mealIds.size)
                assertFalse(dao.copyDay20(oldDay,newDay,"copy-day",stamp+11).applied)
                val snapshot=dao.snapshotFood20()
                assertEquals(260.0,dailyFood20(newDay,snapshot.meals,listOf(oldEntry)).energyKcal.exact!!,0.0)
                assertEquals(275L,dailyFood20(oldDay,snapshot.meals,listOf(oldEntry)).legacyWaterMl)

                assertTrue(dao.moveMeal20("new",newDay,"move",stamp+20).applied)
                assertEquals(180.0,dailyFood20(oldDay,dao.snapshotFood20().meals,listOf(oldEntry)).energyKcal.exact!!,0.0)
                assertEquals(FoodUndoResult20.STALE,dao.undoFood20("save-one",stamp+21))
                assertEquals(FoodUndoResult20.UNDONE,dao.undoFood20("move",stamp+22))
                assertEquals(FoodUndoResult20.ALREADY_UNDONE,dao.undoFood20("move",stamp+23))
                assertEquals(260.0,dailyFood20(oldDay,dao.snapshotFood20().meals,listOf(oldEntry)).energyKcal.exact!!,0.0)

                val initialGoal=ManualFoodGoal20("goal-1",oldDay,FoodMacrosSnapshot20(1700.0),stamp)
                assertEquals(1,dao.saveGoal20(initialGoal).version)
                assertEquals(1,dao.saveGoal20(initialGoal).version)
                assertEquals(2,dao.saveGoal20(ManualFoodGoal20("goal-2",newDay,FoodMacrosSnapshot20(),stamp+30)).version)
                val item=FoodProduct20(FoodSource20.CUSTOM,"x","Product",
                    nutrition=FoodNutrition20(FoodBasis20.PER_100_GRAMS,FoodNutrients20(200.0)))
                assertEquals("local-1",dao.putPersonalFood20(item).sourceRelease)
                dao.setFavorite20(item.key,true)
                dao.rememberFood20(item.key)
                assertEquals("local-2",dao.putPersonalFood20(item.copy(nameEn="Revised")).sourceRelease)
                saved=dao.snapshotFood20()
                assertEquals(saved,FoodBackupCodec20.decode(FoodBackupCodec20.encode(saved)))
                assertTrue(runCatching { dao.replaceFood20(saved.copy(meals=emptyList())) }.isFailure)
                assertEquals(saved,dao.snapshotFood20())
                dao.replaceFood20(FoodArchive20())
                assertTrue(dao.snapshotFood20().meals.isEmpty())
                dao.replaceFood20(saved)
            } finally { first.close() }

            val second=open()
            try {
                assertEquals(saved,second.food().snapshotFood20())
                assertEquals(1700.0,foodGoalForDay20(saved.goals,oldDay)!!.macros.energyKcal!!,0.0)
                assertNull(foodGoalForDay20(saved.goals,newDay)!!.macros.energyKcal)
                second.openHelper.readableDatabase.query("SELECT kcal,water FROM Entry WHERE id='legacy'").use {
                    assertTrue(it.moveToFirst());assertEquals(180,it.getInt(0));assertEquals(275,it.getInt(1));assertFalse(it.moveToNext())
                }
            } finally { second.close() }
        } finally { context.deleteDatabase(key) }
    }
}
