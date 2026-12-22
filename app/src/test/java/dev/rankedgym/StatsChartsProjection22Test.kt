package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class StatsChartsProjection22Test {
    private val day = LocalDate.parse("2026-12-21")
    private val span = StatsSpan22.custom(day, day.plusDays(6))
    private val zone = ZoneId.of("America/New_York")
    private fun time(stamp:String) = Instant.parse(stamp).toEpochMilli()
    private fun state(s:List<Session> = emptyList(), e:List<Effort> = emptyList(), n:List<Entry> = emptyList(),
        b:List<BodyMeasurement14> = emptyList()) = State(s, e, n, bodyMeasurements = b)
    private fun session(id:String, instant:String, stored:String? = "UTC", trash:Boolean = false, active:Boolean = false):Session {
        val t = time(instant)
        return Session(id=id,title="Workout",started=t,ended=if(active)null else t+4000,
            deletedAt=if(trash)t+5000 else null,diaryZone=stored)
    }
    private fun effort(id:String, s:Session, kg:Double = 16.0, reps:Int = 8) = Effort(id=id,session=s.id,
        name="Dumbbell curl",muscle=Muscle.BICEPS,kg=kg,reps=reps,movementId="rg014",recorded=s.started + 200)

    @Test fun zoneFallbackActiveTrashAndRestoreChangeOnlyRealPeriodFacts() {
        val dated = session("captured", "2026-12-20T23:05:00Z", "Europe/Chisinau")
        val old = session("old", "2026-12-20T23:05:00Z", null)
        val migrated = session("migrated", "2026-12-20T23:05:00Z", null)
        val trash = session("trash", "2026-12-21T19:05:00Z", trash=true)
        val active = session("active", "2026-12-21T22:05:00Z", active=true)
        val sessions = listOf(dated,old,migrated,trash,active)
        val rows = sessions.map { effort(it.id+"-set",it) }.map {
            if (it.session == migrated.id) it.copy(rankZone = "Europe/Chisinau") else it
        } + effort("warm", dated).copy(kind = SetKind.WARMUP, warmup = false)
        val original = state(sessions,rows)
        val mapped = statsDiaryDays22(original,zone)
        assertEquals(day,mapped.getValue(dated.id).date)
        assertFalse(mapped.getValue(dated.id).usedLegacyZone)
        assertEquals(day.minusDays(1),mapped.getValue(old.id).date)
        assertTrue(mapped.getValue(old.id).usedLegacyZone)
        assertEquals(day,mapped.getValue(migrated.id).date)
        assertFalse(mapped.getValue(migrated.id).usedLegacyZone)
        val before = buildStatsCharts22(original,emptyList(),span,zone)
        val masses = before.filter { it.metric == StatsMetric22.WORKOUT_LOAD }.flatMap { it.points }
        assertEquals(setOf("captured-set","migrated-set"), masses.map { it.id }.toSet())
        assertEquals(dated.id,masses.single { it.id == "captured-set" }.sources.single().sessionId)
        val recovery = before.single { it.id == "recovery:BICEPS" }
        assertEquals(listOf(day),recovery.points.map { it.day })
        val restored = original.copy(sessions = sessions.map { if(it.id==trash.id) it.copy(deletedAt=null) else it })
        val after = buildStatsCharts22(restored, emptyList(),span,zone)
        assertEquals(setOf("captured-set","migrated-set","trash-set"),
            after.filter { it.metric == StatsMetric22.WORKOUT_LOAD }.flatMap { it.points }.map { it.id }.toSet())
    }

    @Test fun typedCohortsAndCompatiblePriorPersonalBestAreNotMixed() {
        val past = session("past","2026-12-20T12:00:00Z")
        val now = session("now","2026-12-21T12:00:00Z")
        val legacyMax = effort("pastLegacy",past,60.0)
        val legacyLower = effort("nowLegacy",now,50.0)
        val typed = effort("typed",now).withLoad15(TypedLoad15(LoadKind15.EXTERNAL,20.0,MassUnit15.KG,
            MassEntry15.PAIR_TOTAL,8,arms=Arms.BOTH)).copy(side15=TrainingSide15.BOTH)
        val same = typed.copy(id="sameBasis").withLoad15(TypedLoad15(LoadKind15.EXTERNAL,10.0,MassUnit15.KG,
            MassEntry15.PER_DUMBBELL,8,arms=Arms.BOTH))
        val otherSide = same.copy(id="left",side15=TrainingSide15.LEFT)
        val assisted = typed.copy(id="assisted",assisted=true)
        val counter = effort("counter",now).withLoad15(TypedLoad15(LoadKind15.COUNTERWEIGHT,25.0,MassUnit15.KG,
            MassEntry15.EQUIPMENT,9))
        val chart = buildStatsCharts22(state(listOf(past,now), listOf(legacyMax,legacyLower,typed,same,otherSide,assisted,counter)),
            emptyList(),span,zone)
        val mass = chart.filter { it.metric == StatsMetric22.WORKOUT_LOAD }
        val dumbbell = mass.single { m -> m.points.any { it.id == "typed" } }
        assertEquals(setOf("typed","sameBasis"),dumbbell.points.map { it.id }.toSet())
        assertTrue(dumbbell.points.all { it.value == 10.0 })
        assertEquals(setOf("counter"),mass.single { m -> m.points.any { it.id == "counter" } }.points.map { it.id }.toSet())
        val prs = chart.filter { it.metric == StatsMetric22.RECORDS }.flatMap { it.points }.map { it.id }
        assertFalse("filtered old PR baseline respected", "nowLegacy" in prs)
        assertFalse("assistance has no record", "assisted" in prs)
        assertFalse("counterweight not strength", "counter" in prs)
        assertTrue("typed cohort has compatible baseline only", "typed" in prs || "sameBasis" in prs)
        assertFalse(effort("invalid",now,reps=1100).validStatsEffort22())
    }

    @Test fun bodyCanonicalUnitsMeasurementMethodVersionsAndSideAreSeparate() {
        fun row(id:String, k:BodyKind14, side:BodySide14?=null, value:Double, unit:BodyUnit14,
            method:String="MANUAL", version:Int=1, trash:Boolean=false):BodyMeasurement14 =
            BodyMeasurement14(id,k.name,side?.name,day.toString(),value,unit.name,
                if(method=="MANUAL") "MANUAL" else "CALCULATED",method,version,12L,if(trash) 13L else null)
        val b = listOf(
            row("lbs",BodyKind14.WEIGHT,value=100.0,unit=BodyUnit14.LB),
            row("left",BodyKind14.ARM,BodySide14.LEFT,12.0,BodyUnit14.IN),
            row("right",BodyKind14.ARM,BodySide14.RIGHT,24.0,BodyUnit14.CM),
            row("bf1",BodyKind14.BODY_FAT,value=15.0,unit=BodyUnit14.PERCENT,method="RFM"),
            row("bf2",BodyKind14.BODY_FAT,value=16.0,unit=BodyUnit14.PERCENT,method="RFM",version=2),
            row("onlyTrash",BodyKind14.HIP,value=39.0,unit=BodyUnit14.CM,trash=true),
        )
        val charts = buildStatsCharts22(state(b=b),emptyList(),span,zone)
        assertEquals(5,charts.size)
        val weight = charts.single { it.id == "body:WEIGHT:TOTAL:MANUAL:1" }
        assertEquals(StatsUnit22.KG,weight.unit)
        assertEquals(45.359237,weight.points.single().value!!,1e-8)
        assertEquals(StatsUnit22.CM,charts.single { it.id.startsWith("body:ARM:LEFT") }.unit)
        assertEquals(2,charts.count { it.unit == StatsUnit22.PERCENT })
        assertEquals("lbs",weight.points.single().sources.single().id)
    }

    @Test fun nutritionKnownSubtotalWaterAndUnknownKeepIndependentDaysAndSources() {
        val m = Meal20(day=day.toString(),category="Lunch",portions=listOf(
            MealPortionSnapshot20.manual("Known",FoodMacrosSnapshot20(80.0,4.0,null,0.0)),
            MealPortionSnapshot20.manual("Unknown",FoodMacrosSnapshot20()),
        ))
        val onlyWater = Entry(id="water",day=day.toString(),water=250)
        val earlier = Entry(id="old",day=day.minusDays(1).toString(),kcal=900,water=2000)
        val extra = StatsAmount22(StatsSource22(StatsSourceKind22.SUPPLEMENT,"s",day,"Порция","Portion"),10.0)
        val charts = buildStatsCharts22(state(n=listOf(onlyWater,earlier)),listOf(m),span,zone,
            StatsExtras22(supplementEnergy=listOf(extra)))
        val cal = charts.single { it.id=="nutrition:kcal" }.points.single()
        assertEquals(90.0,cal.value!!,0.0)
        assertTrue(cal.partial)
        assertEquals(3,cal.sources.size)
        val carbs = charts.single { it.id=="nutrition:carbs" }.points.single()
        assertEquals(0.0,carbs.value!!,0.0)
        assertTrue(carbs.partial)
        assertNull(charts.single { it.id=="nutrition:fat" }.points.single().value)
        val water = charts.single { it.id=="nutrition:water" }.points.single()
        assertEquals(250.0,water.value!!,0.0)
        assertEquals("water",water.sources.single().id)
        assertTrue(buildStatsCharts22(state(n=listOf(onlyWater)),emptyList(),span,zone,StatsExtras22(water=emptyList())).isEmpty())
    }
}