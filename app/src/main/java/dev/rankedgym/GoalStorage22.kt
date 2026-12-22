package dev.rankedgym

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

fun goalId22() = UUID.randomUUID().toString()
private val key22=Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")
private const val GOAL_LAST_MS22=253402300799999L
private val goalJson22=Json { encodeDefaults=true; explicitNulls=false }

private fun day22(value:String):LocalDate =
    LocalDate.parse(value).also { require(it.year in 1..9999 && it.toString()==value) }

@Serializable
enum class GoalEvidence22 { RECORDED, MANUAL }

/** Baselines are frozen facts, not by-reference links into mutable measurements. The optional
 * source record ID is retained for explanation but is never read to recompute this value. */
@Serializable
data class GoalBaseline22(
    val value:Double,
    val day:String,
    val unit:GoalUnit22,
    val provenance:GoalEvidence22,
    val sourceRecordId:String?=null,
) {
    fun reading():GoalReading22 {
        require((provenance==GoalEvidence22.MANUAL && sourceRecordId==null) ||
            (provenance==GoalEvidence22.RECORDED && sourceRecordId!=null &&
                sourceRecordId.isNotBlank() && sourceRecordId.length<=256 && sourceRecordId.none(Char::isISOControl)))
        return GoalReading22(value,day22(day),unit)
    }
}

@Serializable
data class GoalRevision22(
    val goalId:String=goalId22(),
    val revision:Int=0,
    val metricKey:String,
    val label:String,
    val baseline:GoalBaseline22,
    val direction:GoalDirection22,
    val target:Double,
    val deadline:String?=null,
    val recordedDay:String=LocalDate.now().toString(),
    val createdAtMs:Long=now(),
    val archived:Boolean=false,
) {
    fun arithmetic22()=GoalArithmetic22(baseline.reading(),direction,target,deadline?.let(::day22))

    fun validate(stored:Boolean=false):GoalRevision22 {
        require(key22.matches(goalId))
        require(revision in (if(stored) 1 else 0)..1_000_000)
        require(metricKey.isNotBlank() && metricKey.length<=300 && metricKey.none(Char::isISOControl))
        require(label.isNotBlank() && label.length<=120 && label.none(Char::isISOControl))
        require(createdAtMs in 0..GOAL_LAST_MS22)
        require(day22(recordedDay)>=baseline.reading().date)
        arithmetic22()
        return this
    }
}

@Serializable
data class GoalArchive22(val versions:List<GoalRevision22> = emptyList(),val format:Int=1) {
    fun validate():GoalArchive22 {
        require(format==1 && versions.size<=20_000)
        require(versions.distinctBy { it.goalId to it.revision }.size==versions.size)
        for ((_,history) in versions.groupBy { it.goalId }) {
            val ordered=history.sortedBy { it.revision }
            val first=ordered.first()
            require(ordered.map { it.revision }==(1..ordered.size).toList())
            require(ordered.all { it.validate(true).baseline==first.baseline && it.metricKey==first.metricKey })
            require(ordered.zipWithNext().all { (a,b) ->
                a.recordedDay<=b.recordedDay && a.createdAtMs<=b.createdAtMs
            })
        }
        return this
    }
}

/** Historical views see only revisions already saved by their date, never future edits. */
fun goalsAt22(versions:List<GoalRevision22>,asOf:LocalDate):List<GoalRevision22> =
    versions.asSequence().filter { day22(it.recordedDay)<=asOf }.groupBy { it.goalId }.values
        .mapNotNull { rows -> rows.maxByOrNull { it.revision }?.takeUnless { it.archived } }
        .sortedWith(compareByDescending<GoalRevision22> { it.createdAtMs }.thenBy { it.goalId })

@Entity(primaryKeys=["goalId","revision"])
data class GoalRow22(val goalId:String,val revision:Int,val payload:String) {
    fun record22():GoalRevision22 {
        require(payload.length<=4096)
        val value=goalJson22.decodeFromString<GoalRevision22>(payload).validate(stored=true)
        require(value.goalId==goalId && value.revision==revision)
        return value
    }

    companion object {
        internal fun from(value:GoalRevision22):GoalRow22 {
            val raw=goalJson22.encodeToString(value.validate(stored=true))
            require(raw.length<=4096)
            return GoalRow22(value.goalId,value.revision,raw)
        }
    }
}

fun createGoalStorage22(db:SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS GoalRow22 (goalId TEXT NOT NULL, revision INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(goalId,revision))")
}

object GoalArchiveCodec22 {
    const val MAX_BYTES=32 * 1024 * 1024
    fun encode(value:GoalArchive22):String =
        goalJson22.encodeToString(value.validate()).also { require(it.encodeToByteArray().size<=MAX_BYTES) }
    fun decode(raw:String):GoalArchive22 {
        require(raw.length<=MAX_BYTES && raw.encodeToByteArray().size<=MAX_BYTES)
        return goalJson22.decodeFromString<GoalArchive22>(raw).validate()
    }
}

@Dao
abstract class GoalDao22 {
    @Query("SELECT * FROM GoalRow22 ORDER BY goalId,revision")
    protected abstract fun goalRows22():Flow<List<GoalRow22>>

    @Query("SELECT * FROM GoalRow22 ORDER BY goalId,revision")
    protected abstract suspend fun readGoalRows22():List<GoalRow22>

    @Query("SELECT * FROM GoalRow22 WHERE goalId=:id ORDER BY revision DESC LIMIT 1")
    protected abstract suspend fun lastGoal22(id:String):GoalRow22?

    @Insert protected abstract suspend fun insertGoal22(row:GoalRow22)
    @Query("DELETE FROM GoalRow22") protected abstract suspend fun clearGoals22()

    fun goals22():Flow<List<GoalRevision22>> =
        goalRows22().map { rows -> rows.map(GoalRow22::record22) }

    /** Edit or archive by appending a version. A re-baseline is a separate user-created goal. */
    @Transaction
    open suspend fun saveGoal22(value:GoalRevision22,expectedRevision:Int):GoalRevision22? {
        require(expectedRevision in 0..999_999 && value.revision==expectedRevision)
        val last=lastGoal22(value.goalId)?.record22()
        if((last?.revision ?: 0)!=expectedRevision)return null
        require(last==null || last.baseline==value.baseline && last.metricKey==value.metricKey &&
            last.recordedDay<=value.recordedDay && last.createdAtMs<=value.createdAtMs)
        val next=value.copy(revision=expectedRevision+1).validate(true)
        insertGoal22(GoalRow22.from(next))
        return next
    }

    @Transaction
    open suspend fun snapshotGoals22():GoalArchive22 =
        GoalArchive22(readGoalRows22().map(GoalRow22::record22)).validate()

    @Transaction
    open suspend fun replaceGoals22(value:GoalArchive22) {
        val rows=value.validate().versions.map(GoalRow22::from)
        clearGoals22()
        rows.forEach { insertGoal22(it) }
    }
}
