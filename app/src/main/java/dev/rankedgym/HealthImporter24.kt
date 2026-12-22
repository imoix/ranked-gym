package dev.rankedgym

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.util.UUID

data class HealthSyncResult24(val kind:HealthKind24,val status:String,val pages:Int=0,val rows:Int=0)
private object HealthSyncLocks24 { val byKind=HealthKind24.entries.associateWith { Mutex() } }
internal data class SleepSpan24(val start:Instant,val end:Instant)
internal fun sleepSpans24(items:List<HealthRow24>,day:LocalDate,zone:ZoneId):Pair<List<SleepSpan24>,Boolean> {
    var uncertain=false
    val spans=items.mapNotNull { r ->
        val e=r.endMs?.let(Instant::ofEpochMilli) ?: return@mapNotNull null
        val selected=r.endOff?.let { e.atOffset(ZoneOffset.ofTotalSeconds(it)).toLocalDate() } ?: e.atZone(zone).toLocalDate()
        if(selected!=day || r.startMs>=r.endMs || r.deleted)return@mapNotNull null
        if(r.endOff==null)uncertain=true
        SleepSpan24(Instant.ofEpochMilli(r.startMs),e)
    }.sortedBy { it.start }
    val merged=ArrayList<SleepSpan24>()
    for(span in spans){
        val previous=merged.lastOrNull()
        if(previous==null || span.start>previous.end)merged+=span
        else if(span.end>previous.end)merged[merged.lastIndex]=SleepSpan24(previous.start,span.end)
    }
    return merged to uncertain
}
internal fun healthRow24(f:HealthFact24,batch:String):HealthRow24{
    require(f.id.isNotBlank() && f.id.length<=512 && f.origin.isNotBlank() && f.origin.length<=512 && f.origin.none(Char::isISOControl))
    require(f.end==null || f.end>=f.start);require(f.value==null || f.value.isFinite())
    val detail=JSONObject().apply {
        put("start",f.start.toString());f.end?.let{put("end",it.toString())}
        if(f.samples.isNotEmpty()) put("samples",JSONArray().apply{f.samples.forEach { s ->
            require(s.value.isFinite());put(JSONArray().put(s.time.toString()).put(s.value))
        }})
        if(f.stages.isNotEmpty()) put("stages",JSONArray().apply{f.stages.forEach { s ->
            require(s.end>=s.start);put(JSONArray().put(s.start.toString()).put(s.end.toString()).put(s.type))
        }})
    }.toString()
    // SQLite cursor windows have hard per-row limits. Reject oversized objects explicitly; never truncate samples.
    require(detail.toByteArray(Charsets.UTF_8).size<=1024*1024){"provider row too large"}
    return HealthRow24(f.kind.name,batch,f.id,f.origin,f.start.toEpochMilli(),f.end?.toEpochMilli(),f.startOffset?.totalSeconds,
        f.endOffset?.totalSeconds,f.value,f.modified.epochSecond,f.modified.nano,detail,false)
}

