package dev.rankedgym

import java.time.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HealthImporter24Test {
    private val date=Instant.parse("2026-10-22T12:00:00Z")
    private val now=Clock.fixed(date,ZoneOffset.UTC)
    private val kind=HealthKind24.WEIGHT
    private fun f(id:String,value:Double,ms:Long=0,origin:String="demo.band",start:Instant=date.minusSeconds(3600))=
        HealthFact24(kind,id,origin,start,null,ZoneOffset.ofHours(2),null,value,modified=date.plusMillis(ms))
    private class Store:HealthImportDao24(){
        val links=mutableMapOf<String,HealthLink24>()
        val rows=mutableMapOf<Triple<String,String,String>,HealthRow24>()
        val days=mutableMapOf<Triple<String,String,String>,HealthDay24>()
        override fun status24():Flow<List<HealthStatus24>> = flowOf(emptyList())
        override suspend fun link24(kind:String)=links[kind]
        fun live(k:String)=rows.values.filter{it.kind==k && it.batch==links[k]?.batch && !it.deleted}
        override fun recentFacts24(kind:String,limit:Int)=flowOf(live(kind).take(limit))
        override suspend fun intervals24(kind:String,low:Long,high:Long)=live(kind).filter{
            !it.historicalUnverified && it.endMs!=null && it.endMs>=low && it.endMs<high}
        override fun observeDay24(kind:String,day:String,zone:String)=flowOf(days[Triple(kind,day,zone)])
        override suspend fun day24(kind:String,day:String,zone:String)=days[Triple(kind,day,zone)]
        override suspend fun putLink(row:HealthLink24){links[row.kind]=row}
        override suspend fun putRows(rows:List<HealthRow24>){rows.forEach{this.rows[Triple(it.kind,it.batch,it.id)]=it}}
        override suspend fun putDay(row:HealthDay24){days[Triple(row.kind,row.day,row.zone)]=row}
        override suspend fun existing(kind:String,batch:String,id:String)=rows[Triple(kind,batch,id)]
        override suspend fun removeOther(kind:String,keep:String){rows.entries.removeAll{it.value.kind==kind && it.value.batch!=keep}}
        override suspend fun removeRows(kind:String){rows.entries.removeAll{it.value.kind==kind}}
        override suspend fun removeDays(kind:String){days.entries.removeAll{it.value.kind==kind}}
        override suspend fun clearRows()=rows.clear()
        override suspend fun clearDays()=days.clear()
        override suspend fun clearLinks()=links.clear()
        override suspend fun preserveOutside24(kind:String,fromBatch:String,toBatch:String,startMs:Long,endMs:Long){
            rows.values.filter{it.kind==kind && it.batch==fromBatch && !it.deleted && (it.startMs<startMs || (it.endMs ?: it.startMs)>=endMs)}.toList().forEach{
                rows.putIfAbsent(Triple(kind,toBatch,it.id),it.copy(batch=toBatch,historicalUnverified=true))
            }
        }
    }
    private class Provider:HealthProvider24{
        override val localOrigin="dev.rankedgym"
        var allowed=HealthKind24.entries.mapNotNull{it.readPermission}.toSet()
        var available=HealthAvailability24.AVAILABLE
        var reads=0;var tokenN=0
        var sourcePages:suspend (HealthKind24,Long?)->HealthPage24={_,_->HealthPage24(emptyList(),null)}
        var delta:suspend (HealthKind24,String)->HealthChanges24={_,token->HealthChanges24(emptyList(),emptyList(),token,false)}
        var total:suspend (HealthKind24,Instant,Instant)->HealthTotal24={_,_,_->HealthTotal24(null,emptySet())}
        override fun availability()=available
        override fun grants()=allowed
        override suspend fun token(kind:HealthKind24)="s"+(++tokenN)
        override suspend fun page(kind:HealthKind24,start:Instant,end:Instant,pageToken:Long?):HealthPage24 {reads++;return sourcePages(kind,pageToken)}
        override suspend fun changes(kind:HealthKind24,token:String)=delta(kind,token)
        override suspend fun totals(kind:HealthKind24,start:Instant,end:Instant)=total(kind,start,end)
    }
    @Test fun missingOptInPartialGrantsAndRevocationNeverCommitInFlightRead()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now)
        assertEquals("DISCONNECTED",sync.sync(kind).status);assertEquals(0,p.reads)
        d.setLinked24(kind,true);d.setLinked24(HealthKind24.STEPS,true)
        p.allowed=setOf(kind.readPermission!!)
        p.sourcePages={_,_->p.allowed=emptySet();HealthPage24(listOf(f("a",60.0)),null)}
        assertEquals("PERMISSION",sync.sync(kind).status);assertFalse(d.link24(kind.name)!!.enabled)
        assertTrue(d.rows.isEmpty());assertTrue(d.link24("STEPS")!!.enabled);assertNull(d.link24(kind.name)!!.token)
    }
    @Test fun revisionsTombstonesReplayAndSelfOrigin()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);d.setLinked24(kind,true)
        p.sourcePages={_,n->if(n==null)HealthPage24(listOf(f("a",60.0),f("self",20.0,0,p.localOrigin)),1L) else HealthPage24(listOf(f("b",1.0)),null)}
        var seq=0
        p.delta={_,_->when(seq++){
            0->HealthChanges24(listOf(f("a",61.0,10)),listOf(HealthDeletion24("b",date.plusMillis(30))),"delta2",true)
            else->HealthChanges24(listOf(f("a",59.0,0),f("b",1.1,11)), emptyList(),"finished",false)
        }}
        assertEquals("OK",sync.sync(kind).status);assertEquals("OK",sync.sync(kind).status)
        assertEquals("finished",d.link24(kind.name)!!.token);assertEquals(listOf("a"),d.live(kind.name).map{it.id})
        assertEquals(61.0,d.live(kind.name).single().value!!,0.0)
    }
    @Test fun failedExpiredCursorRescanPreservesOldGenerationUntilComplete()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);d.setLinked24(kind,true)
        p.sourcePages={_,_->HealthPage24(listOf(f("seed",60.0)),null)};assertEquals("OK",sync.sync(kind).status)
        val old=d.link24(kind.name)!!
        p.delta={_,token->if(token==old.token)throw HealthProviderException24(HealthFailure24.TOKEN_EXPIRED)
            else HealthChanges24(emptyList(),emptyList(),token,false)}
        p.sourcePages={_,c->if(c==null)HealthPage24(listOf(f("fresh",62.0)),1) else throw HealthProviderException24(HealthFailure24.TRANSIENT)}
        assertEquals("TRANSIENT",sync.sync(kind).status);assertEquals(old.batch,d.link24(kind.name)!!.batch)
        assertEquals("seed",d.live(kind.name).single().id)
        p.sourcePages={_,_->HealthPage24(listOf(f("fresh",62.0)),null)}
        assertEquals("OK",sync.sync(kind).status);assertEquals("fresh",d.live(kind.name).single().id)
    }
    @Test fun disconnectWhileProviderReturnsCannotRepopulateCache()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);d.setLinked24(kind,true)
        p.sourcePages={_,_->d.setLinked24(kind,false);HealthPage24(listOf(f("gone",60.0)),null)}
        assertEquals("SCOPE_CHANGED",sync.sync(kind).status);assertTrue(d.rows.isEmpty());assertFalse(d.link24(kind.name)!!.enabled)
    }
    @Test fun outOfWindowAggregateNeverErasesLinkedProviderHistory()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);val k=HealthKind24.STEPS;d.setLinked24(k,true)
        assertEquals("OK",sync.sync(k).status)
        var calls=0;p.total={_,_,_->calls++;throw SecurityException("scope")}
        assertNull(sync.refreshDay(k,LocalDate.of(2025,1,1),ZoneOffset.UTC))
        assertEquals(0,calls);assertTrue(d.link24(k.name)!!.enabled)
    }
    @Test fun absentTotalsDifferFromZeroAndDoNotSumOverlappingSources()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);d.setLinked24(HealthKind24.STEPS,true)
        assertEquals("OK",sync.sync(HealthKind24.STEPS).status)
        val day=LocalDate.of(2026,10,22)
        assertNull(sync.refreshDay(HealthKind24.STEPS,day,ZoneOffset.UTC)!!.value)
        p.total={_,_,_->HealthTotal24(0.0,setOf("demo.one","demo.two"))}
        assertEquals(0.0,sync.refreshDay(HealthKind24.STEPS,day,ZoneOffset.UTC)!!.value!!,0.0)
        p.total={_,_,_->HealthTotal24(300.0,setOf("dev.rankedgym","demo.two"))}
        assertNull(sync.refreshDay(HealthKind24.STEPS,day,ZoneOffset.UTC)!!.value)
    }
    @Test fun fullCompletedNightFollowsEndOffsetRatherThanViewerDayAndOverlapsAreMerged()=runBlocking {
        val d=Store();val p=Provider();val sync=HealthImport24(p,d,now);val k=HealthKind24.SLEEP;d.setLinked24(k,true)
        val wake=date.minus(Duration.ofHours(11))
        val bed=wake.minus(Duration.ofHours(8));val off=ZoneOffset.ofHours(1)
        fun sleep(id:String,start:Instant)=HealthFact24(k,id,"watch."+id,start,wake,off,off,null,modified=wake)
        p.sourcePages={_,_->HealthPage24(listOf(sleep("1",bed),sleep("2",bed.plusSeconds(60))),null)}
        assertEquals("OK",sync.sync(k).status)
        var count=0;p.total={_,s,e->count++;assertEquals(bed,s);assertEquals(wake,e);HealthTotal24(452.0,setOf("watch.1"))}
        val viewer=ZoneId.of("America/Los_Angeles")
        assertNull(sync.refreshDay(k,LocalDate.parse("2026-10-21"),viewer)!!.value)
        val summary=sync.refreshDay(k,LocalDate.parse("2026-10-22"),viewer)!!
        assertEquals(452.0,summary.value!!,0.0);assertEquals(wake.toEpochMilli(),summary.observedAtMs);assertEquals(1,count)
    }
}
