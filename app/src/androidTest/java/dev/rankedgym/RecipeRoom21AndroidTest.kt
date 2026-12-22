package dev.rankedgym

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@Dao
abstract class RecipeTestDao21:RecipeDao21()

@Database(entities=[RecipeRow21::class],version=2,exportSchema=false)
abstract class RecipeTestDb21:RoomDatabase() {
    abstract fun recipes():RecipeTestDao21
}

class RecipeRoom21AndroidTest {
    @Test fun additiveStorageAppendsAndKeepsTheExactOldIngredientFacts() = runBlocking<Unit> {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="qa-recipe-"+recipeId21()
        val source=FoodProduct20(FoodSource20.CUSTOM,"t","Food",nutrition=FoodNutrition20(
            FoodBasis20.PER_100_GRAMS,FoodNutrients20(100.0,10.0,2.0,14.0)),sourceRelease="local-1")
        val weighed=MealPortionSnapshot20.capture(source,FoodPortion20(200.0,FoodUnit20.GRAM))!!
        val draft=RecipeVersion21("dish",0,"Dish",listOf(weighed),200.0,2,1000)
        fun open() = Room.databaseBuilder(ctx,RecipeTestDb21::class.java,name)
            .addMigrations(object:Migration(1,2) {
                override fun migrate(db:SupportSQLiteDatabase)=createRecipeStorage21(db)
            }).build()
        try {
            ctx.openOrCreateDatabase(name,Context.MODE_PRIVATE,null).use { it.version=1 }
            val first=open()
            val export:RecipeArchive21
            try {
                val dao=first.recipes()
                assertTrue(dao.snapshotRecipes21().versions.isEmpty())
                val v1=dao.saveRevision21(draft,0)!!
                val historical=v1.captureMealPortion(1.0,FoodUnit20.PORTION)
                assertNull(dao.saveRevision21(draft,0))
                val v2=dao.saveRevision21(v1.copy(cookedGrams=100.0,writtenAtMs=1100),1)!!
                assertEquals(2,v2.version)
                assertEquals(100.0,historical.grams!!,0.0)
                assertEquals(50.0,v2.captureMealPortion(1.0,FoodUnit20.PORTION).grams!!,0.0)
                val copy=dao.copyRecipe21("dish",1,"copy","Keep earlier",1200)!!
                assertEquals(RecipeOrigin21("dish",1),copy.copiedFrom)
                assertEquals(copy,dao.copyRecipe21("dish",1,"copy","Keep earlier",1300))
                export=dao.snapshotRecipes21()
                val broken=export.copy(versions=export.versions.filterNot { it.recipeId=="dish" && it.version==1 })
                assertTrue(runCatching { dao.replaceRecipes21(broken) }.isFailure)
                assertEquals(export,dao.snapshotRecipes21())
                assertEquals(export,RecipeArchiveCodec21.decode(RecipeArchiveCodec21.encode(export)))
            } finally { first.close() }
            val second=open()
            try {
                assertEquals(export,second.recipes().snapshotRecipes21())
                assertEquals(weighed,second.recipes().immutableVersion21("dish",1)!!.ingredients.single())
            } finally { second.close() }
        } finally { ctx.deleteDatabase(name) }
    }
}
