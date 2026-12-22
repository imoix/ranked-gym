package dev.rankedgym

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class Work(
    val movement: String,
    val date: LocalDate,
    val kg: Double,
    val reps: Int,
    val rir: Int?,
    val factors: Map<Muscle, Double>,
    val reference: Double? = null,
    val strengthEligible: Boolean = true,
    val eventId: String = "",
    val sessionId: String = "",
    val recordedAtMs: Long? = null,
    val zoneId: String = "UTC",
    val rpe: Int? = null,
    val assisted: Boolean = false,
    val techniqueViolation: Boolean = false,
    val equipment: String? = null,
    val bodyMassKg: Double? = null,
    val warmup: Boolean = false,
    val impact15: MuscleImpact15? = null,
    val side15: TrainingSide15 = TrainingSide15.UNSPECIFIED,
) {
    init { require(impact15 == null || impact15.groups == factors) }
}

enum class Calibration13 { PERSONAL, MANUAL, ENDURANCE }
data class RankContribution13(
    val movement: String,
    val strength: Int,
    val enduranceReps: Int?,
    val weight: Double,
    val estimatedMaxKg: Double?,
    val calibration: Calibration13,
    val equipment: String?,
    val bodyMassKg: Double?,
)
data class Grade(
    val rp: Int, val strength: Int, val volume: Int, val consistency: Int,
    val progress: Int, val recovery: Int, val daysOff: Int, val load: Double,
    val peak: Int = rp, val lastStimulus: LocalDate? = null, val weekSets: Int = 0,
    val contributors: List<RankContribution13> = emptyList(), val weightedRaw: Double = 0.0,
    val ceiling: Int = 0, val penalty: Int = 0, val preDecay: Int = 0,
    val effectiveIdle: Int = daysOff, val activeWeeks: Int = 0,
    val effectiveFloor: Int = 0, val returnCredit: Int = 0,
    val recoveryEstimate: RecoveryEstimate13? = null,
)

data class Scores(
    val groups: Map<Muscle, Grade>, val body: Int?,
    val bodyPeak: Int? = body, val bodyMean: Double? = null, val bodyDispersion: Double? = null,
)
data class RankPause13(val from: LocalDate, val through: LocalDate?, val muscle: Muscle? = null) {
    init { require(through == null || !through.isBefore(from)) }
}
data class RankCalibration13(val movement: String, val date: LocalDate, val targetKg: Double?, val eventId: String = "", val recordedAtMs: Long? = null)
data class RankPolicy13(
    val pauses: List<RankPause13> = emptyList(),
    val floors: Map<Muscle, Int> = emptyMap(),
    val returnCreditPerSession: Int = 0,
    val recoveryByDate: Map<LocalDate, RecoveryContext13> = emptyMap(),
    val calibrations: List<RankCalibration13> = emptyList(),
) {
    init {
        require(floors.values.all { it in 0..2099 } && returnCreditPerSession in 0..2099)
    }
}

object Ranks {
    const val FORMULA_VERSION = 13

    fun calculate(work: List<Work>, today: LocalDate, policy: RankPolicy13 = RankPolicy13()): Scores =
        history(work, listOf(today), policy).getValue(today)

