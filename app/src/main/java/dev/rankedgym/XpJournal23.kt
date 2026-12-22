package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class XpClaimPortable23(val ordinal:Long,val thresholdXp:Long,val confirmedAtMs:Long,val ruleVersion:Int=Xp23.RULE_VERSION) {
    fun domain()=XpPrestigeClaim23(ordinal,thresholdXp,confirmedAtMs,ruleVersion)
    companion object {
        fun from(value:XpPrestigeClaim23)=XpClaimPortable23(value.ordinal,value.thresholdXp,value.confirmedAtMs,value.ruleVersion)
    }
}

/** Active XP awards are replayed from the existing journal; this envelope stores only human claims. */
@Serializable
data class XpArchive23(val legacyPrestige:Int=0,val claims:List<XpClaimPortable23> = emptyList(),val format:Int=1) {
    fun career():XpCareer23 {
        require(format==1)
        return XpCareer23(legacyPrestige,claims.map(XpClaimPortable23::domain))
    }
    companion object {
        fun from(value:XpCareer23)=XpArchive23(value.legacyPrestige,value.claims.map(XpClaimPortable23::from))
    }
}

private val xpPortableJson23=Json { encodeDefaults=true; ignoreUnknownKeys=false }

@Entity
data class XpStateRow23(@PrimaryKey val slot:Int=0,val payload:String) {
    fun archive():XpArchive23 {
        require(slot==0)
        return xpPortableJson23.decodeFromString<XpArchive23>(payload).also {it.career()}
    }
    companion object {
        fun from(archive:XpArchive23):XpStateRow23 {
            archive.career()
            return XpStateRow23(payload=xpPortableJson23.encodeToString(XpArchive23.serializer(),archive))
        }
    }
}

fun createXpJournal23(db:SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS XpStateRow23 (slot INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
}

data class XpJournalSnapshot23(val ledger:XpLedger23,val career:XpCareer23) {
    val progress:XpProgress23 get()=Xp23.progress(ledger,career)
}

@Dao
abstract class XpJournal23 {
    @Query("SELECT * FROM XpStateRow23 WHERE slot = 0")
    protected abstract suspend fun readState23():XpStateRow23?

    @Query("SELECT * FROM XpStateRow23 WHERE slot = 0")
    protected abstract fun stateRows23():Flow<XpStateRow23?>

    @Upsert
    protected abstract suspend fun saveState23(row:XpStateRow23)

    @Query("SELECT id, started AS startedAtMs, ended AS endedAtMs, deletedAt IS NOT NULL AS trashed FROM Session")
    protected abstract suspend fun xpSessions23():List<XpSessionFact23>

    @Query("SELECT id, session AS sessionId, recorded AS recordedAtMs, warmup FROM Effort")
    protected abstract suspend fun xpSets23():List<XpSetFact23>

    /** Legacy prefs are read only before the first authoritative Room row exists. */
    fun careerFlow23(legacyPrestige:Int):Flow<XpCareer23> = stateRows23().map {
        it?.archive()?.career() ?: XpCareer23(legacyPrestige.coerceAtLeast(0))
    }

    @Transaction
    open suspend fun bootstrap23(legacyPrestige:Int):XpCareer23 =
        ensureCareer23(legacyPrestige)

    private suspend fun ensureCareer23(legacyPrestige:Int):XpCareer23 {
        val old=readState23()
        if(old!=null)return old.archive().career()
        val base=XpCareer23(legacyPrestige.coerceAtLeast(0))
        saveState23(XpStateRow23.from(XpArchive23.from(base)))
        return base
    }

    @Transaction
    open suspend fun snapshot23(legacyPrestige:Int): XpJournalSnapshot23 {
        val career=ensureCareer23(legacyPrestige)
        val ledger=Xp23.replay(xpSessions23(),xpSets23())
        return XpJournalSnapshot23(ledger,career)
    }

    /** DAO returns the confirmed canonical fact on retry without awarding again. */
    @Transaction
    open suspend fun claimPrestige23(expectedOrdinal:Long,atMs:Long,legacyPrestige:Int):XpClaimResult23 {
        require(expectedOrdinal > 0 && atMs in 0..Xp23.MAX_TIME)
        val before=ensureCareer23(legacyPrestige)
        // A second tap (even after a later journal edit) returns the same committed decision.
        // No journal replay is necessary for a prior or out-of-order confirmation.
        if(expectedOrdinal<=before.prestige) return XpClaimResult23(
            XpClaimStatus23.ALREADY_CONFIRMED,before,before.claims.firstOrNull {it.ordinal==expectedOrdinal})
        if(expectedOrdinal!=before.prestige+1) return XpClaimResult23(XpClaimStatus23.STALE_ORDINAL,before)
        val result=Xp23.claim(Xp23.replay(xpSessions23(),xpSets23()),before,expectedOrdinal,atMs)
        if(result.status==XpClaimStatus23.AWARDED) saveState23(XpStateRow23.from(XpArchive23.from(result.career)))
        return result
    }

    @Transaction
    open suspend fun exportPortable23(legacyPrestige:Int):XpArchive23 =
        XpArchive23.from(ensureCareer23(legacyPrestige))

    /** Invoked inside the existing archive restore transaction, after preview and full validation. */
    @Transaction
    open suspend fun replacePortable23(value:XpArchive23?,legacyPrestige:Int) {
        val next=value ?: XpArchive23(legacyPrestige.coerceAtLeast(0))
        saveState23(XpStateRow23.from(next))
    }
}

/** Read-only UI/chart adapter, no work is written by observing it. */
fun State.xpLedger23():XpLedger23 = Xp23.replay(
    sessions.map { XpSessionFact23(it.id,it.started,it.ended,it.deletedAt!=null) },
    sets.map { XpSetFact23(it.id,it.session,it.recorded,it.warmup) },
)
