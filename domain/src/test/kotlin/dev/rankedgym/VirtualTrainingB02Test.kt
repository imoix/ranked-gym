package dev.rankedgym

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.time.Instant
import java.time.ZoneOffset
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.*
import org.junit.Test

private const val SESSION_B02="synthetic-b02"
private const val SECOND_B02=1_000L
private const val MINUTE_B02=60*SECOND_B02
private const val SLOT_B02=3*MINUTE_B02
private val startB02=Instant.parse("2026-01-10T23:20:00Z")

private class ClockB02 {
    var wall=startB02.toEpochMilli()
    var elapsed=10000L
    var boot=2
    fun now()=TimerNow16(wall,elapsed,boot)
    fun travel(ms:Long) {check(ms>=0); wall+=ms; elapsed+=ms}
}

private data class LoggedSetB02(val id:String,val order:Int,val at:Long,val reps:Int,val loadTenthsKg:Int)
private data class RunningB02(val sets:List<LoggedSetB02>,val rest:Countdown16)
private data class EventB02(val minutes:Int,val setOrder:Int,val kind:String,val expected:Long,val observed:Long,val signalAllowed:Boolean){
    val delay get()=observed-expected
    fun csv()=listOf(minutes,setOrder,kind,expected,observed,delay,signalAllowed).joinToString(",")
}

// Test fixture format, NOT Room or the app's persisted format. Used only to recreate an empty model
// from bytes with no live Android app, disk, settings, network or actual diary records.
private fun recreateB02(state:RunningB02):RunningB02 {
    val bytes=ByteArrayOutputStream()
    DataOutputStream(bytes).use{out->
        val r=state.rest
        out.writeUTF(r.session);out.writeUTF(r.token);out.writeUTF(r.mode.name)
        out.writeLong(r.deadlineElapsedMs);out.writeLong(r.originElapsedMs);out.writeInt(r.boot);out.writeLong(r.pausedMs)
        out.writeInt(state.sets.size)
        for(s in state.sets){out.writeUTF(s.id);out.writeInt(s.order);out.writeLong(s.at);out.writeInt(s.reps);out.writeInt(s.loadTenthsKg)}
    }
    return DataInputStream(ByteArrayInputStream(bytes.toByteArray())).use{inp->
        val r=Countdown16(inp.readUTF(),inp.readUTF(),TimerMode16.valueOf(inp.readUTF()),inp.readLong(),inp.readLong(),inp.readInt(),inp.readLong())
        RunningB02(List(inp.readInt()){LoggedSetB02(inp.readUTF(),inp.readInt(),inp.readLong(),inp.readInt(),inp.readInt())},r)
    }
}

