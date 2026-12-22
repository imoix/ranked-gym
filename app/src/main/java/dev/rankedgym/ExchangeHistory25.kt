package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Never store Android URIs, file names, recipient names, or import payloads. */
@Entity(tableName="exchange_history25")
data class ExchangeHistoryRow25(
    @PrimaryKey val id:String,
    val atMs:Long,
    val scenario:String,
    val action:String,
    val byteCount:Int,
    val retainedText:String?=null,
    val priorId:String?=null,
    val priorRevision:Long?=null,
    val resultId:String?=null,
    val resultRevision:Long?=null,
    val resultGeneration:Long?=null,
)

fun createExchangeHistory25(db:SupportSQLiteDatabase) {
    db.execSQL("""CREATE TABLE IF NOT EXISTS exchange_history25 (
        id TEXT NOT NULL, atMs INTEGER NOT NULL, scenario TEXT NOT NULL, action TEXT NOT NULL,
        byteCount INTEGER NOT NULL, retainedText TEXT, priorId TEXT, priorRevision INTEGER,
        resultId TEXT, resultRevision INTEGER, resultGeneration INTEGER, PRIMARY KEY(id))""")
}

@Dao
abstract class ExchangeHistoryDao25 {
    @Query("SELECT * FROM exchange_history25 ORDER BY rowid DESC")
    abstract fun observe():Flow<List<ExchangeHistoryRow25>>
    @Query("SELECT * FROM exchange_history25 WHERE id=:id")
    abstract suspend fun byId(id:String):ExchangeHistoryRow25?
    @Insert(onConflict=OnConflictStrategy.ABORT)
    protected abstract suspend fun put(row:ExchangeHistoryRow25)
    @Query("DELETE FROM exchange_history25 WHERE id NOT IN (SELECT id FROM exchange_history25 ORDER BY rowid DESC LIMIT 24)")
    protected abstract suspend fun trim()
    @Query("DELETE FROM exchange_history25 WHERE id=:id")
    abstract suspend fun delete(id:String):Int
    @Query("DELETE FROM exchange_history25")
    abstract suspend fun clear():Int
    // Archive files never contain device-local exchange history. Invalidate only undo links
    // to the program workspace being replaced, not explicitly retained local receipts/text.
    @Query("DELETE FROM exchange_history25 WHERE action IN ('PLAN_APPLIED','PLAN_REVERTED')")
    abstract suspend fun clearProgramLinks26():Int
    @Transaction
    open suspend fun append(row:ExchangeHistoryRow25) {
        require(row.retainedText==null || row.retainedText.toByteArray(Charsets.UTF_8).size<=RETAIN_BYTES25)
        put(row)
        trim()
    }
}

const val RETAIN_BYTES25=60_000
const val TRANSFER_BYTES25=120_000
const val MAX_EXPORT_BYTES25=1_000_000
enum class Transfer25 { COPIED, FILE_SAVED, CHOOSER_OPENED, SAVED_PREVIEW }
private val knownScenarios25=setOf("CREATE_PLAN","EDIT_PLAN","WORKOUT_REVIEW","PROGRESS","PLATEAU","SUBSTITUTIONS","RECOVERY","WEAK_AREAS","SUMMARY","FREE_QUESTION","NUTRITION","RECIPES")
internal fun metadataScenario25(scenario:String)= if(scenario in knownScenarios25) scenario else "prompt"
fun previewReceipt25(scenario:String,exact:String,action:Transfer25,retain:Boolean):ExchangeHistoryRow25 {
    val bytes=exact.toByteArray(Charsets.UTF_8).size
    require(exact.isNotEmpty() && bytes<=MAX_EXPORT_BYTES25)
    require(!retain || bytes<=RETAIN_BYTES25)
    return ExchangeHistoryRow25(UUID.randomUUID().toString(),System.currentTimeMillis(),metadataScenario25(scenario),action.name,bytes,if(retain) exact else null)
}

/** Immutable references into the already-local ledger; an AI response never enters this log. */
suspend fun recordPlanExchange25(dao:ExchangeHistoryDao25,before:ProgramWorkspace17?,after:ProgramWorkspace17):Boolean {
    val imported=after.active ?: return false
    val prior=before?.active
    if(prior!=null && after.ledgers[prior.programId]?.versions?.none { it.revision==prior.revision }!=false) return false
    if(prior?.programId==imported.programId && prior.revision==imported.revision) return false
    dao.append(ExchangeHistoryRow25(UUID.randomUUID().toString(),System.currentTimeMillis(),"program","PLAN_APPLIED",0,
        priorId=prior?.programId,priorRevision=prior?.revision,resultId=imported.programId,resultRevision=imported.revision,resultGeneration=after.generation))
    return true
}

internal fun snapshotFor25(workspace:ProgramWorkspace17?,id:String?,rev:Long?):ProgramSnapshot17? =
    if(id==null || rev==null) null else workspace?.ledgers?.get(id)?.versions?.find { it.revision==rev }

/** Restore as a new revision, never by deleting/replacing a ledger. No session row is read or written. */
internal fun canUndo25(workspace:ProgramWorkspace17,row:ExchangeHistoryRow25,activeWorkout:Boolean):Boolean {
    if(activeWorkout || row.action!="PLAN_APPLIED" || workspace.generation!=row.resultGeneration ||
        workspace.activeId!=row.resultId || workspace.active?.revision!=row.resultRevision) return false
    val prior=snapshotFor25(workspace,row.priorId,row.priorRevision) ?: return false
    val ledger=workspace.ledgers.getValue(prior.programId)
    return ledger.versions.size<250 && ledger.current.revision<Long.MAX_VALUE
}
fun programUndoDraft25(workspace:ProgramWorkspace17,row:ExchangeHistoryRow25,activeWorkout:Boolean):ProgramWorkspace17? {
    if(!canUndo25(workspace,row,activeWorkout)) return null
    val prior=snapshotFor25(workspace,row.priorId,row.priorRevision) ?: return null
    val ledger=workspace.ledgers.getValue(prior.programId)
    val restored=ProgramLedger17(ledger.versions + prior.copy(revision=ledger.current.revision+1))
    return workspace.copy(activeId=prior.programId,ledgers=workspace.ledgers+(prior.programId to restored))
}

internal fun undoReceipt25(before:ProgramWorkspace17,after:ProgramWorkspace17)=
    ExchangeHistoryRow25(UUID.randomUUID().toString(),System.currentTimeMillis(),"program","PLAN_REVERTED",0,
        priorId=before.activeId,priorRevision=before.active?.revision,resultId=after.activeId,
        resultRevision=after.active?.revision,resultGeneration=after.generation)
