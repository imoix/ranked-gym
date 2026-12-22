package dev.rankedgym

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val RANK_FORMULA_VERSION = 13
private const val MAX_MILLIS = 253402300799999L

/** Immutable contextual facts, not another copy of reps/weight or a source of truth for RP.
 * Version 4 never recorded a time zone, so migration freezes the device zone ONCE and marks it
 * inferred. Daily history is keyed by the session date even for long or rescheduled sessions. */
@Serializable
data class RecordedRankContext(
    val format: Int = 1,
    val movement: String,
    val primary: String,
    val factors: Map<String, Double>,
    val zone: String,
    val inferredZone: Boolean,
    val equipment: String? = null,
    val bodyMassKg: Double? = null,
    val referenceKg: Double? = null,
    val movementRevision: Int? = null,
    val subgroupFactors: Map<String,Double> = emptyMap(),
) {
    fun checked(): RecordedRankContext {
        require(format in 1..2 && movement.isNotBlank() && movement.length <= 200)
        if(format == 1) require(movementRevision == null && subgroupFactors.isEmpty())
        else require(movementRevision != null && movementRevision >= 0)
        require(Muscle.entries.any { it.name == primary })
        require(factors[primary] == 1.0 && factors.all { (k,v) ->
            Muscle.entries.any { it.name == k } && v.isFinite() && v > 0.0 && v <= 1.0
        })
        if (format == 2) impact15()
        require(runCatching { ZoneId.of(zone) }.isSuccess)
        require(bodyMassKg == null || bodyMassKg.isFinite() && bodyMassKg > 0 && bodyMassKg <= 1000)
        require(referenceKg == null || referenceKg.isFinite() && referenceKg in 0.1..2000.0)
        return this
    }

    fun impact15() = MuscleImpact15(Muscle.valueOf(primary),
        factors.mapKeys { Muscle.valueOf(it.key) }, subgroupFactors)
}

private fun Effort.stableMovement(): String =
    movementId?.takeIf { it.isNotBlank() }
        ?: ("legacy:" + muscle.name + ":" + name.trim().lowercase(Locale.ROOT))

private fun number(prefs: Map<String,String>, key: String, min: Double, max: Double) =
    prefs[key]?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it in min..max }

private fun Effort.context(prefs: Map<String,String>, zone: String, inferred: Boolean,
    version: MovementRevision15? = null): RecordedRankContext {
    val m = version?.asMovement() ?: movement()
    val impact = version?.impact()
    return RecordedRankContext(
        format = if (version == null) 1 else 2,
        movement = stableMovement(), primary = muscle.name,
        factors = (impact?.groups ?: (m?.extra.orEmpty() + (muscle to 1.0)))
            .filterValues { it.isFinite() && it > 0 }
            .mapKeys { it.key.name }.toSortedMap(),
        zone = zone, inferredZone = inferred, equipment = m?.equipment,
        movementRevision = version?.number, subgroupFactors = impact?.subgroups.orEmpty().toSortedMap(),
        bodyMassKg = number(prefs, "weight", 0.1, 1000.0),
        referenceKg = number(prefs, "target:" + name, 0.1, 2000.0)
    ).checked()
}

internal fun Effort.freezeRank(prefs: Map<String,String>, zone: String, inferred: Boolean): Effort {
    val previous = rankContext?.let { Json.decodeFromString<RecordedRankContext>(it).checked() }
    if (previous != null && previous.movement == stableMovement() && previous.primary == muscle.name) return this
    val ctx = context(prefs, previous?.zone ?: rankZone ?: zone, previous?.inferredZone ?: (inferred || rankZone != null))
    return copy(rankZone = ctx.zone, rankContext = Json.encodeToString(ctx))
}

private fun Effort.readRank15() =
    rankContext?.let { Json.decodeFromString<RecordedRankContext>(it).checked() }

fun Effort.frozenImpact15(): MuscleImpact15 =
    readRank15()?.impact15() ?: context(emptyMap(),rankZone ?: "UTC",true).impact15()

/** A new set captures one active card revision. An edit stays attached to the original immutable
 * impact; only an explicit movement identity change captures a different revision. Before alpha15
 * neither the measurement unit nor side was known; never infer them from legacy values or Arms. */