private fun scenarioB02(minutes:Int):List<EventB02>{
    require(minutes in setOf(60,75,90))
    val clock=ClockB02()
    val origin=clock.now().elapsedMs
    val rows=mutableListOf<LoggedSetB02>()
    val events=mutableListOf<EventB02>()
    val delivered=mutableSetOf<String>()
    val quiet=Motivation23Quiet(23*60+45,30)
    for(i in 1..minutes/3){
        val begin=clock.now()
        check(begin.elapsedMs-origin==(i-1)*SLOT_B02)
        val row=LoggedSetB02("fixture-set-"+i,i,begin.wallMs,8+(i%3),200+5*i)
        rows+=row
        val kind=if(i%4==0)TimerMode16.INTERVAL else TimerMode16.REST
        var timer=Countdown16.running(SESSION_B02,"start-"+i,kind,65*SECOND_B02,begin)
        val expectedOriginal=65*SECOND_B02
        clock.travel(12*SECOND_B02)
        var expectation=expectedOriginal
        if(i%5==1){
            val old=timer.token
            timer=checkNotNull(timer.pause("pause-"+i,clock.now()))
            val paused=timer.remaining(clock.now())
            clock.travel(9*SECOND_B02)
            check(timer.remaining(clock.now())==paused)
            check(!timer.due(clock.now(),SESSION_B02,old))
            check(!timer.due(clock.now(),SESSION_B02,timer.token))
            timer=checkNotNull(timer.resume("resume-"+i,clock.now()))
            expectation+=9*SECOND_B02
        }
        if(i%3==2){
            val old=timer.token
            timer=checkNotNull(timer.shift("extended-"+i,15,clock.now()))
            check(!timer.due(clock.now().copy(elapsedMs=timer.deadlineElapsedMs),SESSION_B02,old))
            expectation+=15*SECOND_B02
        }
        val restored=recreateB02(RunningB02(rows.toList(),timer))
        check(restored.sets==rows && restored.sets.last()==row && restored.rest==timer)
        timer=restored.rest
        check(timer.deadlineElapsedMs==begin.elapsedMs+expectation)
        clock.travel(timer.deadlineElapsedMs-clock.elapsed-1)
        check(!timer.due(clock.now(),SESSION_B02,timer.token))

        // How late these callbacks arrive is imposed by this fixture, not measured Android delivery.
        val scripted=when(i%6){1->"foreground" to 0L;2->"background" to 300L;3->"screen_off" to 900L
            4->"saver" to 2500L;5->"permission_denied" to 500L;else->"nominal_reload" to 0L}
        clock.travel(1+scripted.second)
        val seen=clock.now()
        check(timer.due(seen,SESSION_B02,timer.token))
        check(!timer.due(seen,"another-session",timer.token))
        check(!timer.due(seen,SESSION_B02,"old-workout-token"))
        val allowed=scripted.first!="permission_denied"
        val deliveredThisPass=allowed && delivered.add(timer.token)
        check(deliveredThisPass==allowed)
        // Fixture consumer models duplicate suppression; the actual OS bridge is not invoked.
        check(!allowed || !delivered.add(timer.token))
        val nextElapsed=seen.elapsedMs-origin
        val expected=begin.elapsedMs-origin+expectation
        check(nextElapsed-expected==scripted.second)
        val local=Instant.ofEpochMilli(seen.wallMs).atZone(ZoneOffset.UTC)
        val minute=local.hour*60+local.minute
        val slot=checkNotNull(motivation23DailySlot(local.toLocalDate(),minute,ZoneOffset.UTC))
        check(!motivation23MayPost(slot,minute,seen.wallMs,ZoneOffset.UTC,quiet,null,true,true))
        val anchor=BreakAnchor16(SESSION_B02,row.id,row.at,begin.elapsedMs,begin.boot)
        check(anchor.seconds(SESSION_B02,row.id,row.at,seen)==(seen.elapsedMs-begin.elapsedMs)/SECOND_B02)
        events+=EventB02(minutes,i,scripted.first,expected,nextElapsed,allowed)
        clock.travel(SLOT_B02-(seen.elapsedMs-begin.elapsedMs))
    }
    check(clock.elapsed-origin==minutes*MINUTE_B02)
    check(rows.size==minutes/3 && rows.map{it.id}.distinct().size==rows.size)
    check(rows.any{Instant.ofEpochMilli(it.at).atZone(ZoneOffset.UTC).dayOfMonth==10})
    check(rows.any{Instant.ofEpochMilli(it.at).atZone(ZoneOffset.UTC).dayOfMonth==11})
    val times=rows.map{Instant.ofEpochMilli(it.at)}
    val last=WorkoutFinish16.decide(startB02,times,FinishMode16.LAST_RECORDED_SET,Instant.ofEpochMilli(clock.wall))
    check(last?.end==times.last())
    val now=WorkoutFinish16.decide(startB02,times,FinishMode16.NOW,Instant.ofEpochMilli(clock.wall))
    check(now?.end==startB02.plusSeconds(minutes*60L))
    check(WorkoutFinish16.decide(startB02,times,FinishMode16.MANUAL,Instant.ofEpochMilli(clock.wall),times.first())==null)
    check(events.count{it.signalAllowed}==delivered.size)
    return events
}

/** Prints virtual marker times only. Reproducible fixture data; never a device performance report. */
fun main(){
    println("virtual_minutes,set,fixture_condition,expected_virtual_ms,observed_virtual_ms,scripted_delay_ms,fixture_signal_allowed")
    for(m in listOf(60,75,90))scenarioB02(m).forEach{println(it.csv())}
}

