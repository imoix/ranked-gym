package dev.rankedgym

import java.time.LocalDate
import java.util.Collections

/** Recorded exercise impact, not anatomy or a population standard.
 * Subgroups are absolute shares of one parent group's factor; unallocated parent share is left
 * unknown, rather than rounded into one of the labels. No subgroup setting changes parent RP.
 */
class MuscleImpact15(
    val primary: Muscle,
    groups: Map<Muscle, Double> = mapOf(primary to 1.0),
    subgroups: Map<String, Double> = emptyMap(),
) {
    val groups: Map<Muscle, Double> = Collections.unmodifiableMap(LinkedHashMap(groups))
    val subgroups: Map<String, Double> = Collections.unmodifiableMap(LinkedHashMap(subgroups))

    init {
        fun share(v: Double) = v.isFinite() && v > 0.0 && v <= 1.0
        require(this.groups[primary] == 1.0 && this.groups.values.all(::share))
        val aggregate = mutableMapOf<Muscle,Double>()
        for ((id,level) in this.subgroups.toSortedMap()) {
            val group = requireNotNull(BodyTaxonomy15.subgroup(id)) { "Unknown subgroup" }.group
            require(group in this.groups && share(level))
            aggregate[group] = (aggregate[group] ?: 0.0) + level
        }
        require(aggregate.all { (m,value) -> value <= this.groups.getValue(m) + 1e-12 })
    }

    override fun equals(other: Any?) = other is MuscleImpact15 && primary == other.primary &&
        groups == other.groups && subgroups == other.subgroups
    override fun hashCode() = (primary.hashCode()*31 + groups.hashCode())*31 + subgroups.hashCode()
    override fun toString() = "MuscleImpact15(primary=$primary, groups=$groups, subgroups=$subgroups)"
}

data class ImpactTotals15(val groups: Map<Muscle,Double>, val subgroups: Map<String,Double>)
data class MuscleImpactView15(
    val combined: ImpactTotals15, val left: ImpactTotals15, val right: ImpactTotals15, val unspecified: ImpactTotals15,
)

private class Exposure15 {
    val groups = linkedMapOf<Muscle,Double>()
    val subgroups = linkedMapOf<String,Double>()
    fun add(row: Work, share: Double) {
        val effort=when(Attempt(0.0,0,SetKind.WORK,row.rir,row.rpe).reserve()) { 4 -> .75; 5 -> .5; else -> 1.0 }
        val weight=effort*share
        (row.impact15?.groups ?: row.factors).toSortedMap().forEach { (group,value) ->
            if (value.isFinite() && value>0 && value<=1.0)
                groups[group]=(groups[group] ?: 0.0)+value*weight
        }
        row.impact15?.subgroups?.toSortedMap()?.forEach { (id,value) ->
            subgroups[id]=(subgroups[id] ?: 0.0)+value*weight
        }
    }
    fun totals() = ImpactTotals15(groups.toMap(),subgroups.toMap())
}

/** Per-region/side workload accounting. Bilateral exposure is split 50/50, unknown side stays
 * unassigned. Combined equals left + right + unspecified by group/subgroup. This never generates
 * additional Work/PRs or passes separate side events to the score engine.
 */
fun accumulateMuscleImpact15(work: Iterable<Work>, from: LocalDate, through: LocalDate): MuscleImpactView15 {
    require(from <= through)
    val all=Exposure15(); val left=Exposure15(); val right=Exposure15(); val unknown=Exposure15()
    val input=work.toList()
    val known=input.filter { it.eventId.isNotBlank() }.groupBy { it.eventId }.values.mapNotNull { duplicate ->
        duplicate.first().takeIf { row -> duplicate.all { it == row } }
    }
    val rows=(known + input.filter { it.eventId.isBlank() })
        .asSequence().filter { !it.warmup && it.date in from..through && it.movement.isNotBlank() &&
            it.kg.isFinite() && it.kg >= 0 && it.reps >= 0 }
        .sortedWith(compareBy<Work>({it.date},{it.recordedAtMs},{it.eventId},{it.sessionId},{it.movement},
            {it.side15.ordinal},{it.rir},{it.rpe},{it.factors.toSortedMap().toString()},
            {it.impact15?.subgroups?.toSortedMap().toString()}))
    for (row in rows) {
        all.add(row,1.0)
        when(row.side15) {
            TrainingSide15.LEFT -> left.add(row,1.0)
            TrainingSide15.RIGHT -> right.add(row,1.0)
            TrainingSide15.BOTH -> { left.add(row,.5); right.add(row,.5) }
            TrainingSide15.UNSPECIFIED -> unknown.add(row,1.0)
        }
    }
    return MuscleImpactView15(all.totals(),left.totals(),right.totals(),unknown.totals())
}
