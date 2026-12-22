package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class HealthExerciseExport24Test {
    private fun <T> instant(block:suspend()->T):T {
        var result:Result<T>?=null
        block.startCoroutine(object:Continuation<T>{override val context=EmptyCoroutineContext
            override fun resumeWith(value:Result<T>){result=value}})
        return requireNotNull(result).getOrThrow()
    }
    private fun src(id:String="local-id",end:Long?=2000L,trash:Long?=null) =
        ExerciseSource24(id,1000L,end,trash,"UTC")
    private class Store(vararg src: ExerciseSource24): ExerciseStore24 {
        val srcs=src.associateBy {it.id}.toMutableMap();val receipts=mutableMapOf<String,ExerciseTicket24>()
        var afterReserve:(()->Unit)?=null
        override suspend fun idsAfter24(after:String?,limit:Int)=srcs.keys.filter {after==null || it>after}.sorted().take(limit)
        override suspend fun reserve24(id:String,nowMs:Long):ExerciseTicket24? =
            ExercisePlan24.reserve(srcs[id],receipts[id],nowMs)?.also { receipts[id]=it;afterReserve?.invoke() }
        override suspend fun acknowledge24(ticket:ExerciseTicket24) {if(receipts[ticket.sessionId]==ticket)receipts[ticket.sessionId]=ticket.copy(ack=true)}
    }
    private class Provider: HealthExerciseProvider24 {
        var access=ExerciseAccess24.READY; var writes=0;var accessChecks=0;var appliedThenFailed=false
        val remote=mutableMapOf<String,ExerciseWrite24>();var onWrite:(()->Unit)?=null
        override fun access24():ExerciseAccess24 {accessChecks++;return access}
        override suspend fun write24(record:ExerciseWrite24) {
            writes++; if((remote[record.clientId]?.version ?: 0L)<record.version)remote[record.clientId]=record
            onWrite?.invoke()
            if(appliedThenFailed){appliedThenFailed=false;throw IllegalStateException()}
        }
    }
    @Test fun twoSyncsAndEditOneExternalWorkout()=instant {
        val store=Store(src("s"),src("draft",null),src("trash",3000L,3500L),src("no-duration",1000L))
        val provider=Provider()
        fun sync(clock:Long)=suspend { HealthExerciseExport24.synchronize24(store,provider,{true}){clock} }
        assertEquals(1,sync(5000L)().written)
        assertEquals(0,sync(6000L)().written)
        assertFalse(store.receipts.containsKey("trash"));assertFalse(store.receipts.containsKey("draft"))
        val original=provider.remote.values.single()
        store.srcs["s"]=src("s",3000L)
        assertEquals(1,sync(100L)().written)
        val revised=provider.remote.values.single();assertEquals(original.clientId,revised.clientId)
        assertEquals(5001L,revised.version);assertEquals(3000L,revised.endMs);assertEquals(2,provider.writes)
    }
    @Test fun lostAcknowledgementAndRetrySameVersionNoDuplication()=instant {
        val store=Store(src());val p=Provider();p.appliedThenFailed=true
        assertEquals(ExerciseAccess24.FAILED,HealthExerciseExport24.synchronize24(store,p,{true}){5000L}.state)
        val sent=p.remote.values.single();assertFalse(store.receipts.values.single().ack)
        assertEquals(1,HealthExerciseExport24.synchronize24(store,p,{true}){10000L}.written)
        assertEquals(sent,p.remote.values.single());assertTrue(store.receipts.values.single().ack)
    }
    @Test fun disabledPermissionAndMidBatchDisconnect()=instant {
        val store=Store(src("a"),src("b"));val p=Provider()
        assertEquals(ExerciseAccess24.DISCONNECTED,HealthExerciseExport24.synchronize24(store,p,{false}).state)
        assertEquals(0,p.accessChecks);assertTrue(store.receipts.isEmpty())
        p.access=ExerciseAccess24.PERMISSION
        assertEquals(ExerciseAccess24.PERMISSION, HealthExerciseExport24.synchronize24(store,p,{true}).state)
        assertTrue(p.remote.isEmpty())
        p.access=ExerciseAccess24.READY;var run=true;p.onWrite={run=false}
        val result=HealthExerciseExport24.synchronize24(store,p,{run})
        assertEquals(1,result.written);assertEquals(ExerciseAccess24.DISCONNECTED,result.state);assertEquals(1,p.remote.size)
    }
    @Test fun revokedAfterReservationNeverDispatchesButKeepsRetryableVersion()=instant {
        val store=Store(src());val p=Provider();store.afterReserve={p.access=ExerciseAccess24.PERMISSION}
        val r=HealthExerciseExport24.synchronize24(store,p,{true});assertEquals(ExerciseAccess24.PERMISSION,r.state)
        assertEquals(0,p.writes);assertFalse(store.receipts.values.single().ack)
        val pending=store.receipts.values.single()
        store.afterReserve=null; p.access=ExerciseAccess24.READY
        HealthExerciseExport24.synchronize24(store,p,{true})
        assertEquals(pending.payload,p.remote.values.single())
    }
    @Test fun stablePublicIdHasNoUserTextAndZonesRespectSource() {
        val s=ExerciseSource24("Imported private title",1711843200000L,1711857600000L,null,"Europe/Chisinau")
        val ticket=requireNotNull(ExercisePlan24.reserve(s,null,100L))
        assertEquals(7200,ticket.payload.startOffset);assertEquals(10800,ticket.payload.endOffset)
        assertTrue(ticket.payload.clientId.matches(Regex("rankedgym\\.workout\\.v1\\.[a-f0-9]{64}")))
        assertEquals(ticket.payload.clientId,ExercisePlan24.clientId(s.id));assertNotEquals(ticket.payload.clientId,ExercisePlan24.clientId(s.id+"!"))
        assertEquals(0,requireNotNull(ExercisePlan24.reserve(s.copy(diaryZone=null),null,50L)).payload.startOffset)
    }
    @Test fun staleAckNeverMarksNewerEditAsDelivered()=instant {
        val st=Store(src("a"));val a=requireNotNull(st.reserve24("a",99));st.srcs["a"]=src("a",3100)
        val b=requireNotNull(st.reserve24("a",99));assertTrue(b.payload.version>a.payload.version)
        st.acknowledge24(a);assertFalse(st.receipts.getValue("a").ack)
    }
}