internal fun Effort.prepareRank15(previous:Effort?, prefs:Map<String,String>, zone:String):Effort {
    validateLoad15()
    validateStructure16()
    require(previous == null || previous.session == session) { "Effort cannot change sessions" }
    require(previous?.typedLoadJson == null || typedLoadJson != null || complex16Json != null) { "Typed load cannot be silently removed" }
    if (previous != null && previous.stableMovement() == stableMovement() && previous.muscle == muscle) {
        val frozen = previous.freezeRank(prefs,zone,true)
        return copy(rankZone = frozen.rankZone,rankContext = frozen.rankContext,movementRevision = frozen.movementRevision)
    }
    val book = decodeBook(prefs["library"])
    val rev = movementId?.let { id -> book.revision(id, if(previous == null) movementRevision else null) }
    require(movementRevision == null || rev != null) { "Unknown movement revision" }
    val base = copy(muscle = rev?.muscle ?: muscle,movementRevision = rev?.number)
    val captured = base.context(prefs,previous?.rankZone ?: rankZone ?: zone, false, rev)
    return base.copy(rankZone = captured.zone,rankContext = Json.encodeToString(captured))
}

/** Use one local day per session, even when sets were recorded on opposite sides of a time-zone change. */
fun Session.rankDiaryZone(rows: List<Effort> = emptyList()): ZoneId =
    ZoneId.of(diaryZone ?: rows.asSequence().filter { it.session == id && it.rankZone != null }
        .minWithOrNull(compareBy<Effort> { it.recorded }.thenBy { it.id })?.rankZone ?: ZoneId.systemDefault().id)

internal fun Effort.validateRank() {
    require(rankZone == null || runCatching { ZoneId.of(rankZone) }.isSuccess)
    require(movementRevision == null || movementRevision >= 0 && movementId != null)
    val frozen = readRank15()
    if (frozen != null) {
        require(rankZone == null || rankZone == frozen.zone)
        require(frozen.primary == muscle.name && frozen.movement == stableMovement())
    }
    require(frozen?.movementRevision == movementRevision)
    validateLoad15()
    validateStructure16()
}

/** A calculation never depends on the current zone, preference, catalog ordering or cache state.
 * Legacy fallback only applies before first upgrade/backfill; persisted rows contain their facts. */
fun State.rankWork(legacyTargets: Map<String,Double> = emptyMap()): List<Work> {
    val finished = history.associateBy { it.id }
    val recordedBySession = sets.groupBy { it.session }
    val zones = finished.mapValues { (id,session) -> session.rankDiaryZone(recordedBySession[id].orEmpty()) }
    return complete.asSequence().mapNotNull { e ->
        val session = finished[e.session] ?: return@mapNotNull null
        if (e.recorded !in 0..MAX_MILLIS || e.kg !in 0.0..2000.0 ||
            (e.typedLoadJson == null && e.complex16Json == null && e.reps !in 1..999) ||
            (e.typedLoadJson != null && !e.hasValidLoad15()) ||
            (e.complex16Json != null && runCatching { e.validateStructure16() }.isFailure)) return@mapNotNull null
        val c = e.readRank15()
            ?: e.context(legacyTargets.map { ("target:" + it.key) to it.value.toString() }.toMap(),
                e.rankZone ?: "UTC", true)
        Work(movement = c.movement, date = Instant.ofEpochMilli(session.started).atZone(zones.getValue(session.id)).toLocalDate(),
            kg = e.rankKg15(), reps = if(e.complex16Json == null) e.repCount() else 0, rir = e.rir, factors = c.factors.mapKeys { Muscle.valueOf(it.key) },
            reference = c.referenceKg, strengthEligible = e.eligible() && !e.assisted && !e.techniqueViolation,
            eventId = e.id, sessionId = e.session, recordedAtMs = e.recorded, zoneId = c.zone,
            rpe = e.rpe, assisted = e.assisted || e.movementId == "rg117" ||
                e.typedLoad15()?.kind == LoadKind15.COUNTERWEIGHT, techniqueViolation = e.techniqueViolation,
            equipment = c.equipment, bodyMassKg = c.bodyMassKg,
            impact15 = if(c.format == 2) c.impact15() else null, side15 = e.side15 ?: TrainingSide15.UNSPECIFIED)
    }.sortedWith(compareBy<Work> { it.recordedAtMs }.thenBy { it.eventId }).toList()
}

