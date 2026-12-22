package dev.rankedgym

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Direct migration from real alpha12 schema: version 4 in release commit 96dac38 Store.kt and
 * README. No intervening app version or catalogue-based reconstruction of old entries. */
class FoodLegacyAlpha12Migration20AndroidTest {
    @Test fun directAlpha12ToCurrentPreservesEachDaysKnownManualMacrosAndWater() = runBlocking<Unit> {
        val ins=InstrumentationRegistry.getInstrumentation()
        val ctx=ins.targetContext
        val databaseName="qa-alpha12-food-"+foodId20()
        val d1="2026-12-20"
        val d2="2026-12-21"
        val t=1_797_720_000_000L
        val rows=listOf(
            Entry("first-food",d1,"Manual lunch",320,10.25,4.5,45.75,0,t),
            Entry("first-water",d1,"",0,0.0,0.0,0.0,333,t+1000),
            Entry("first-mixed",d1,"Manual snack",125,2.5,3.25,8.5,100,t+2000),
            Entry("second-mixed",d2,"Manual breakfast",210,8.5,6.125,18.5,225,t+86_400_000),
            Entry("second-food",d2,"Manual dinner",90,1.25,0.0,3.125,0,t+86_401_000),
        )
        try {
            val schema=ins.context.assets.open("dev.rankedgym.GymDb/4.json").bufferedReader().use {
                JSONObject(it.readText()).getJSONObject("database")
            }
            assertEquals(4,schema.getInt("version"))
            ctx.openOrCreateDatabase(databaseName,Context.MODE_PRIVATE,null).use { old ->
                val tables=schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val entity=tables.getJSONObject(i)
                    fun sql(raw:String)=raw.replace("${'$'}{TABLE_NAME}",entity.getString("tableName"))
                    old.execSQL(sql(entity.getString("createSql")))
                    val indexes=entity.optJSONArray("indices")
                    if(indexes!=null) for(j in 0 until indexes.length())
                        old.execSQL(sql(indexes.getJSONObject(j).getString("createSql")))
                }
                val setup=schema.getJSONArray("setupQueries")
                for(i in 0 until setup.length()) old.execSQL(setup.getString(i))
                for(e in rows) old.execSQL(
                    "INSERT INTO Entry (id,day,name,kcal,protein,fat,carbs,water,stamped) VALUES (?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any?>(e.id,e.day,e.name,e.kcal,e.protein,e.fat,e.carbs,e.water,e.stamped),
                )
                old.version=4
            }

            val latest=Room.databaseBuilder(ctx,GymDb::class.java,databaseName)
                .addMigrations(*GymDb.allMigrations()).build()
            try {
                val journal=latest.journal()
                assertTrue(GymDb.SCHEMA_VERSION>=10)
                assertEquals(GymDb.SCHEMA_VERSION,latest.openHelper.readableDatabase.version)
                val actual=journal.readEntries()
                assertEquals(rows.associateBy { it.id },actual.associateBy { it.id })

                // Alpha12 treated these rows as manual aggregates. Preserve the grouping and
                // totals exactly, including hydration attached to the same row as food.
                val food=latest.foodJournal20().snapshotFood20()
                assertEquals(FoodArchive20(),food)
                fun verify(day:String,kcal:Double,p:Double,f:Double,c:Double,water:Long,count:Int) {
                    val totals=dailyFood20(day,food.meals,actual)
                    assertEquals(kcal,totals.energyKcal.exact!!,0.0)
                    assertEquals(p,totals.proteinG.exact!!,0.0)
                    assertEquals(f,totals.fatG.exact!!,0.0)
                    assertEquals(c,totals.carbsG.exact!!,0.0)
                    assertEquals(water,totals.legacyWaterMl)
                    assertEquals(count,totals.legacyEntryCount)
                    assertEquals(0,totals.mealCount)
                }
                verify(d1,445.0,12.75,7.75,54.25,433L,3)
                verify(d2,300.0,9.75,6.125,21.625,225L,2)

                val exported=ArchiveCodec.decode(ArchiveCodec.encode(journal.snapshot(emptyMap())))
                assertEquals(actual,exported.entries)
                assertNull(exported.food20)
            } finally { latest.close() }
        } finally { ctx.deleteDatabase(databaseName) }
    }
}