class VirtualTrainingB02Test {
    @Test fun sixtySeventyFiveAndNinetyVirtualMinutes(){
        assertEquals(listOf(20,25,30),listOf(60,75,90).map{scenarioB02(it).size})
        assertEquals(scenarioB02(75),scenarioB02(75))
        val result=scenarioB02(90)
        assertTrue(result.any{!it.signalAllowed})
        assertTrue(result.any{it.delay==2500L})
    }
    @Test fun clockCorrectionAndBootDoNotReplayAlarm(){
        val c=ClockB02()
        val t=Countdown16.running(SESSION_B02,"fixture-token",TimerMode16.REST,60000,c.now())
        c.travel(12000)
        val before=c.now()
        c.wall-=3600000
        assertEquals(t.remaining(before),t.remaining(c.now()))
        c.travel(48000)
        assertTrue(t.due(c.now(),SESSION_B02,t.token))
        c.boot++;c.elapsed=100
        assertFalse(t.due(c.now(),SESSION_B02,t.token))
        assertEquals(0L,t.remaining(c.now()))
    }
    @Test fun midnightOffsetsQuietHoursAndNoDuplicateReminder(){
        val utc=ZoneOffset.UTC
        val initial=Instant.parse("2026-01-10T23:40:00Z")
        val day=initial.atZone(utc).toLocalDate()
        val quiet=Motivation23Quiet(23*60+45,30)
        assertTrue(quiet.includes(23*60+46));assertTrue(quiet.includes(0));assertFalse(quiet.includes(30))
        assertNull(motivation23NextSlot(5,initial.toEpochMilli(),utc,quiet))
        val minute=31
        val slot=checkNotNull(motivation23NextSlot(minute,initial.toEpochMilli(),utc,quiet))
        assertEquals(day.plusDays(1),slot.day)
        assertFalse(motivation23MayPost(slot,minute,slot.atMs-1,utc,quiet,null,true,false))
        assertFalse(motivation23MayPost(slot,minute,slot.atMs,utc,quiet,null,false,false))
        assertFalse(motivation23MayPost(slot,minute,slot.atMs,utc,quiet,slot.day,true,false))
        assertTrue(motivation23MayPost(slot,minute,slot.atMs,utc,quiet,null,true,false))
        assertFalse(motivation23MayPost(slot,minute,slot.atMs+46*MINUTE_B02,utc,quiet,null,true,false))
    }
    @Test fun longHistoryJournalAndFramePercentileInputsAreSynthetic(){
        val historical=List(25000){"catalog-fixture-"+(it%20)}
        assertEquals((24950..24999).toList(),JournalRules.remaining(historical,historical.take(24950)))
        val samples=List(120){if(it<108)5_000_000L else if(it<119)13_000_000L else 36_000_000L}
        val result=checkNotNull(RigMetrics18.summarize(samples,10,3_000_010))
        assertEquals(120,result.count)
        assertEquals(5.0,result.p50Ms,0.001);assertEquals(13.0,result.p95Ms,0.001)
        assertEquals(36.0,result.maxMs,0.001);assertEquals(3.0,result.firstSubmissionMs!!,0.001)
    }
    @Test fun optionalHealthSyncUsesOnlyFakeAccessAndAnEndedSession(){
        val begin=startB02.toEpochMilli()
        var fixture=ExerciseSource24(SESSION_B02,begin,null,null,"UTC")
        var reserved:ExerciseTicket24?=null
        val stored=mutableListOf<ExerciseWrite24>()
        var allowed=false
        var providerMode=ExerciseAccess24.READY
        val db=object:ExerciseStore24{
            override suspend fun idsAfter24(after:String?,limit:Int):List<String> = if(after==null)listOf(SESSION_B02) else emptyList()
            override suspend fun reserve24(id:String,nowMs:Long):ExerciseTicket24? {
                assertEquals(SESSION_B02,id)
                return ExercisePlan24.reserve(fixture,reserved,nowMs)?.also{reserved=it}
            }
            override suspend fun acknowledge24(ticket:ExerciseTicket24){assertEquals(ticket,reserved);reserved=ticket.copy(ack=true)}
        }
        val provider=object:HealthExerciseProvider24{
            override fun access24()=providerMode
            override suspend fun write24(record:ExerciseWrite24){check(providerMode==ExerciseAccess24.READY);stored+=record}
        }
        fun run()=plainSuspendB02{HealthExerciseExport24.synchronize24(db,provider,{allowed},{begin+90*MINUTE_B02})}
        assertEquals(ExerciseAccess24.DISCONNECTED,run().state)
        allowed=true
        assertEquals(0,run().written)
        fixture=fixture.copy(ended=begin+75*MINUTE_B02)
        providerMode=ExerciseAccess24.PERMISSION
        assertEquals(ExerciseAccess24.PERMISSION,run().state);assertTrue(stored.isEmpty())
        providerMode=ExerciseAccess24.READY
        assertEquals(1,run().written);assertEquals(0,run().written)
        assertEquals(fixture.ended,stored.single().endMs)
        allowed=false
        assertEquals(ExerciseAccess24.DISCONNECTED,run().state);assertEquals(1,stored.size)
    }
}
private fun <T> plainSuspendB02(call:suspend ()->T):T {
    var value:Result<T>?=null
    call.startCoroutine(object:Continuation<T>{
        override val context=EmptyCoroutineContext
        override fun resumeWith(result:Result<T>){value=result}
    })
    return checkNotNull(value){"Synthetic callbacks must not suspend for I/O"}.getOrThrow()
}