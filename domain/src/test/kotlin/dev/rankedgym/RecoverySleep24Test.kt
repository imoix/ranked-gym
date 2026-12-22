package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecoverySleep24Test {
    private val day=LocalDate.parse("2025-10-26")
    private val now=Instant.parse("2025-10-26T10:00:00Z")
    private val access=SleepAccess24(true,true,true,true)
    private val evidence=WakeSleep24(day,418.5,listOf("app.band","  app.band  "),now.minusSeconds(3600),now.minusSeconds(60))
    private val view=RecoverySleepView24(day,now,access,evidence)
    private val context=RecoveryContext13(18,null,45)
    @Test fun explicitCheckedOptInRequiresEveryGateEvenWhenCached() {
        for(a in listOf(access.copy(linked=false),access.copy(readEnabled=false),access.copy(granted=false),access.copy(useForRecovery=false))){
            val r=view.copy(access=a).project(context,day)
            assertEquals(context,r.context);assertTrue(r.origins.isEmpty());assertNull(r.observedAt)
        }
    }
    @Test fun missingCannotMasqueradeAsZeroAndFutureOrMalformedRowsFailClosed(){
        val cases=listOf(null,evidence.copy(minutes=null),evidence.copy(minutes=Double.NaN),evidence.copy(minutes=1441.0),
            evidence.copy(sources=emptyList()),evidence.copy(end=now.plusSeconds(10)),evidence.copy(refreshedAt=null),
            evidence.copy(refreshedAt=now.plusSeconds(1)),evidence.copy(end=now,refreshedAt=now.minusSeconds(3)))
        for(e in cases){val r=view.copy(sleep=e).project(context,day);assertNull(r.context.sleepMinutes); assertTrue(r.origins.isEmpty())}
        assertEquals(0,view.copy(sleep=evidence.copy(minutes=0.0)).project(context,day).context.sleepMinutes)
    }
    @Test fun scopeUsesWakeDayAndFreshResultNotMidnightUtcOrHistoricalLookBack(){
        val r=view.project(context,day)
        assertEquals(SleepReason24.HEALTH_CONNECT,r.reason);assertEquals(419,r.context.sleepMinutes)
        assertEquals(listOf("app.band"),r.origins);assertEquals(evidence.end,r.observedAt);assertEquals(evidence.refreshedAt,r.refreshedAt)
        assertNull(view.copy(sleep=evidence.copy(wakeDay=day.minusDays(1))).project(context,day).context.sleepMinutes)
        assertNull(view.copy(sleep=evidence.copy(end=now.minusSeconds(86401))).project(context,day).context.sleepMinutes)
        assertEquals(SleepReason24.HISTORICAL,view.project(context,day.minusDays(1)).reason)
    }
    @Test fun manualPrecedesSensorIncludingZeroAndNoProviderInformationLeaks() {
        val manual=context.copy(sleepMinutes=0);val r=view.project(manual,day)
        assertEquals(manual,r.context);assertEquals(SleepReason24.MANUAL,r.reason);assertTrue(r.origins.isEmpty())
        assertNull(r.observedAt); assertNull(r.refreshedAt)
    }
    @Test fun inputIsRealButUnapprovedCalibrationCannotChangeScoreOrEmptyHistory() {
        val merged=view.project(context,day).context
        val sets=listOf(RecoverySet13("s:1",day,1.0))
        val manual=Recovery13.estimate(sets,day,context)!!
        val watch=Recovery13.estimate(sets,day,merged)!!
        assertEquals(manual.score,watch.score);assertEquals(419,watch.factors.context.sleepMinutes)
        assertEquals(18,watch.factors.context.trainingMonths);assertEquals(45,watch.factors.context.selfRating)
        assertTrue(watch.factors.contextAdjustments.isEmpty());assertNull(Recovery13.estimate(emptyList(),day,merged))
        assertNull(context.sleepMinutes)
    }
}
