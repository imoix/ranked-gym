package dev.rankedgym

enum class LoadKind15(
    val withMass: Boolean = false,
    val withReps: Boolean = false,
    val withTime: Boolean = false,
    val withDistance: Boolean = false,
) {
    EXTERNAL(withMass = true, withReps = true),
    BODYWEIGHT(withReps = true),
    BODY_PLUS_EXTERNAL(withMass = true, withReps = true),
    COUNTERWEIGHT(withMass = true, withReps = true),
    BAND(withReps = true),
    HOLD(withTime = true),
    DISTANCE(withDistance = true),
    WEIGHT_AND_TIME(withMass = true, withTime = true),
    WEIGHT_AND_DISTANCE(withMass = true, withDistance = true),
}

enum class MassUnit15(val kgPerUnit: Double) { KG(1.0), LB(0.45359237) }
enum class MassEntry15 { EQUIPMENT, PER_DUMBBELL, PAIR_TOTAL }
enum class DistanceUnit15(val metresPerUnit: Double) { M(1.0), KM(1000.0) }

/**
 * One physical set observation, using the entered units and written values.
 * The total of two equal dumbbells normalizes to the weight of one for historical comparison.
 * Alternation describes how reps were recorded, never doubles mass or feeds a guessed 1RM.
 */
data class TypedLoad15(
    val kind: LoadKind15,
    val mass: Double? = null,
    val massUnit: MassUnit15? = null,
    val entry: MassEntry15? = null,
    val reps: Int? = null,
    val seconds: Int? = null,
    val distance: Double? = null,
    val distanceUnit: DistanceUnit15? = null,
    val band: String? = null,
    val arms: Arms? = null,
) {
    fun validate() {
        if (kind.withMass) {
            val weight = requireNotNull(mass)
            val unit = requireNotNull(massUnit)
            require(entry != null && weight.isFinite() && weight > 0.0 &&
                weight * unit.kgPerUnit <= 2000.0 + 1e-9)
            if (kind == LoadKind15.COUNTERWEIGHT) require(entry == MassEntry15.EQUIPMENT)
        } else require(mass == null && massUnit == null && entry == null)
        require(arms == null || entry != null && entry != MassEntry15.EQUIPMENT)
        if (kind.withReps) require(reps != null && reps in 1..999) else require(reps == null)
        if (kind.withTime) require(seconds != null && seconds in 1..86400) else require(seconds == null)
        if (kind.withDistance) {
            val amount = requireNotNull(distance)
            val unit = requireNotNull(distanceUnit)
            require(amount.isFinite() && amount > 0.0 && amount * unit.metresPerUnit <= 1e9 + 1e-6)
        } else require(distance == null && distanceUnit == null)
        if (kind == LoadKind15.BAND) {
            val name = requireNotNull(band)
            require(name.isNotBlank() && name.length <= 80 && name.none(Char::isISOControl))
        } else require(band == null)
    }

    fun inMassUnit(unit: MassUnit15): TypedLoad15 {
        validate()
        val value = requireNotNull(mass)
        return copy(mass = value * requireNotNull(massUnit).kgPerUnit / unit.kgPerUnit, massUnit = unit)
    }

    fun inMassEntry(basis: MassEntry15): TypedLoad15 {
        validate()
        val value = requireNotNull(mass)
        val previous = requireNotNull(entry)
        require((basis == MassEntry15.EQUIPMENT) == (previous == MassEntry15.EQUIPMENT))
        if (basis == previous) return this
        return copy(mass = if (basis == MassEntry15.PAIR_TOTAL) value * 2.0 else value / 2.0, entry = basis)
            .also(TypedLoad15::validate)
    }

    fun distanceMetres(): Double? =
        if (kind.withDistance) requireNotNull(distance) * requireNotNull(distanceUnit).metresPerUnit else null

    fun strengthKg(): Double? =
        if (kind != LoadKind15.EXTERNAL) null
        else requireNotNull(mass) * requireNotNull(massUnit).kgPerUnit /
            if (entry == MassEntry15.PAIR_TOTAL) 2.0 else 1.0

    /** Bodyweight reps can contribute endurance; their mass is not treated as kg lifted. */
    fun canRankStrength() = kind in setOf(LoadKind15.EXTERNAL, LoadKind15.BODYWEIGHT, LoadKind15.BODY_PLUS_EXTERNAL)
}

