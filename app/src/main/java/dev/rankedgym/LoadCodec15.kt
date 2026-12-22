package dev.rankedgym

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Versioned JSON field on Effort. Old typedLoadJson=null retains all original semantics. */
@Serializable
private data class LoadPayload15(
    val version: Int = 1,
    val kind: String,
    val mass: Double? = null,
    val massUnit: String? = null,
    val entry: String? = null,
    val reps: Int? = null,
    val seconds: Int? = null,
    val distance: Double? = null,
    val distanceUnit: String? = null,
    val band: String? = null,
    val arms: String? = null,
)

private val loadJson15 = Json { encodeDefaults = true; explicitNulls = false }

fun encodeTypedLoad15(load: TypedLoad15): String {
    load.validate()
    return loadJson15.encodeToString(LoadPayload15(
        kind = load.kind.name, mass = load.mass, massUnit = load.massUnit?.name, entry = load.entry?.name,
        reps = load.reps, seconds = load.seconds, distance = load.distance,
        distanceUnit = load.distanceUnit?.name, band = load.band, arms = load.arms?.name,
    ))
}

fun decodeTypedLoad15(json: String): TypedLoad15 {
    require(json.length <= 2048)
    val row = loadJson15.decodeFromString<LoadPayload15>(json)
    require(row.version == 1)
    return TypedLoad15(LoadKind15.valueOf(row.kind), row.mass, row.massUnit?.let(MassUnit15::valueOf),
        row.entry?.let(MassEntry15::valueOf), row.reps, row.seconds, row.distance,
        row.distanceUnit?.let(DistanceUnit15::valueOf), row.band, row.arms?.let(Arms::valueOf))
        .also(TypedLoad15::validate)
}

fun Effort.typedLoad15(): TypedLoad15? = typedLoadJson?.let(::decodeTypedLoad15)

fun Effort.withLoad15(load: TypedLoad15): Effort {
    val raw = encodeTypedLoad15(load)
    val nextKind = when {
        warmup || kind == SetKind.WARMUP -> SetKind.WARMUP
        load.kind == LoadKind15.HOLD -> SetKind.HOLD
        kind == SetKind.HOLD -> SetKind.WORK
        else -> kind
    }
    return copy(kg = load.strengthKg() ?: 0.0, reps = load.reps ?: 0, arms = load.arms,
        kind = nextKind, warmup = nextKind == SetKind.WARMUP, typedLoadJson = raw)
}

/** Strictly reject mismatches instead of silently preferring stale compatibility fields. */
fun Effort.validateLoad15() {
    val load = typedLoad15() ?: return
    require(kg == (load.strengthKg() ?: 0.0) && reps == (load.reps ?: 0) && arms == load.arms)
    require(warmup == (kind == SetKind.WARMUP))
    require(warmup || (kind == SetKind.HOLD) == (load.kind == LoadKind15.HOLD))
}

fun Effort.hasValidLoad15(): Boolean = runCatching { validateLoad15() }.isSuccess

fun Effort.rankKg15(): Double = if (typedLoadJson == null) kg else typedLoad15()?.strengthKg() ?: 0.0
fun Effort.rankReps15(): Int =
    if (typedLoadJson == null) (if (kind == SetKind.HOLD) 0 else reps) else typedLoad15()?.reps ?: 0
fun Effort.loadStrength15(): Boolean = typedLoad15()?.canRankStrength() ?: true

fun Effort.holdSeconds15(): Int? =
    if (warmup) null
    else if (typedLoadJson == null) reps.takeIf { kind == SetKind.HOLD && it > 0 }
    else typedLoad15()?.takeIf { it.kind == LoadKind15.HOLD }?.seconds
