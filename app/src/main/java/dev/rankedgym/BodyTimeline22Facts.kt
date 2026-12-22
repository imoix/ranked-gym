package dev.rankedgym

import java.time.LocalDate
import kotlin.math.abs

internal data class BodyTimelineKey22(val kind:BodyKind14,val side:BodySide14?)
internal data class BodyTimelineReading22(val row:BodyMeasurement14,val canonical:Double)
internal data class BodyTimelineSnapshot22(
    val date:LocalDate,
    val formulaVersion:Int,
    val scores:Scores,
    val measurements:Map<BodyTimelineKey22,BodyTimelineReading22>,
)
internal data class BodyTimelineRank22(val muscle:Muscle?,val before:Int?,val after:Int?,val delta:Int?)
internal data class BodyTimelineMetric22(
    val key:BodyTimelineKey22,
    val a:BodyTimelineReading22?,
    val b:BodyTimelineReading22?,
    val delta:Double?,
    val incompatible:Boolean,
)
internal data class BodyTimelinePair22(
    val a:BodyTimelineSnapshot22,
    val b:BodyTimelineSnapshot22,
    val rank:List<BodyTimelineRank22>,
    val measurements:List<BodyTimelineMetric22>,
) {
    val sameRankVersion:Boolean get()=a.formulaVersion==b.formulaVersion
    val measurableChange:Boolean get()=rank.any { it.delta!=null && it.delta!=0 } ||
        measurements.any { it.delta!=null && abs(it.delta)>.000000001 }
    val hasComparableValues:Boolean get()=rank.any { it.delta!=null } || measurements.any { it.delta!=null }
}

private fun validReading22(row:BodyMeasurement14):Boolean =
    row.deletedAtMs==null && runCatching { row.validate() }.isSuccess

/** Diary-local date choices are source-backed. An explicitly chosen date can still be unrated. */
internal fun bodyTimelineChoices22(today:LocalDate,work:List<Work>,measurements:List<BodyMeasurement14>):List<LocalDate> {
    val span=StatsSpan22(null,today)
    return (work.asSequence().filter { !it.warmup }.map { it.date }+
        measurements.asSequence().filter(::validReading22).map { LocalDate.parse(it.day) })
        .filter { it in span }.distinct().sortedDescending().toList()
}

internal fun buildBodyTimeline22(
    first:LocalDate,second:LocalDate,work:List<Work>,policy:RankPolicy13,
    measurements:List<BodyMeasurement14>,
):BodyTimelinePair22 {
    val replay=Ranks.history(work,listOf(first,second).distinct(),policy)
    val exactDays=setOf(first.toString(),second.toString())
    val byDay=measurements.asSequence().filter { it.day in exactDays && validReading22(it) }
        .sortedWith(compareByDescending<BodyMeasurement14> { it.recordedAtMs }.thenBy { it.id })
        .groupBy { it.day }
    fun snapshot(date:LocalDate):BodyTimelineSnapshot22 {
        val canonical=linkedMapOf<BodyTimelineKey22,BodyTimelineReading22>()
        for(row in byDay[date.toString()].orEmpty()) {
            val key=BodyTimelineKey22(BodyKind14.valueOf(row.metric),row.side?.let(BodySide14::valueOf))
            if(key !in canonical) canonical[key]=BodyTimelineReading22(row,row.canonical())
        }
        return BodyTimelineSnapshot22(date,Ranks.FORMULA_VERSION,replay.getValue(date),canonical)
    }
    val a=snapshot(first)
    return compareBodyTimeline22(a,if(first==second) a else snapshot(second))
}

internal fun compareBodyTimeline22(a:BodyTimelineSnapshot22,b:BodyTimelineSnapshot22):BodyTimelinePair22 {
    fun rank(m:Muscle?,before:Int?,after:Int?)=BodyTimelineRank22(m,before,after,
        if(before!=null && after!=null && a.formulaVersion==b.formulaVersion) after-before else null)
    val ranks=listOf(rank(null,a.scores.body,b.scores.body))+Muscle.entries.map { key ->
        rank(key,a.scores.groups[key]?.rp,b.scores.groups[key]?.rp)
    }
    val keys=(a.measurements.keys+b.measurements.keys)
        .sortedWith(compareBy({ it.kind.ordinal },{ it.side?.ordinal ?: -1 }))
    val measures=keys.map { key ->
        val at=a.measurements[key]
        val bt=b.measurements[key]
        val compatible=at==null || bt==null ||
            (at.row.method==bt.row.method && at.row.methodVersion==bt.row.methodVersion &&
                at.row.source==bt.row.source)
        val diff=if(at!=null && bt!=null && compatible) bt.canonical-at.canonical else null
        BodyTimelineMetric22(key,at,bt,diff,!compatible)
    }
    return BodyTimelinePair22(a,b,ranks,measures)
}