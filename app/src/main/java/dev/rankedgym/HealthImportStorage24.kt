package dev.rankedgym

import androidx.room.*
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.util.UUID

// Provider cache, never a manual record or an archive payload. Permissions are checked separately.
@Entity
data class HealthLink24(@PrimaryKey val kind:String, val enabled:Boolean, val epoch:String,
    val batch:String, val token:String?, val revision:Long, val status:String,
    val lastSuccessMs:Long?, val lastAttemptMs:Long?)
data class HealthStatus24(val kind:String,val enabled:Boolean,val status:String,val lastSuccessMs:Long?,val lastAttemptMs:Long?)

@Entity(primaryKeys=["kind","batch","id"])
data class HealthRow24(val kind:String,val batch:String,val id:String,val origin:String,val startMs:Long,
    val endMs:Long?,val startOff:Int?,val endOff:Int?,val value:Double?,
    val modifiedSec:Long,val modifiedNano:Int,val detail:String,val deleted:Boolean,val historicalUnverified:Boolean=false)
@Entity(primaryKeys=["kind","day","zone"])
data class HealthDay24(val kind:String,val day:String,val zone:String,val value:Double?,val origins:String,
    val observedAtMs:Long?,val refreshedAtMs:Long,val estimatedZone:Boolean)
internal class HealthScopeChanged24:IllegalStateException("health scope changed")

fun createHealthImport24(db:SupportSQLiteDatabase){
    db.execSQL("CREATE TABLE IF NOT EXISTS HealthLink24 (kind TEXT NOT NULL PRIMARY KEY,enabled INTEGER NOT NULL,epoch TEXT NOT NULL,batch TEXT NOT NULL,token TEXT,revision INTEGER NOT NULL,status TEXT NOT NULL,lastSuccessMs INTEGER,lastAttemptMs INTEGER)")
    db.execSQL("CREATE TABLE IF NOT EXISTS HealthRow24 (kind TEXT NOT NULL,batch TEXT NOT NULL,id TEXT NOT NULL,origin TEXT NOT NULL,startMs INTEGER NOT NULL,endMs INTEGER,startOff INTEGER,endOff INTEGER,value REAL,modifiedSec INTEGER NOT NULL,modifiedNano INTEGER NOT NULL,detail TEXT NOT NULL,deleted INTEGER NOT NULL,historicalUnverified INTEGER NOT NULL,PRIMARY KEY(kind,batch,id))")
    db.execSQL("CREATE TABLE IF NOT EXISTS HealthDay24 (kind TEXT NOT NULL,day TEXT NOT NULL,zone TEXT NOT NULL,value REAL,origins TEXT NOT NULL,observedAtMs INTEGER,refreshedAtMs INTEGER NOT NULL,estimatedZone INTEGER NOT NULL,PRIMARY KEY(kind,day,zone))")
}

@Dao
abstract class HealthImportDao24 {
    @Query("SELECT kind,enabled,status,lastSuccessMs,lastAttemptMs FROM HealthLink24 ORDER BY kind") abstract fun status24():Flow<List<HealthStatus24>>
    @Query("SELECT * FROM HealthLink24 WHERE kind=:kind") abstract suspend fun link24(kind:String): HealthLink24?
    @Query("SELECT r.* FROM HealthRow24 r JOIN HealthLink24 l ON l.kind=r.kind AND l.batch=r.batch WHERE r.kind=:kind AND l.enabled=1 AND r.deleted=0 ORDER BY r.startMs DESC,r.id LIMIT :limit")
    abstract fun recentFacts24(kind:String,limit:Int):Flow<List<HealthRow24>>
    @Query("SELECT r.* FROM HealthRow24 r JOIN HealthLink24 l ON l.kind=r.kind AND l.batch=r.batch WHERE r.kind=:kind AND l.enabled=1 AND r.deleted=0 AND r.historicalUnverified=0 AND r.endMs>=:low AND r.endMs<:high ORDER BY r.startMs,r.id")
    abstract suspend fun intervals24(kind:String,low:Long,high:Long):List<HealthRow24>
    @Query("SELECT d.* FROM HealthDay24 d JOIN HealthLink24 l ON l.kind=d.kind WHERE d.kind=:kind AND d.day=:day AND d.zone=:zone AND l.enabled=1 AND l.status='OK'") abstract fun observeDay24(kind:String,day:String,zone:String):Flow<HealthDay24?>
    @Query("SELECT d.* FROM HealthDay24 d JOIN HealthLink24 l ON l.kind=d.kind WHERE d.kind=:kind AND d.day=:day AND d.zone=:zone AND l.enabled=1 AND l.status='OK'") abstract suspend fun day24(kind:String,day:String,zone:String):HealthDay24?
    @Upsert protected abstract suspend fun putLink(row:HealthLink24)
    @Upsert protected abstract suspend fun putRows(rows:List<HealthRow24>)
    @Upsert protected abstract suspend fun putDay(row:HealthDay24)
    @Query("SELECT * FROM HealthRow24 WHERE kind=:kind AND batch=:batch AND id=:id") protected abstract suspend fun existing(kind:String,batch:String,id:String):HealthRow24?
    @Query("DELETE FROM HealthRow24 WHERE kind=:kind AND batch!=:keep") protected abstract suspend fun removeOther(kind:String,keep:String)
    @Query("DELETE FROM HealthRow24 WHERE kind=:kind") protected abstract suspend fun removeRows(kind:String)
    @Query("DELETE FROM HealthDay24 WHERE kind=:kind") protected abstract suspend fun removeDays(kind:String)
    @Query("DELETE FROM HealthRow24") protected abstract suspend fun clearRows()
    @Query("DELETE FROM HealthDay24") protected abstract suspend fun clearDays()
    @Query("DELETE FROM HealthLink24") protected abstract suspend fun clearLinks()

