package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class Water21Test {
    @Test fun inputsAcceptWholeLocalizedVolumesWithoutGuessing() {
        assertEquals(350,waterAmount21("350,000",1,50_000))
        assertEquals(350,waterAmount21(" 350.0 ",1,50_000))
        assertEquals(0,waterAmount21("0",0,50_000))
        assertNull(waterAmount21("0",1,50_000))
        assertNull(waterAmount21("350,5",1,50_000))
        assertNull(waterAmount21("+350",1,50_000))
        assertNull(waterAmount21("1e3",1,50_000))
        assertNull(waterAmount21("50001",1,50_000))
        assertNull(waterAmount21("2001",1,MAX_WATER_GLASS_ML21))
    }

    @Test fun dayProjectionIsolatedAndDoesNotOverflowProgressOrCountOtherFacts() {
        val day=LocalDate.of(2026,12,21)
        val mixed=Entry(id="legacy",day=day.toString(),name="Manual",kcal=250,water=175,stamped=1)
        val liquid=Entry(id="water",day=day.toString(),water=250,stamped=2)
        val prior=liquid.copy(id="prior",day=day.minusDays(1).toString(),water=500)
        val zero=liquid.copy(id="manual",water=0,kcal=50)
        val view=waterProjection21(day,listOf(prior,mixed,liquid,zero))
        assertEquals(425L,view.amountMl)
        assertEquals(listOf("water","legacy"),view.portions.map { it.id })
        assertEquals(400,view.progress(400))
        assertEquals(425,view.progress(1000))
        assertEquals(0,view.progress(0))
        assertEquals(500L,waterProjection21(day.minusDays(1),listOf(prior,mixed,liquid,zero)).amountMl)
        assertEquals(0L,waterProjection21(day.plusDays(1),listOf(prior,mixed,liquid,zero)).amountMl)
        val mass=waterProjection21(day,List(50_000) { liquid.copy(water=50_000) })
        assertEquals(2_500_000_000L,mass.amountMl)
        assertEquals(50_000,mass.progress(50_000))
        assertTrue(water21KeepForFoodRoute(mixed))
        assertTrue(water21KeepForFoodRoute(liquid.copy(name="Legacy beverage")))
        assertFalse(water21KeepForFoodRoute(liquid))
    }

    @Test fun newTodayFollowsLocalDayWhileSelectedHistoryStaysPinned() {
        val day=LocalDate.of(2026,12,21)
        assertEquals(day,waterDate21(day,null))
        assertEquals(day.plusDays(1),waterDate21(day.plusDays(1),null))
        assertEquals(day,waterDate21(day.plusDays(1),day.toString()))
        assertEquals(day,waterDate21(day,"2026-02-30"))
        assertTrue(formatWaterMl21(42,true).endsWith(" ml"))
        assertTrue(formatWaterMl21(42,false).endsWith(" мл"))
        assertNotEquals(localWaterDate21(day,true),localWaterDate21(day,false))
    }

    @Test fun widgetRolloverUsesLocalMidnightRatherThanAddingExactly24Hours() {
        val zone=ZoneId.of("Europe/Chisinau")
        val spring=LocalDate.of(2026,3,29)
        val start=spring.atStartOfDay(zone).toInstant()
        val boundary=Instant.ofEpochMilli(waterNextDayMillis21(start.toEpochMilli(),zone))
        assertEquals(spring.plusDays(1).atStartOfDay(zone).toInstant(),boundary)
        assertEquals(23*3600L,boundary.epochSecond-start.epochSecond)
        assertEquals(boundary.plusSeconds(86400).toEpochMilli(),waterNextDayMillis21(boundary.toEpochMilli(),zone))
    }
}