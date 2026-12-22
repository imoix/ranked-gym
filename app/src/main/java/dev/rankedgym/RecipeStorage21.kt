package dev.rankedgym

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

internal val recipeJson21=Json { encodeDefaults=true; explicitNulls=false }

@Entity(primaryKeys=["recipeId","version"])
data class RecipeRow21(
    val recipeId:String,
    val version:Int,
    val payload:String,
) {
    fun revision():RecipeVersion21 {
        require(payload.length<=500_000)
        val read=recipeJson21.decodeFromString<RecipeVersion21>(payload).validated(requireStored=true)
        require(read.recipeId==recipeId && read.version==version)
        return read
    }

    companion object {
        internal fun from(value:RecipeVersion21):RecipeRow21 {
            val stable=value.copy(ingredients=value.ingredients.toList()).validated(requireStored=true)
            val payload=recipeJson21.encodeToString(stable)
            require(payload.encodeToByteArray().size<=500_000)
            return RecipeRow21(stable.recipeId,stable.version,payload)
        }
    }
}

fun createRecipeStorage21(db:SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS RecipeRow21 (recipeId TEXT NOT NULL, version INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(recipeId,version))")
}

object RecipeArchiveCodec21 {
    private const val LIMIT=48 * 1024 * 1024
    fun encode(value:RecipeArchive21):String =
        recipeJson21.encodeToString(value.validate()).also { require(it.encodeToByteArray().size<=LIMIT) }
    fun decode(raw:String):RecipeArchive21 {
        require(raw.length<=LIMIT && raw.encodeToByteArray().size<=LIMIT)
        return recipeJson21.decodeFromString<RecipeArchive21>(raw).validate()
    }
}

@Dao
abstract class RecipeDao21 {
    @Query("SELECT * FROM RecipeRow21 ORDER BY recipeId,version")
    protected abstract fun recipeRows21():Flow<List<RecipeRow21>>
    @Query("SELECT * FROM RecipeRow21 ORDER BY recipeId,version")
    protected abstract suspend fun readRows21():List<RecipeRow21>
    @Query("SELECT * FROM RecipeRow21 WHERE recipeId=:id ORDER BY version DESC LIMIT 1")
    protected abstract suspend fun lastRecipe21(id:String):RecipeRow21?
    @Query("SELECT * FROM RecipeRow21 WHERE recipeId=:id AND version=:version")
    protected abstract suspend fun readExact21(id:String,version:Int):RecipeRow21?
    @Insert protected abstract suspend fun insertRecipe21(row:RecipeRow21)
    @Query("DELETE FROM RecipeRow21") protected abstract suspend fun clearRecipes21()

    fun recipes21():Flow<List<RecipeVersion21>> = recipeRows21().map { rows -> rows.map(RecipeRow21::revision) }
    suspend fun immutableVersion21(id:String,version:Int):RecipeVersion21? = readExact21(id,version)?.revision()

    /** Always append. An obsolete editor cannot silently replace a newer immutable version. */
    @Transaction
    open suspend fun saveRevision21(draft:RecipeVersion21,expectedVersion:Int):RecipeVersion21? {
        require(expectedVersion in 0..999_999 && draft.version==expectedVersion)
        val last=lastRecipe21(draft.recipeId)?.revision()
        if((last?.version ?: 0)!=expectedVersion)return null
        require(draft.copiedFrom==last?.copiedFrom)
        val next=draft.copy(version=expectedVersion+1,ingredients=draft.ingredients.toList()).validated(true)
        insertRecipe21(RecipeRow21.from(next))
        return next
    }

    @Transaction
    open suspend fun copyRecipe21(recipeId:String,version:Int,newId:String,newTitle:String,
        atMs:Long=now()):RecipeVersion21? {
        val origin=RecipeOrigin21(recipeId,version).also { it.validate() }
        val source=readExact21(recipeId,version)?.revision() ?: return null
        val prior=lastRecipe21(newId)?.revision()
        if(prior!=null) return prior.takeIf { it.copiedFrom==origin && it.version==1 && it.title==newTitle }
        val copy=source.copy(recipeId=newId,version=1,title=newTitle,ingredients=source.ingredients.toList(),
            writtenAtMs=atMs,copiedFrom=origin).validated(true)
        insertRecipe21(RecipeRow21.from(copy))
        return copy
    }

    @Transaction
    open suspend fun snapshotRecipes21():RecipeArchive21 =
        RecipeArchive21(readRows21().map(RecipeRow21::revision)).validate()

    @Transaction
    open suspend fun replaceRecipes21(archive:RecipeArchive21) {
        val rows=archive.validate().versions.map(RecipeRow21::from)
        clearRecipes21()
        rows.forEach { insertRecipe21(it) }
    }
}
