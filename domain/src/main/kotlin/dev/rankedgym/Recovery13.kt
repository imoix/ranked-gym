package dev.rankedgym

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** One completed set projected onto one muscle. Dates are local to the recorded workout.
 * Give kg and reps together only when both have that meaning (not assistance or hold seconds). */
data class RecoverySet13(
    val eventId: String,
    val date: LocalDate,
    val share: Double,
    val rir: Int? = null,
    val rpe: Int? = null,
    val warmup: Boolean = false,
    val kg: Double? = null,
    val reps: Int? = null,
)

/** Optional observations for this as-of day. No sleep sensor or subjective rating is required.
 * selfRating uses an explicit 0..100 scale, not RIR/RPE. */
data class RecoveryContext13(
    val trainingMonths: Int? = null,
    val sleepMinutes: Int? = null,
    val selfRating: Int? = null,
)

enum class RecoveryInput13 { TRAINING_MONTHS, SLEEP_MINUTES, SELF_RATING }

/** Explicit game-point adjustments from an independently approved, versioned and deterministic
 * calibration. Default is absent: no effect is invented for sleep, experience or self-rating. */
fun interface RecoveryCalibration13 {
    fun adjustment(input: RecoveryInput13, observed: Int): Int?
}

enum class RecoveryBand13(val min: Int, val max: Int) {
    LOW(0, 25), BELOW_HALF(26, 50), ABOVE_HALF(51, 75), HIGH(76, 100);
    companion object {
        fun forScore(score: Int): RecoveryBand13 = entries.first { score in it.min..it.max }
    }
}

/** Costs/credit cover the same seven local days; costs of days >= 3 are fully credited back.
 * knownWeeklyKgReps is the sum of known kg × reps × muscle share, not an estimate for
 * unknown loads and not an extra fatigue multiplier. Compare knownLoadSets with weeklyWorkingSets.
 */
data class RecoveryFactors13(
    val lastStimulus: LocalDate,
    val weeklyWorkingSets: Int,
    val weeklyWeightedSets: Double,
    val knownWeeklyKgReps: Double?,
    val knownLoadSets: Int,
    val setsWithEffort: Int,
    val setCost: Double,
    val effortCost: Double,
    val timeCredit: Double,
    val context: RecoveryContext13,
    val contextAdjustments: Map<RecoveryInput13, Int>,
)

data class RecoveryEstimate13(
    val score: Int,
    val band: RecoveryBand13,
    val factors: RecoveryFactors13,
)

object Recovery13 {
    /** Pure personal game estimate, not a medical prediction or a rank/PR input.
     * Empty history yields null; actual history outside the fatigue window yields 100 by default.
     * Duplicate stable IDs are counted once; conflicting copies are quarantined to avoid using
     * order to guess a winner. Source storage must resolve edits before projection. */
    fun estimate(
        sets: List<RecoverySet13>,
        asOf: LocalDate,
        context: RecoveryContext13 = RecoveryContext13(),
        calibration: RecoveryCalibration13? = null,
    ): RecoveryEstimate13? {
        val validDate = sets.filter { it.date <= asOf }
        val exact = validDate.filter { it.eventId.isNotBlank() }.groupBy { it.eventId }
            .values.mapNotNull { group -> group.first().takeIf { row -> group.all { it == row } } }
        val rows = (exact + validDate.filter { it.eventId.isBlank() })
            .filter { !it.warmup && it.share.isFinite() && it.share > 0.0 && it.share <= 1.0 }
            .sortedWith(compareBy({ it.date }, { it.eventId }, { it.share }, { it.rir }, { it.rpe }, { it.kg }, { it.reps }))
        val last = rows.lastOrNull()?.date ?: return null
        val weekly = rows.takeLastWhile { ChronoUnit.DAYS.between(it.date, asOf) < 7 }
        var weighted = 0.0
        var externalLoad = 0.0
        var measuredLoads = 0
        var efforts = 0
        var base = 0.0
        var effort = 0.0
        var credit = 0.0
        // Use unrounded residual per set for the final score; no repeated rounding or daily debits.
        var residual = 0.0
        for (it in weekly) {
            val days = ChronoUnit.DAYS.between(it.date, asOf)
            val reserve = Attempt(0.0, 0, SetKind.WORK, it.rir, it.rpe).reserve()
            if (reserve != null) efforts++
            val effortShare = when (reserve) { 4 -> .75; 5 -> .5; else -> 1.0 }
            val count = it.share * effortShare
            weighted += count
            val basePoints = 12.0 * it.share
            val points = (if (reserve == 0) 16.0 else 12.0) * count
            val fractionRemaining = (1.0 - days / 3.0).coerceAtLeast(0.0)
            base += basePoints
            effort += points - basePoints
            credit += points * (1.0 - fractionRemaining)
            residual += points * fractionRemaining
            val kg = it.kg
            val reps = it.reps
            if (kg != null && kg.isFinite() && kg >= 0 && reps != null && reps > 0) {
                val amount = kg * it.share * reps
                if (amount.isFinite() && (externalLoad + amount).isFinite()) {
                    externalLoad += amount
                    measuredLoads++
                }
            }
        }
        val cleaned = RecoveryContext13(
            context.trainingMonths?.takeIf { it >= 0 },
            context.sleepMinutes?.takeIf { it in 0..1440 },
            context.selfRating?.takeIf { it in 0..100 },
        )
        val adjustments = buildMap {
            fun accept(input: RecoveryInput13, observation: Int?) {
                if (observation != null) calibration?.adjustment(input, observation)?.let { put(input, it) }
            }
            accept(RecoveryInput13.TRAINING_MONTHS, cleaned.trainingMonths)
            accept(RecoveryInput13.SLEEP_MINUTES, cleaned.sleepMinutes)
            accept(RecoveryInput13.SELF_RATING, cleaned.selfRating)
        }
        val score = (100.0 - residual + adjustments.values.sumOf { it.toLong() })
            .coerceIn(0.0, 100.0).roundToInt()
        return RecoveryEstimate13(
            score,
            RecoveryBand13.forScore(score),
            RecoveryFactors13(last, weekly.size, weighted, externalLoad.takeIf { measuredLoads > 0 },
                measuredLoads, efforts, base, effort, credit, cleaned, adjustments),
        )
    }
}
