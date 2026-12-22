package dev.rankedgym

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.time.Instant

/** Presentation facts are not scores, and do not feed XP, RP, or workout calculations. */
@Serializable
@Entity
data class RankPromotionRow23(
    @PrimaryKey val eventKey:String, val sessionId:String, val muscleId:String,
    val beforeRp:Int, val afterRp:Int, val finishedAt:Long, val seen:Boolean=false,
    val formula:Int=RANK_FORMULA_VERSION
) {
    fun checked():RankPromotionRow23 {
        require(sessionId.isNotBlank() && sessionId.length<=256 && muscleId in Muscle.entries.map{it.name})
        require(beforeRp in 0..2099 && afterRp in 0..2099 && beforeRp/300<afterRp/300)
        require(formula in 1..1000 && finishedAt in 0..253402300799999L)
        require(eventKey==promotionKey23(sessionId,muscleId,afterRp,formula))
        return this
    }
}

internal fun promotionKey23(session:String,muscle:String,after:Int,formula:Int)=
    "p:$formula:"+session.length+":"+session+":"+muscle+":"+(after/300)

fun checkedPromotions23(rows:List<RankPromotionRow23>?):List<RankPromotionRow23> {
    val entries=rows.orEmpty()
    require(entries.map{it.eventKey}.distinct().size==entries.size)
    return entries.onEach { it.checked() }
}

/** First rating isn't a promotion. Every group with a tier increase gets its own
 * persisted event, not just the muscle with the largest gain. Multiple tiers
 * jumped by ONE group in one workout are shown together with actual before/after. */
internal fun detectPromotions23(session:String,ended:Long,before:Map<Muscle,Int>,after:Map<Muscle,Int>):List<RankPromotionRow23> =
    Muscle.entries.mapNotNull { m->
        val a=before[m] ?: return@mapNotNull null
        val b=after[m] ?: return@mapNotNull null
        if(a !in 0..2099 || b !in 0..2099 || b/300<=a/300) null
        else RankPromotionRow23(promotionKey23(session,m.name,b,RANK_FORMULA_VERSION),session,m.name,a,b,ended).checked()
    }

fun createRankPromotions23(db:SupportSQLiteDatabase) = db.execSQL(
    "CREATE TABLE IF NOT EXISTS RankPromotionRow23 (eventKey TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, muscleId TEXT NOT NULL, beforeRp INTEGER NOT NULL, afterRp INTEGER NOT NULL, finishedAt INTEGER NOT NULL, seen INTEGER NOT NULL, formula INTEGER NOT NULL)"
)

@Dao
abstract class RankPromotionDao23 {
    @Insert(onConflict=OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertPromotions23(rows:List<RankPromotionRow23>)
    @Query("SELECT * FROM RankPromotionRow23 WHERE seen=0 ORDER BY finishedAt,eventKey LIMIT 1")
    abstract fun firstPending23():Flow<RankPromotionRow23?>
    @Query("SELECT * FROM RankPromotionRow23 ORDER BY finishedAt,eventKey")
    abstract suspend fun export23():List<RankPromotionRow23>
    @Query("UPDATE RankPromotionRow23 SET seen=1 WHERE eventKey=:key AND finishedAt=:stamp AND seen=0")
    abstract suspend fun acknowledge23(key:String,stamp:Long)
    @Query("DELETE FROM RankPromotionRow23")
    protected abstract suspend fun clearPromotions23()

    @Transaction
    open suspend fun replace23(inputs:List<RankPromotionRow23>?) {
        val rows=checkedPromotions23(inputs)
        val seen=export23().filter { it.seen }.associate {it.eventKey to it.finishedAt}
        clearPromotions23()
        if(rows.isNotEmpty())insertPromotions23(rows.map { if(seen[it.eventKey]==it.finishedAt) it.copy(seen=true) else it })
    }

    /** Same DB transaction as a new confirmed finish/import. No screen-history observer:
     * restoring a DB, opening old dates, or changing score policy does not issue events. */
    open suspend fun captureFinished23(journal:Journal,id:String) {
        val state=State(journal.readSessions(),journal.readSets(),emptyList(),journal.readRankPauses(),journal.readRankFloors(),
            journal.readRankOptions()?:RankOptionsRecord(),journal.readRankCalibration(),journal.readRankObservations())
        val events=rankPromotionsForState23(state,id)
        if(events.isNotEmpty())insertPromotions23(events)
    }
}

internal fun rankPromotionsForState23(all:State,id:String):List<RankPromotionRow23> {
    val finished=all.sessions.firstOrNull { it.id==id && it.deletedAt==null && it.ended!=null } ?: return emptyList()
    val stamp=finished.ended ?: return emptyList()
    val eligible=all.sessions.filter { other->
        val end=other.ended
        end!=null && other.deletedAt==null && (end<stamp || end==stamp && other.id<=id)
    }
    val work=all.copy(sessions=eligible).rankWork()
    if(work.none {it.sessionId==id})return emptyList()
    val day=Instant.ofEpochMilli(finished.started).atZone(finished.rankDiaryZone(all.sets.filter{it.session==id})).toLocalDate()
    val policy=all.rankPolicy13()
    val before=Ranks.calculate(work.filterNot{it.sessionId==id},day,policy).groups.mapValues{it.value.rp}
    val after=Ranks.calculate(work,day,policy).groups.mapValues{it.value.rp}
    return detectPromotions23(id,stamp,before,after)
}