class HealthImport24(private val provider:HealthProvider24,private val dao:HealthImportDao24,private val clock:Clock=Clock.systemUTC()){
    private fun requireAccess(kind:HealthKind24){
        when(provider.availability()){HealthAvailability24.MISSING->throw ImportFailure24("UNAVAILABLE");HealthAvailability24.UNSUPPORTED->throw ImportFailure24("UNSUPPORTED");HealthAvailability24.AVAILABLE->Unit}
        val p=kind.readPermission ?: throw ImportFailure24("UNSUPPORTED")
        if(p !in provider.grants())throw ImportFailure24("PERMISSION")
    }
    private fun error(e:Exception)=when(e){
        is HealthProviderException24 -> e.failure.name
        is ImportFailure24 -> e.reason
        is SecurityException -> "PERMISSION"
        is IllegalArgumentException -> "INVALID"
        is HealthScopeChanged24 -> "SCOPE_CHANGED"
        else -> "TRANSIENT"
    }
    private class ImportFailure24(val reason:String):Exception()
    // Finite local cache: the 28-day initial scan stays inside the standard permission window.
    // A never-completed rescan cannot replace the last successful generation.
    suspend fun sync(kind:HealthKind24):HealthSyncResult24=HealthSyncLocks24.byKind.getValue(kind).withLock{
        var state=dao.link24(kind.name)?.takeIf { it.enabled } ?: return@withLock HealthSyncResult24(kind,"DISCONNECTED")
        var pages=0;var rows=0
        try {
            requireAccess(kind)
            suspend fun snapshot(){
                val now=clock.instant()
                val start=now.minus(Duration.ofDays(28))
                val batch=UUID.randomUUID().toString()
                val fence=provider.token(kind)
                require(fence.isNotEmpty())
                dao.prepare24(state)
                val seen=HashSet<Long>()
                var cursor:Long?=null
                do {
                    requireAccess(kind)
                    val page=provider.page(kind,start,now,cursor)
                    require(page.facts.all {it.kind==kind})
                    val filtered=page.facts.asSequence().filter{it.origin!=provider.localOrigin}
                        .map{healthRow24(it,batch)}.toList()
                    requireAccess(kind)
                    dao.stage24(state,batch,filtered)
                    pages++;rows+=filtered.size
                    cursor=page.nextPageToken
                    if(cursor!=null && !seen.add(cursor))throw ImportFailure24("INVALID")
                } while(cursor!=null)
                requireAccess(kind)
                state=dao.commitSnapshot24(state,batch,fence,clock.millis(),start.toEpochMilli(),now.toEpochMilli())
            }
            if(state.token==null || state.batch.isEmpty())snapshot()
            var recovered=false
            val visited=HashSet<String>()
            while(true){
                requireAccess(kind)
                val token=checkNotNull(state.token)
                if(!visited.add(token))throw ImportFailure24("INVALID")
                val changes=try{provider.changes(kind,token)} catch(e:HealthProviderException24){
                    if(e.failure.name=="TOKEN_EXPIRED" && !recovered){
                        recovered=true;snapshot();visited.clear();continue
                    }
                    throw e
                }
                require(changes.nextToken.isNotEmpty() && (!changes.hasMore || changes.nextToken!=token))
                require(changes.upserts.all {it.kind==kind})
                val writes=changes.upserts.asSequence().filter { it.origin!=provider.localOrigin }.map { healthRow24(it,state.batch) }.toMutableList()
                for(d in changes.deletions){
                    require(d.id.isNotBlank() && d.id.length<=512)
                    writes+=HealthRow24(kind.name,state.batch,d.id,"",0,null,null,null,null,d.modified.epochSecond,
                        d.modified.nano,"",true)
                }
                requireAccess(kind)
                state=dao.commitChanges24(state,writes,changes.nextToken,changes.hasMore,clock.millis())
                pages++;rows+=writes.size
                if(!changes.hasMore)break
            }
            HealthSyncResult24(kind,"OK",pages,rows)
        } catch(c:CancellationException){throw c}
        catch(e:Exception){val why=error(e);dao.fail24(state,why,clock.millis());HealthSyncResult24(kind,why,pages,rows)}
    }

    // Step totals use provider de-duplication by source priority. Sleep is attributed to the local wake
    // day and aggregated over disjoint unions: overlapping source intervals are not added twice.
    suspend fun refreshDay(kind:HealthKind24,day:LocalDate,zone:ZoneId):HealthDay24?=HealthSyncLocks24.byKind.getValue(kind).withLock {
        if(kind!=HealthKind24.STEPS && kind!=HealthKind24.SLEEP)return@withLock null
        // No extended-history permission is requested. Do not misclassify an out-of-window
        // date selected in the UI as revocation of today's actual type grant.
        val reference=clock.instant().atZone(zone).toLocalDate()
        if(day>reference || day<reference.minusDays(27))return@withLock null
        val state=dao.link24(kind.name)?.takeIf{it.enabled && it.token!=null && it.status=="OK"} ?: return@withLock null
        try{
            requireAccess(kind)
            val start=day.atStartOfDay(zone).toInstant()
            val end=day.plusDays(1).atStartOfDay(zone).toInstant()
            val origins=sortedSetOf<String>()
            var uncertain=false
            var observation:Long?=null
            val periods=if(kind==HealthKind24.STEPS) listOf(SleepSpan24(start,end)) else {
                val low=day.atStartOfDay().toInstant(ZoneOffset.MAX)
                val high=day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.MIN)
                val pairs=sleepSpans24(dao.intervals24(kind.name,low.toEpochMilli(),high.toEpochMilli()),day,zone)
                uncertain=pairs.second
                observation=pairs.first.lastOrNull()?.end?.toEpochMilli()
                pairs.first
            }
            var value=0.0
            var complete=periods.isNotEmpty()
            for(p in periods){
                requireAccess(kind)
                val total=provider.totals(kind,p.start,p.end)
                val v=total.value
                // A provider cannot be asked to subtract an untrusted or missing origin from a sum.
                if(v==null || !v.isFinite() || v<0 || total.origins.isEmpty() || provider.localOrigin in total.origins){
                    complete=false;break
                }
                require(total.origins.none{it.isBlank() || it.any(Char::isISOControl)})
                value+=v;require(value.isFinite());origins+=total.origins
            }
            requireAccess(kind)
            val row=HealthDay24(kind.name,day.toString(),zone.id,value.takeIf{complete},
                if(complete)origins.joinToString("\n") else "",observation,clock.millis(),uncertain)
            dao.saveDay24(state,row)
            row
        } catch(c:CancellationException){throw c}
        catch(e:Exception){dao.fail24(state,error(e),clock.millis());null}
    }
}