@Serializable @Entity
data class RankCalibrationRecord(@PrimaryKey val id: String, val movementId: String, val atMs: Long,
    val zoneId: String, val referenceKg: Double?) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 128 && movementId.isNotBlank() && movementId.length <= 200)
        require(atMs in 0..MAX_MILLIS && runCatching { ZoneId.of(zoneId) }.isSuccess)
        require(referenceKg == null || referenceKg.isFinite() && referenceKg in 0.1..2000.0)
    }
}

@Serializable @Entity
data class RankObservationRecord(@PrimaryKey val id: String, val day: String, val groupId: String?,
    val trainingMonths: Int?, val sleepMinutes: Int?, val selfRating: Int?) {
    fun validate() {
        require(LocalDate.parse(day).toString() == day && id == key(day,groupId))
        require(groupId == null || Muscle.entries.any { it.name == groupId })
        require(trainingMonths != null || sleepMinutes != null || selfRating != null)
        require(trainingMonths == null || trainingMonths in 0..1200)
        require(sleepMinutes == null || sleepMinutes in 0..1440)
        require(selfRating == null || selfRating in 0..100)
    }
    companion object { fun key(day:String,groupId:String?) = day + ":" + (groupId ?: "ALL") }
}

fun State.recoveryContext13(group: Muscle, on: LocalDate): RecoveryContext13 {
    // Day-based self-report never carries yesterday's sleep/readiness into another day.
    val known = observations.filter { LocalDate.parse(it.day) <= on && (it.groupId == null || it.groupId == group.name) }
        .sortedWith(compareBy<RankObservationRecord> { LocalDate.parse(it.day) }.thenBy { it.groupId != null }.thenBy { it.id })
    val sameDay = known.filter { it.day == on.toString() }
    return RecoveryContext13(trainingMonths = known.lastOrNull { it.trainingMonths != null }?.trainingMonths,
        sleepMinutes = sameDay.lastOrNull { it.sleepMinutes != null }?.sleepMinutes,
        selfRating = sameDay.lastOrNull { it.selfRating != null }?.selfRating)
}

@Serializable @Entity
data class RankPauseRecord(@PrimaryKey val id: String, val startDay: String, val endDay: String?, val groupId: String? = null) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 128)
        val start = LocalDate.parse(startDay)
        require(endDay == null || LocalDate.parse(endDay) >= start)
        require(groupId == null || Muscle.entries.any { it.name == groupId })
    }
}

@Serializable @Entity
data class RankFloorRecord(@PrimaryKey val groupId: String, val rp: Int) {
    fun validate() = require(Muscle.entries.any { it.name == groupId } && rp in 0..2099)
}

@Serializable @Entity
data class RankOptionsRecord(@PrimaryKey val slot: Int = 0, val returnCreditPerSession: Int = 0) {
    fun validate() = require(slot == 0 && returnCreditPerSession in 0..2099)
}

fun State.rankPolicy13() = RankPolicy13(
    pauses = pauseFacts.map { RankPause13(LocalDate.parse(it.startDay), it.endDay?.let(LocalDate::parse), it.groupId?.let(Muscle::valueOf)) },
    floors = floorFacts.associate { Muscle.valueOf(it.groupId) to it.rp },
    returnCreditPerSession = rankOptions.returnCreditPerSession,
    calibrations = calibrationFacts.map { RankCalibration13(it.movementId, Instant.ofEpochMilli(it.atMs).atZone(ZoneId.of(it.zoneId)).toLocalDate(), it.referenceKg, it.id, it.atMs) },
)

/** Derived cache only. Unrated groups/body are represented by null RP, never a guessed zero. */
@Entity(primaryKeys = ["formulaVersion", "day", "groupId"])
data class RankSnapshotRow(val formulaVersion: Int, val day: String, val groupId: String, val rp: Int?, val reason: String)

internal fun Scores.rows(day: LocalDate, reason: String): List<RankSnapshotRow> =
    (Muscle.entries.map { it.name to groups[it]?.rp } + ("BODY" to body)).map { (id, points) ->
        RankSnapshotRow(RANK_FORMULA_VERSION, day.toString(), id, points, reason)
    }
