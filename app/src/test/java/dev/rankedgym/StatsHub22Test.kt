package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class StatsHub22Test {
    private val day=LocalDate.parse("2024-02-29")
    @Test fun customAcceptsOnlyInclusiveValidLocalDates() {
        assertEquals(StatsSpan22(day,day),customHubSpan22(day.toString(),day.toString()))
        assertNull(customHubSpan22("2023-02-29","2024-01-01"))
        assertNull(customHubSpan22("2024-01-02","2024-01-01"))
        assertNull(customHubSpan22("","2024-01-01"))
    }
    @Test fun projectionOnlyCountsTakenAndPreservesUnknown() {
        fun row(id:String,kind:String,kcal:Double?,undo:Long?=null)=SupplementEvent21(id,"card",day.toString(),kind,1.0,null,kcal,"Sample","u",1L,undo)
        val a=row("a","TAKEN",10.0)
        val e=hubExtras22(listOf(a,a,row("b","TAKEN",null),row("c","SKIPPED",null),row("d","TAKEN",19.0,4)))
        assertNull(e.water)
        assertEquals(listOf("a","b"),e.supplementEnergy.map { it.source.id })
        assertEquals(listOf(10.0,null),e.supplementEnergy.map { it.value })
    }
    @Test fun asOfGoalNeverUsesFutureOrPretendsPartialIsKnown() {
        fun point(d:LocalDate,v:Double,part:Boolean) = StatsPoint22("p$d",d,v,part,
            listOf(StatsSource22(StatsSourceKind22.BODY_MEASUREMENT,"r$d",d,"Тест","Test")))
        val series=StatsTrack22("body",StatsMetric22.BODY,StatsUnit22.KG,"Тест","Test",listOf(point(day,50.0,false),point(day.plusDays(1),55.0,true)))
        assertNull(observationHub22(series,day.minusDays(1)))
        assertEquals(50.0,observationHub22(series,day)!!.reading.value,0.0)
        assertTrue(observationHub22(series,day.plusDays(1))!!.partial)
        assertNull(observationHub22(series,day.plusDays(1))!!.usable(GoalUnit22.KG,day.plusDays(1)))
        assertEquals("body",goalTrackKeyHub22("body"))
        assertTrue(goalTrackKeyHub22("x".repeat(350)).length<=300)
    }
}