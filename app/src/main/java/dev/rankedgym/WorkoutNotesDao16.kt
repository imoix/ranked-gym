package dev.rankedgym

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

enum class FinishResult16 { FINISHED, DISCARDED, ALREADY_CLOSED, NOT_FOUND, INVALID }

@Serializable
@Entity(primaryKeys=["scope","ownerId"])
data class WorkoutNote16(val scope:String,val ownerId:String,val text:String) {
    fun validate() {
        require(scope == "PROGRAM" || scope == "MOVEMENT")
        require(ownerId.isNotBlank() && ownerId.length <= 200 && ownerId.none(Char::isISOControl))
        require(text.isNotBlank() && text.length <= 1000)
    }
}

internal fun createWorkoutJournal16(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE Effort ADD COLUMN link16Json TEXT")
    db.execSQL("ALTER TABLE Effort ADD COLUMN complex16Json TEXT")
    db.execSQL("ALTER TABLE Session ADD COLUMN focus16 INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE Session ADD COLUMN touchLock16 INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE Session ADD COLUMN wellbeing16 INTEGER")
    db.execSQL("CREATE TABLE IF NOT EXISTS WorkoutNote16 (scope TEXT NOT NULL, ownerId TEXT NOT NULL, text TEXT NOT NULL, PRIMARY KEY(scope,ownerId))")
}

abstract class WorkoutNotesDao16 : BodyJournal14() {
    @Query("SELECT * FROM WorkoutNote16 ORDER BY scope,ownerId")
    abstract fun notesFlow16(): Flow<List<WorkoutNote16>>

    @Query("SELECT * FROM WorkoutNote16 ORDER BY scope,ownerId")
    abstract suspend fun readNotes16(): List<WorkoutNote16>

    @Query("SELECT * FROM WorkoutNote16 WHERE scope=:scope AND ownerId=:ownerId")
    abstract suspend fun note16(scope:String,ownerId:String):WorkoutNote16?

    @Upsert protected abstract suspend fun upsertNote16(row:WorkoutNote16)
    @Query("DELETE FROM WorkoutNote16 WHERE scope=:scope AND ownerId=:ownerId")
    abstract suspend fun removeNote16(scope:String,ownerId:String)

    suspend fun saveNote16(row:WorkoutNote16) { row.validate();upsertNote16(row) }
    @Query("DELETE FROM WorkoutNote16") protected abstract suspend fun clearNotes16()

    protected suspend fun replaceNotes16(rows:List<WorkoutNote16>) {
        require(rows.distinctBy { it.scope to it.ownerId }.size == rows.size)
        rows.forEach { it.validate() }
        clearNotes16()
        rows.forEach { upsertNote16(it) }
    }
}