    // Compute one replay for any number of requested days. Peaks may change on a workout day or
    // when a session crosses a rolling weekly bucket; between these boundaries RP cannot increase.
    fun history(work: List<Work>, dates: Iterable<LocalDate>, policy: RankPolicy13 = RankPolicy13()): Map<LocalDate, Scores> {
        val targets = dates.toSortedSet()
        if (targets.isEmpty()) return emptyMap()
        val until = targets.last()
        val validDate = work
        // Exact duplicate IDs collapse. A conflicting pair has no authoritative version: quarantine both.
        val keyed = validDate.filter { it.eventId.isNotBlank() }.groupBy { it.eventId }.values.mapNotNull { group ->
            group.first().takeIf { row -> group.all { it == row } }
        }
        val ordered = (keyed + validDate.filter { it.eventId.isBlank() }).asSequence()
            .filter { it.date <= until && it.movement.isNotBlank() && !it.warmup }
            .filter { it.kg.isFinite() && it.kg >= 0 && it.reps >= 0 }
            .sortedWith(compareBy<Work>({it.date},{it.recordedAtMs},{it.eventId},{it.sessionId},{it.movement},
                {it.kg},{it.reps},{it.equipment},{it.reference}))
            .toList()
        val calibrationEvents = policy.calibrations.filter { it.date <= until && it.movement.isNotBlank() &&
            (it.targetKg == null || (it.targetKg.isFinite() && it.targetKg > 0.0)) }
            .sortedWith(compareBy({ it.date },{ it.recordedAtMs },{ it.eventId },{ it.movement },{ it.targetKg }))
        val manual = mutableMapOf<String, RankCalibration13>()
        var nextCalibration = 0
        val days = targets.toMutableSet()
        days += calibrationEvents.map { it.date }
        for (row in ordered) for (offset in listOf(0L,7L,14L,21L,28L)) {
            if (until.toEpochDay() - row.date.toEpochDay() >= offset) days += row.date.plusDays(offset)
        }
        val groups = Muscle.entries.associateWith { mutableListOf<Work>() }
        val peaks = mutableMapOf<Muscle, Int>()
        val returns = mutableMapOf<Muscle, Return13>()
        var bodyPeak: Int? = null
        var cursor = 0
        val output = linkedMapOf<LocalDate, Scores>()
        for (day in days.sorted()) {
            while (nextCalibration < calibrationEvents.size && calibrationEvents[nextCalibration].date <= day) {
                val change = calibrationEvents[nextCalibration++]
                manual[change.movement] = change
            }
            while (cursor < ordered.size && ordered[cursor].date <= day) {
                val row = ordered[cursor++]
                for ((muscle, share) in row.factors) if (share.isFinite() && share > 0.0 && share <= 1.0) {
                    val rows = groups.getValue(muscle)
                    val previous = rows.lastOrNull()?.date
                    if (policy.returnCreditPerSession > 0 && previous != null) {
                        if (effectiveIdle(previous,row.date,muscle,policy) > 14) {
                            val priorFee = Metrics.penalty(effectiveIdle(previous,row.date,muscle,policy))
                            returns[muscle] = Return13(peaks[muscle] ?: 0, priorFee)
                        }
                        val state = returns[muscle]
                        if (state != null) state.sessions += row.sessionId.takeIf { it.isNotBlank() } ?: row.date.toString()
                    }
                    rows += row
                }
            }
            val grades = linkedMapOf<Muscle, Grade>()
            for ((muscle, rows) in groups) {
                if (rows.isEmpty()) continue
                val base = grade(rows, muscle, day, policy, returns[muscle], manual)
                if (base.preDecay >= (returns[muscle]?.oldPeak ?: Int.MAX_VALUE)) returns.remove(muscle)
                val peak = max(peaks[muscle] ?: 0, base.rp)
                peaks[muscle] = peak
                grades[muscle] = base.copy(peak = peak)
            }
            val total = grades.keys.sumOf(::groupWeight)
            val mean = if (total == 0) null else grades.entries.sumOf { (m,v) -> groupWeight(m)*v.rp.toDouble() } / total
            val dispersion = mean?.let { x -> grades.entries.sumOf { (m,v) -> groupWeight(m)*abs(v.rp-x) } / total }
            val body = if (mean == null || dispersion == null) null else (mean - .25*dispersion).roundToInt().coerceIn(0,2099)
            if (body != null) bodyPeak = max(bodyPeak ?: 0,body)
            if (day in targets) output[day] = Scores(grades,body,bodyPeak,mean,dispersion)
        }
        return output
    }

