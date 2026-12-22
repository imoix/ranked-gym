package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase

/** Local delivery receipts only; never restore them as grant or consent. No user text copied. */
@Entity
data class HealthExportRow24(@PrimaryKey val sessionId:String, val clientId:String,val revision:Long,
    val startMs:Long,val endMs:Long,val startOffset:Int,val endOffset:Int,val ack:Boolean){
    fun ticket()=ExerciseTicket24(sessionId,ExerciseWrite24(clientId,revision,startMs,endMs,startOffset,endOffset),ack)
    companion object {fun of(t:ExerciseTicket24)=with(t.payload){HealthExportRow24(t.sessionId,clientId,version,startMs,endMs,startOffset,endOffset,t.ack)}}
}

fun createHealthExerciseExport24(db:SupportSQLiteDatabase){
    db.execSQL("CREATE TABLE IF NOT EXISTS HealthExportRow24 (sessionId TEXT NOT NULL, clientId TEXT NOT NULL, revision INTEGER NOT NULL, startMs INTEGER NOT NULL, endMs INTEGER NOT NULL, startOffset INTEGER NOT NULL, endOffset INTEGER NOT NULL, ack INTEGER NOT NULL, PRIMARY KEY(sessionId))")
}
@Dao
abstract class HealthExerciseExportDao24:ExerciseStore24 {
    @Query("SELECT id FROM Session WHERE ended IS NOT NULL AND deletedAt IS NULL AND (:after IS NULL OR id > :after) ORDER BY id LIMIT :limit")
    abstract override suspend fun idsAfter24(after:String?,limit:Int):List<String>
    @Query("SELECT id, started, ended, deletedAt, diaryZone FROM Session WHERE id=:id")
    protected abstract suspend fun source24(id:String):ExerciseSource24?
    @Query("SELECT * FROM HealthExportRow24 WHERE sessionId=:id")
    abstract suspend fun receipt24(id:String):HealthExportRow24?
    @Upsert protected abstract suspend fun put24(row:HealthExportRow24)
    @Query("UPDATE HealthExportRow24 SET ack=1 WHERE sessionId=:id AND revision=:ver")
    protected abstract suspend fun ackVersion24(id:String,ver:Long):Int
    @Transaction open override suspend fun reserve24(id:String,nowMs:Long):ExerciseTicket24? {
        val prev=receipt24(id)?.ticket()
        val t=ExercisePlan24.reserve(source24(id),prev,nowMs) ?: return null
        if(prev!=t)put24(HealthExportRow24.of(t))
        return t
    }
    override suspend fun acknowledge24(ticket:ExerciseTicket24){ackVersion24(ticket.sessionId,ticket.payload.version)}
}