    // A successful rescan is authoritative only for its own time window. Older records are
    // retained as unverified historical facts, never used in a new recovery/day aggregate.
    @Query("INSERT OR IGNORE INTO HealthRow24(kind,batch,id,origin,startMs,endMs,startOff,endOff,value,modifiedSec,modifiedNano,detail,deleted,historicalUnverified) SELECT kind,:toBatch,id,origin,startMs,endMs,startOff,endOff,value,modifiedSec,modifiedNano,detail,deleted,1 FROM HealthRow24 WHERE kind=:kind AND batch=:fromBatch AND deleted=0 AND (startMs<:startMs OR COALESCE(endMs,startMs)>=:endMs)")
    protected abstract suspend fun preserveOutside24(kind:String,fromBatch:String,toBatch:String,startMs:Long,endMs:Long)
    @Transaction open suspend fun setLinked24(kind:HealthKind24,enabled:Boolean){
        require(kind.readPermission!=null)
        val k=kind.name
        val old=link24(k)
        if(old?.enabled==enabled)return
        removeDays(k);removeRows(k)
        putLink(HealthLink24(k,enabled,UUID.randomUUID().toString(),"",null,0,
            if(enabled)"READY" else "DISCONNECTED",null,null))
    }

    @Transaction open suspend fun forgetAll24(){ clearRows();clearDays();clearLinks() }

    private suspend fun current(old:HealthLink24): HealthLink24 {
        val now=link24(old.kind)
        if(now==null || !now.enabled || now.epoch!=old.epoch || now.revision!=old.revision ||
            now.batch!=old.batch || now.token!=old.token) throw HealthScopeChanged24()
        return now
    }
    @Transaction open suspend fun fail24(old:HealthLink24,why:String,time:Long){
        val now=link24(old.kind) ?: return
        if(now.epoch!=old.epoch || !now.enabled || now.revision!=old.revision)return
        if(why=="PERMISSION"){
            removeRows(now.kind);removeDays(now.kind)
            putLink(HealthLink24(now.kind,false,UUID.randomUUID().toString(),"",null,0,why,null,time))
        } else putLink(now.copy(status=why,lastAttemptMs=time))
    }
    @Transaction open suspend fun prepare24(old:HealthLink24){current(old);removeOther(old.kind,old.batch)}
    @Transaction open suspend fun stage24(old:HealthLink24,batch:String,rows:List<HealthRow24>){
        current(old);require(batch.isNotEmpty() && batch!=old.batch && rows.all{it.kind==old.kind && it.batch==batch})
        merge24(rows)
    }
    @Transaction open suspend fun commitSnapshot24(old:HealthLink24,batch:String,token:String,at:Long,startMs:Long,endMs:Long):HealthLink24{
        val now=current(old);require(batch.isNotEmpty() && batch!=old.batch && token.isNotEmpty())
        val next=now.copy(batch=batch,token=token,revision=Math.addExact(now.revision,1),status="SYNCING",
            lastAttemptMs=at)
        preserveOutside24(old.kind,old.batch,batch,startMs,endMs);putLink(next);removeOther(old.kind,batch);removeDays(old.kind);return next
    }
    private suspend fun merge24(rows:List<HealthRow24>){
        val newest=LinkedHashMap<String,HealthRow24>()
        for(r in rows){
            val p=newest[r.id] ?: existing(r.kind,r.batch,r.id)
            require(p==null || p.deleted || r.deleted || p.origin==r.origin){"origin conflict in provider ID"}
            val order=if(p==null)1 else compareValuesBy(r,p,{it.modifiedSec},{it.modifiedNano},{it.deleted})
            if(order>=0)newest[r.id]=r
        }
        if(newest.isNotEmpty()) putRows(newest.values.toList())
    }
    @Transaction open suspend fun commitChanges24(old:HealthLink24,rows:List<HealthRow24>,token:String,more:Boolean,at:Long):HealthLink24{
        val now=current(old)
        require(now.batch.isNotEmpty() && token.isNotEmpty() && rows.all{it.kind==now.kind && it.batch==now.batch})
        merge24(rows)
        if(rows.isNotEmpty())removeDays(now.kind)
        val next=now.copy(token=token,revision=Math.addExact(now.revision,1),status=if(more)"SYNCING" else "OK",
            lastSuccessMs=if(more)now.lastSuccessMs else at,lastAttemptMs=at)
        putLink(next);return next
    }
    @Transaction open suspend fun saveDay24(old:HealthLink24,row:HealthDay24){
        current(old);require(row.kind==old.kind);putDay(row)
    }
}