    private class Return13(val oldPeak: Int, val maxCredit: Int, val sessions: MutableSet<String> = mutableSetOf())

    fun groupWeight(m: Muscle): Int = when (m) {
        Muscle.CHEST,Muscle.LATS,Muscle.QUADS,Muscle.HAMS,Muscle.GLUTES,Muscle.BACK -> 2
        else -> 1
    }

    private fun age(from: LocalDate, to: LocalDate): Int =
        ChronoUnit.DAYS.between(from,to).coerceIn(0,Int.MAX_VALUE.toLong()).toInt()

    // Count the union, never the sum, of closed pauses. Last active day never incurs a penalty.
    private fun effectiveIdle(from: LocalDate, to: LocalDate, muscle: Muscle, p: RankPolicy13): Int {
        val a = from.toEpochDay()+1
        val b = to.toEpochDay()
        if (a>b) return 0
        val intervals = p.pauses.asSequence().filter { it.muscle == null || it.muscle == muscle }
            .map { maxOf(a,it.from.toEpochDay()) to minOf(b,it.through?.toEpochDay() ?: b) }
            .filter { (x,y) -> x<=y }.sortedBy { it.first }
        var end = a-1
        var blocked = 0L
        for ((x,y) in intervals) {
            val first = maxOf(x,end+1)
            if (y >= first) blocked += y-first+1
            end = maxOf(end,y)
        }
        return (b-a+1-blocked).coerceIn(0,Int.MAX_VALUE.toLong()).toInt()
    }

    private fun grade(rows: List<Work>, m: Muscle, day: LocalDate, p: RankPolicy13, comeback: Return13?, manual: Map<String, RankCalibration13>): Grade {
        val stimulus = rows.last().date
        val idle = age(stimulus,day)
        val off = effectiveIdle(stimulus,day,m,p)
        val recent = rows.asReversed().takeWhile { age(it.date,day)<7 }
        val load = recent.sumOf { w -> w.factors.getValue(m).coerceAtMost(1.0) *
            when(Attempt(0.0, 0, SetKind.WORK, w.rir, w.rpe).reserve()) {
                4 -> .75
                5 -> .5
                else -> 1.0
            }
        }
        val active = rows.asReversed().takeWhile { age(it.date,day)<28 }.map { age(it.date,day)/7 }.distinct().size
        val eligible = rows.filter { it.strengthEligible && !it.assisted && !it.techniqueViolation && it.reps>0 }
        val values = eligible.groupBy { it.movement }.mapNotNull { (id, exercises) ->
            // Compare only like equipment. One movement can still take at most one slot.
            exercises.groupBy { it.equipment.orEmpty() }.mapNotNull { (_, same) ->
                exercise(id, same, m, stimulus, manual[id])
            }.sortedWith(compareByDescending<Movement13> { it.c.strength }.thenBy { it.c.equipment.orEmpty() }).firstOrNull()
        }
        val strongest = values.sortedWith(compareByDescending<Movement13> { it.c.strength }.thenBy { it.c.movement }).take(3)
        val weights = listOf(5,3,2).take(strongest.size)
        val contributors = strongest.zip(weights).map { (x,w) -> x.c.copy(weight=w.toDouble()/weights.sum()) }
        val strength = Metrics.strength(contributors.associate { it.movement to it.strength }) ?: 0
        val growth = values.mapNotNull { it.growth }.average().let { if(it.isNaN()) 0 else it.roundToInt() }
        val volume = (load.coerceIn(0.0,12.0)/12*2099).roundToInt()
        val freq = (active/4.0*2099).roundToInt()
        val raw = strength*.50 + volume*.20 + freq*.15 + growth*.15
        val cap = (strength/300*300+299).coerceAtMost(2099)
        val before = raw.roundToInt().coerceIn(0,cap)
        val fee = Metrics.penalty(off)
        val credit = comeback?.let { minOf((it.oldPeak-before).coerceAtLeast(0), (cap-before).coerceAtLeast(0),
            it.maxCredit,(p.returnCreditPerSession.toLong()*it.sessions.size).coerceAtMost(2099L).toInt()) } ?: 0
        val floor = minOf(p.floors[m] ?: 0,before)
        val rp = (before+credit-fee).coerceIn(floor,2099)
        // Evidence before the active window cannot affect current fatigue; retain last stimulus
        // when that window is empty so known 100 stays distinguishable from no observations.
        val recoveryRows = recent.ifEmpty { listOf(rows.last()) }
        val recovery = Recovery13.estimate(recoveryRows.map { w -> RecoverySet13(
            eventId=w.eventId, date=w.date, share=w.factors.getValue(m), rir=w.rir, rpe=w.rpe,
            kg=w.kg.takeIf { !w.assisted && w.reps>0 }, reps=w.reps.takeIf { !w.assisted && it>0 }) },
            day, p.recoveryByDate[day] ?: RecoveryContext13())
        return Grade(rp,strength,volume,freq,growth,recovery?.score ?: 100,idle,load,lastStimulus=stimulus,weekSets=recent.size,
            contributors=contributors,weightedRaw=raw,ceiling=cap,penalty=fee,preDecay=before,effectiveIdle=off,
            activeWeeks=active,effectiveFloor=floor,returnCredit=credit,recoveryEstimate=recovery)
    }

