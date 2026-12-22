package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class BodyTimeline22Test {
    private val a=LocalDate.of(2024,2,29)
    private val b=a.plusDays(2)

    private fun measurement(
        id:String,day:LocalDate,kind:BodyKind14,value:Double,unit:BodyUnit14=kind.canonicalUnit,
        side:BodySide14?=null,stamp:Long=1,method:String="MANUAL",version:Int=1,
        trash:Boolean=false,
    )=BodyMeasurement14(id,kind.name,side?.name,day.toString(),value,unit.name,
        if(method=="MANUAL") "MANUAL" else "CALCULATED",method,version,stamp,if(trash) 9L else null)

    @Test fun exactDayNoInterpolationAndCanonicalUnitsAndSides() {
        val rows=listOf(
            measurement("older",a.minusDays(1),BodyKind14.HEIGHT,160.0),
            measurement("early",a,BodyKind14.WAIST,90.0,stamp=1),
            measurement("waist-a",a,BodyKind14.WAIST,30.0,BodyUnit14.IN,stamp=2),
            measurement("waist-b",b,BodyKind14.WAIST,77.0),
            measurement("trash",b,BodyKind14.WAIST,90.0,stamp=9,trash=true),
            measurement("left",a,BodyKind14.ARM,29.0,side=BodySide14.LEFT),
            measurement("right",b,BodyKind14.ARM,28.0,side=BodySide14.RIGHT),
        )
        val compare=buildBodyTimeline22(a,b,emptyList(),RankPolicy13(),rows)
        assertNull(compare.a.scores.body)
        assertNull(compare.b.scores.body)
        assertTrue(compare.rank.all { it.delta==null })
        assertEquals(listOf("left","waist-a"),compare.a.measurements.values.map { it.row.id }.sorted())
        assertFalse(compare.measurements.any { it.key.kind==BodyKind14.HEIGHT })
        val waist=compare.measurements.single { it.key.kind==BodyKind14.WAIST }
        assertEquals(0.8,checkNotNull(waist.delta),.00001)
        val arms=compare.measurements.filter { it.key.kind==BodyKind14.ARM }
        assertEquals(2,arms.size)
        assertTrue(arms.all { it.delta==null && (it.a==null || it.b==null) })
        assertEquals(listOf(b,a,a.minusDays(1)),bodyTimelineChoices22(b,emptyList(),rows))
    }

    @Test fun mismatchedBodyFatMethodsOrVersionShowNoDelta() {
        val source=measurement("bf-a",a,BodyKind14.BODY_FAT,18.0,method="DEURENBERG")
        val differentVersion=measurement("bf-b",b,BodyKind14.BODY_FAT,20.0,method="DEURENBERG",version=2)
        val differentMethod=differentVersion.copy(method="RFM",methodVersion=1)
        listOf(differentVersion,differentMethod).forEach { later ->
            val row=buildBodyTimeline22(a,b,emptyList(),RankPolicy13(),listOf(source,later)).measurements.single()
            assertNotNull(row.a); assertNotNull(row.b)
            assertNull(row.delta); assertTrue(row.incompatible)
        }
    }

    @Test fun sameDateShowsNoDifferencesAndJointReplayDoesNotLeakFutureWork() {
        val w=Work("row",b,40.0,8,1,mapOf(Muscle.BACK to 1.0),reference=45.0,eventId="only-fact")
        val bFact=measurement("same",b,BodyKind14.WEIGHT,70.0)
        val mixed=buildBodyTimeline22(a,b,listOf(w),RankPolicy13(),listOf(bFact))
        assertNull(mixed.a.scores.groups[Muscle.BACK])
        assertNotNull(mixed.b.scores.groups[Muscle.BACK])
        assertNull(mixed.rank.single { it.muscle==Muscle.BACK }.delta)
        assertEquals(Ranks.FORMULA_VERSION,mixed.b.formulaVersion)
        val same=buildBodyTimeline22(b,b,listOf(w),RankPolicy13(),listOf(bFact))
        assertEquals(same.a,same.b)
        assertTrue(same.rank.all { it.delta==null || it.delta==0 })
        assertEquals(0.0,checkNotNull(same.measurements.single().delta),0.0)
        assertFalse(same.measurableChange)
    }

    @Test fun rankVersionsShownWithoutInventingCrossVersionDeltas() {
        val w=Work("row",a,40.0,8,1,mapOf(Muscle.BACK to 1.0),reference=45.0)
        val same=buildBodyTimeline22(a,a,listOf(w),RankPolicy13(),emptyList())
        val incompatible=compareBodyTimeline22(same.a,same.b.copy(formulaVersion=12))
        assertFalse(incompatible.sameRankVersion)
        assertTrue(incompatible.rank.any { it.before!=null && it.after!=null })
        assertTrue(incompatible.rank.all { it.delta==null })
    }
}