package dev.rankedgym

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val foodJson20 = Json { encodeDefaults=true; explicitNulls=false }

@Serializable
@Entity(indices=[Index("day")])
data class FoodMealRow20(@PrimaryKey val id:String,val day:String,val payload:String) {
    fun meal():Meal20 {
        require(payload.length<=512_000)
        val value=foodJson20.decodeFromString<Meal20>(payload).validate()
        require(value.id==id && value.day==day)
        return value
    }

    companion object {
        internal fun from(value:Meal20) =
            FoodMealRow20(value.id,value.day,foodJson20.encodeToString(value.copy(portions=value.portions.toList()).validate())).also {
                require(it.payload.length<=512_000)
            }
    }
}

@Serializable
@Entity
data class FoodTemplateRow20(@PrimaryKey val id:String,val payload:String) {
    fun template():MealTemplate20 {
        require(payload.length<=512_000)
        return foodJson20.decodeFromString<MealTemplate20>(payload).validate().also { require(it.id==id) }
    }

    companion object {
        internal fun from(value:MealTemplate20) =
            FoodTemplateRow20(value.id,foodJson20.encodeToString(value.copy(portions=value.portions.toList()).validate())).also {
                require(it.payload.length<=512_000)
            }
    }
}

@Serializable
@Entity
data class FoodGoalRow20(@PrimaryKey val id:String,val version:Int,val payload:String) {
    fun goal():ManualFoodGoal20 {
        require(payload.length<=2048)
        return foodJson20.decodeFromString<ManualFoodGoal20>(payload).validate().also {
            require(it.id==id && it.version==version && version>0)
        }
    }

    companion object {
        internal fun from(g:ManualFoodGoal20) =
            FoodGoalRow20(g.id,g.version,foodJson20.encodeToString(g.validate())).also {
                require(it.version>0 && it.payload.length<=2048)
            }
    }
}

/** An operation's before image and expected revisions allow conservative undo across process death.
 * A later edit to any affected meal makes its preceding operation stale, never overwrites it. */
@Serializable
data class FoodMutation20(
    val before:List<Meal20> = emptyList(),
    val afterRevision:Map<String,Int> = emptyMap(),
) {
    fun validate() {
        require(afterRevision.size in 1..1000 && afterRevision.all { (id,v)->validFoodId20(id)&&v>=0 })
        require(before.size<=100 && before.distinctBy{it.id}.size==before.size)
        before.forEach {
            it.validate()
            require(afterRevision[it.id]==it.revision+1)
        }
    }
}

@Serializable
@Entity
data class FoodOperation20(
    @PrimaryKey val id:String, val action:String, val changedAtMs:Long,
    val inverseJson:String, val undoneAtMs:Long?=null,
) {
    fun mutation():FoodMutation20 {
        require(validFoodId20(id) && action.length in 1..420 && inverseJson.length<=650_000)
        require(changedAtMs in 0..LAST_FOOD_INSTANT20)
        require(undoneAtMs==null || undoneAtMs in changedAtMs..LAST_FOOD_INSTANT20)
        return foodJson20.decodeFromString<FoodMutation20>(inverseJson).also { it.validate() }
    }

    companion object {
        internal fun make(id:String,action:String,whenMs:Long,before:List<Meal20>,after:List<Meal20>):FoodOperation20 {
            val data=FoodMutation20(before,after.associate { it.id to it.revision })
            val row=FoodOperation20(id,action,whenMs,foodJson20.encodeToString(data))
            row.mutation()
            return row
        }
    }
}

/** Optional extension of .rgym. Legacy archive decoding uses an empty aggregate by default. */
@Serializable
data class FoodArchive20(
    val meals:List<Meal20> = emptyList(),
    val templates:List<MealTemplate20> = emptyList(),
    val goals:List<ManualFoodGoal20> = emptyList(),
    val operations:List<FoodOperation20> = emptyList(),
    val catalogue:FoodShelf20?=null,
) {
    fun validate():FoodArchive20 {
        catalogue?.let { FoodShelfCodec20.encode(it.state()) }
        require(meals.size<=100_000 && templates.size<=2000 && goals.size<=10_000 && operations.size<=100_000)
        require(meals.distinctBy { it.id }.size==meals.size)
        require(templates.distinctBy { it.id }.size==templates.size)
        require(goals.distinctBy { it.id }.size==goals.size && goals.distinctBy { it.version }.size==goals.size)
        require(operations.distinctBy { it.id }.size==operations.size)
        meals.forEach { FoodMealRow20.from(it) }
        templates.forEach { FoodTemplateRow20.from(it) }
        goals.forEach { FoodGoalRow20.from(it) }
        val present=meals.associateBy { it.id }
        operations.forEach { event ->
            val after=event.mutation().afterRevision
            require(after.all { (id,v)->(present[id]?.revision ?: -1)>=v })
        }
        return this
    }
}

object FoodBackupCodec20 {
    private const val LIMIT=48 * 1024 * 1024
    fun encode(value:FoodArchive20):String=foodJson20.encodeToString(value.validate()).also { require(it.length<=LIMIT) }
    fun decode(raw:String):FoodArchive20 {
        require(raw.length<=LIMIT)
        return foodJson20.decodeFromString<FoodArchive20>(raw).validate()
    }
}

fun createFoodJournal20(db:SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS FoodMealRow20 (id TEXT NOT NULL PRIMARY KEY, day TEXT NOT NULL, payload TEXT NOT NULL)")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_FoodMealRow20_day ON FoodMealRow20 (day)")
    db.execSQL("CREATE TABLE IF NOT EXISTS FoodTemplateRow20 (id TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS FoodGoalRow20 (id TEXT NOT NULL PRIMARY KEY, version INTEGER NOT NULL, payload TEXT NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS FoodShelfRow20 (slot INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS FoodOperation20 (id TEXT NOT NULL PRIMARY KEY, action TEXT NOT NULL, changedAtMs INTEGER NOT NULL, inverseJson TEXT NOT NULL, undoneAtMs INTEGER)")
}
