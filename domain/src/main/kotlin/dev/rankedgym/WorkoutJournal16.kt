package dev.rankedgym

import java.time.Duration
import java.time.Instant

enum class GroupKind16 { SUPERSET, CIRCUIT }
enum class ComplexKind16 { DROP_SET, REST_PAUSE, CLUSTER }
enum class StageMass16(val kgScale: Double) { KG(1.0), LB(0.45359237) }

data class LinkPosition16(val id: String, val kind: GroupKind16, val round: Int, val slot: Int) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,80}")))
        require(round in 1..50 && slot in 1..32)
    }
}

data class StrengthStage16(
    val id: String,
    val mass: Double,
    val unit: StageMass16,
    val repetitions: Int,
    val restAfterSeconds: Int? = null,
) {
    init {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,80}")))
        require(mass.isFinite() && mass >= 0 && mass * unit.kgScale <= 2000)
        require(repetitions in 1..999)
        require(restAfterSeconds == null || restAfterSeconds in 0..3600)
    }
    val kg get() = mass * unit.kgScale
}

data class ComplexWorkoutSet16(val kind: ComplexKind16, val stages: List<StrengthStage16>) {
    init {
        require(stages.size in 2..20)
        require(stages.map { it.id }.toSet().size == stages.size)
    }
    /** A composite has one parent work set for XP/RP; its staged mass and reps replace parent totals. */
    val repetitions get() = stages.sumOf { it.repetitions }
    val volumeKg get() = stages.sumOf { it.kg * it.repetitions }
    val countedSets = 1
    val eligibleForStrengthRecord = false

    fun revise(id: String, changed: StrengthStage16): ComplexWorkoutSet16 {
        require(changed.id == id && stages.any { it.id == id })
        return copy(stages = stages.map { if (it.id == id) changed else it })
    }
}

data class PositionKey16(val movementId: String, val link: LinkPosition16?) {
    init { require(movementId.isNotBlank()) }
    fun sameSlot(other: PositionKey16): Boolean = movementId == other.movementId &&
        link?.kind == other.link?.kind && link?.round == other.link?.round && link?.slot == other.link?.slot
}

enum class FinishMode16 { NOW, LAST_RECORDED_SET, MANUAL, DISCARD }
data class FinishDecision16(val end: Instant?, val discard: Boolean)

object WorkoutFinish16 {
    fun decide(
        started: Instant, recorded: List<Instant>, requested: FinishMode16, now: Instant,
        manual: Instant? = null, confirmDiscard: Boolean = false,
    ): FinishDecision16? {
        if (started > now || recorded.any { it < started || it > now }) return null
        if (requested == FinishMode16.DISCARD) {
            return if (confirmDiscard) FinishDecision16(null, true) else null
        }
        val last = recorded.maxOrNull()
        val end = when (requested) {
            FinishMode16.NOW -> now
            FinishMode16.LAST_RECORDED_SET -> last ?: return null
            FinishMode16.MANUAL -> manual ?: return null
            FinishMode16.DISCARD -> error("handled above")
        }
        if (end < started || end > now || last != null && end < last) return null
        return FinishDecision16(end, false)
    }
}

/** A persisted phase clock; the UI derives remaining time from wall-clock deadline across restarts. */
data class RestClock16(val deadline: Instant?, val paused: Duration? = null) {
    init { require(deadline == null || paused == null); require(paused == null || !paused.isNegative) }
    fun remaining(at: Instant): Duration = paused ?: deadline?.let { Duration.between(at, it).coerceAtLeast(Duration.ZERO) } ?: Duration.ZERO
    fun pause(at: Instant): RestClock16 = if (deadline == null) this else RestClock16(null, remaining(at))
    fun resume(at: Instant): RestClock16 = if (paused == null) this else RestClock16(at.plus(paused))
    fun shift(seconds: Long, at: Instant): RestClock16 {
        require(seconds in -3600L..3600L)
        if (deadline == null && paused == null) return this
        val remaining = remaining(at).plusSeconds(seconds).coerceIn(Duration.ZERO, Duration.ofHours(4))
        return if (deadline != null) RestClock16(at.plus(remaining)) else RestClock16(null, remaining)
    }
}
