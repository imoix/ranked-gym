package dev.rankedgym

import kotlin.math.round

data class Attempt(
    val kg: Double,
    val reps: Int,
    val kind: SetKind,
    val rir: Int? = null,
    val rpe: Int? = null,
) {
    fun reserve() =
        rir?.takeIf { it in 0..5 } ?: rpe?.takeIf { it in 1..10 }?.let { minOf(5, 10 - it) }
}

enum class Best {
    WEIGHT,
    REPS,
    ESTIMATE,
    SECONDS,
}

data class PersonalBest(
    val index: Int,
    val type: Best,
    val value: Double,
    val previous: Double?,
    val source: Attempt,
)

// Sessions are supplied in chronological order. Keep a single winning set per metric and session.
fun records(sessions: List<List<Attempt>>): List<PersonalBest> = buildList {
    val high = mutableMapOf<Best, Double>()
    sessions.forEachIndexed { index, rows ->
        val winners = mutableMapOf<Best, PersonalBest>()
        for (a in rows) {
            fun offer(type: Best, value: Double) {
                if (value > (winners[type]?.value ?: high[type] ?: 0.0))
                    winners[type] = PersonalBest(index, type, value, high[type], a)
            }
            if (a.kind == SetKind.HOLD) offer(Best.SECONDS, a.reps.toDouble())
            if (a.kind.strength) {
                offer(Best.WEIGHT, a.kg)
                offer(Best.REPS, a.reps.toDouble())
                Metrics.maxKg(a.kg, a.reps)?.let { offer(Best.ESTIMATE, round(it * 100) / 100) }
            }
        }
        for (b in winners.values) {
            add(b)
            high[b.type] = b.value
        }
    }
}

enum class Block {
    RATING,
    HOLD,
    REFERENCE,
    FUTURE,
    SMALL,
    RANGE,
    STEP,
    COUNT,
    KIND,
    MISSED,
    LOAD,
    EMPTY,
    LIMIT,
}

data class Proposal(val target: Target? = null, val reason: Block? = null)

fun propose(
    plan: Target,
    rows: List<Attempt>,
    step: Double,
    rack: Rack? = null,
    range: IntRange? = null,
): Proposal {
    fun skip(b: Block) = Proposal(reason = b)
    if (step !in 0.001..20.0) return skip(Block.STEP)
    val work = rows.filter { it.kind != SetKind.WARMUP }
    if (work.isEmpty()) return skip(Block.EMPTY)
    if (work.size != plan.sets) return skip(Block.COUNT)
    val goals = plan.expanded().filterNot { it.warm }
    if (range != null && (range.first < 1 || range.last > 200 || range.first >= range.last))
        return skip(Block.RANGE)
    val moreReps = range != null && work.any { it.reps < range.last }
    val updated = goals.mapIndexed { i, goal ->
        val a = work[i]
        if (a.kind != SetKind.WORK || a.kg <= 0) return skip(Block.KIND)
        if (a.reps < goal.reps || a.kg < (goal.kg ?: 0.0)) return skip(Block.MISSED)
        if (moreReps) return@mapIndexed goal.copy(kg = a.kg, reps = (a.reps + 1).coerceIn(range))
        val desired = round((a.kg + step) * 1000) / 1000
        if (desired > 2000 || desired <= a.kg) return skip(Block.LIMIT)
        val weight =
            if (rack == null) desired
            else
                rack.options(desired).firstOrNull { it.total > a.kg && it.total <= desired }?.total
                    ?: return skip(Block.LOAD)
        goal.copy(kg = weight, reps = range?.first ?: goal.reps)
    }
    return plan.reweighted(updated)
}

internal fun Target.reweighted(updated: List<SetGoal>): Proposal {
    val plan = this
    if (expanded().filterNot { it.warm } == updated) return Proposal(reason = Block.HOLD)
    val simple = plan.steps.isEmpty() && updated.distinct().size == 1
    return Proposal(
        plan.copy(
            kg = updated.first().kg,
            reps = updated.first().reps,
            steps = if (simple) emptyList() else plan.steps.take(plan.warmCount()) + updated,
        )
    )
}