    private data class Movement13(val c: RankContribution13, val growth: Double?)
    private fun exercise(id: String, records: List<Work>, group: Muscle, last: LocalDate, manual: RankCalibration13?): Movement13? {
        fun span(w: Work) = age(w.date,last)
        val window = records.filter { span(it)<42 }
        if (window.isEmpty()) return null
        fun maxKg(w: Work) = Metrics.maxKg(w.kg,w.reps)
        val estimates = records.mapNotNull { w -> maxKg(w)?.let { w to it } }
        val maxes = estimates.filter { (w,_) -> span(w)<42 }
        val endurance = window.filter { it.reps>12 || it.kg==0.0 }.maxOfOrNull { it.reps }
        if (maxes.isEmpty()) {
            val top = window.maxBy { minOf(it.reps,30)*sqrt(it.factors.getValue(group).coerceAtMost(1.0)) }
            val power = (minOf(30,top.reps)*20*sqrt(top.factors.getValue(group).coerceAtMost(1.0))).roundToInt()
            return Movement13(RankContribution13(id,power,endurance,0.0,null,Calibration13.ENDURANCE,top.equipment,top.bodyMassKg),null)
        }
        val target = if (manual != null) manual.targetKg else records.last().reference?.takeIf { it.isFinite() && it>0 }
        // First observation uses the original relative 600 point calibration; a target means 1500 at that kg.
        val first = estimates.first().second
        val base = target ?: (2.5*first)
        fun power(pair: Pair<Work,Double>) = (pair.second/base*1500*sqrt(pair.first.factors.getValue(group).coerceAtMost(1.0))).coerceIn(0.0,2099.0)
        val best = maxes.maxBy(::power)
        val current = estimates.filter { (w,_) -> span(w)<28 }
        val previous = estimates.filter { (w,_) -> span(w) in 28..55 }.maxOfOrNull { it.second }
        // No earlier period: use earliest observed baseline, but only compare *later* observations to it.
        val reference = previous ?: first
        val comparison = if (previous != null) current else current.filter { it != estimates.first() }
        val growth = current.takeIf { it.isNotEmpty() }?.let {
            (comparison.maxOfOrNull { it.second }?.let { (it/reference-1.0)*5000.0 } ?: 0.0).coerceIn(0.0,2099.0)
        }
        return Movement13(RankContribution13(id,power(best).roundToInt(),endurance,0.0,best.second,
            if(target == null) Calibration13.PERSONAL else Calibration13.MANUAL,best.first.equipment,best.first.bodyMassKg),growth)
    }
}
