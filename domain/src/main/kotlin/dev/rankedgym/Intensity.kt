package dev.rankedgym

import kotlin.math.floor
import kotlin.math.round

fun cycleIndex(today: Long, start: Long, count: Int): Int? =
    if (count !in 1..12 || (today < start && count > 1)) null
    else if (count == 1) 0 else ((today - start) / 7 % count).toInt()

fun reference(rows: List<Attempt>) =
    rows
        .filter { it.kind == SetKind.WORK && Metrics.maxKg(it.kg, it.reps) != null }
        .maxByOrNull { Metrics.maxKg(it.kg, it.reps)!! }

fun percentLoad(source: Attempt, percent: Int, step: Double, rack: Rack?): Double? {
    if (percent !in 1..100 || step !in .001..20.0 || source.kind != SetKind.WORK) return null
    val limit = (Metrics.maxKg(source.kg, source.reps) ?: return null) * percent / 100
    if (limit > 2000.0000001) return null
    if (rack != null)
        return rack.options(limit + 1e-8).firstOrNull { it.total <= limit + 1e-8 }?.total
    return (round(floor(limit / step + 1e-8) * step * 1000) / 1000).takeIf {
        it > 0 && it <= limit + 1e-8
    }
}

fun percentage(plan: Target, source: Attempt?, percent: Int, step: Double, rack: Rack?): Proposal {
    if (source == null) return Proposal(reason = Block.REFERENCE)
    val kg = percentLoad(source, percent, step, rack) ?: return Proposal(reason = Block.SMALL)
    return plan.reweighted(plan.expanded().filterNot { it.warm }.map { it.copy(kg = kg) })
}

fun regulate(plan: Target, rows: List<Attempt>, reserve: Int, step: Double, rack: Rack?): Proposal {
    fun block(b: Block) = Proposal(reason = b)
    if (step !in .001..20.0) return block(Block.STEP)
    val work = rows.filterNot { it.kind == SetKind.WARMUP }
    if (work.isEmpty()) return block(Block.EMPTY)
    if (work.size != plan.sets) return block(Block.COUNT)
    if (work.any { it.kind != SetKind.WORK || it.kg <= 0 }) return block(Block.KIND)
    if (reserve !in 0..5 || work.any { it.reserve() == null }) return block(Block.RATING)
    val minimum = work.minOf { it.reserve()!! }
    val goals = plan.expanded().filterNot { it.warm }
    val lower = minimum < reserve || work.indices.any { work[it].reps < goals[it].reps }
    if (!lower) {
        if (minimum == reserve) return block(Block.HOLD)
        return propose(plan, work, step, rack)
    }
    val changes = goals.mapIndexed { i, g ->
        val kg = work[i].kg
        val floor = round((kg - step) * 1000) / 1000
        val newKg =
            if (rack == null) floor
            else
                rack
                    .options(maxOf(0.0, floor))
                    .firstOrNull { it.total >= floor && it.total < kg }
                    ?.total ?: return block(Block.LOAD)
        if (newKg <= 0 || newKg >= kg) return block(Block.LIMIT)
        if (g.kg != null && newKg > g.kg) return block(Block.MISSED)
        g.copy(kg = newKg)
    }
    return plan.reweighted(changes)
}
