package dev.rankedgym

import kotlin.math.roundToInt

/** The two coefficient categories published in the equation, not inferred from name or identity. */
enum class EerSex20 { MALE, FEMALE }
enum class EerActivity20 { INACTIVE, LOW_ACTIVE, ACTIVE, VERY_ACTIVE }
enum class EerBlock20 { CONSENT, SCOPE, AGE, MISSING, INPUT }

/** Transient adult maintenance inputs only. No deficit, macro split or trend adjustment. */
data class MaintenanceInput20(
    val ageYears: Int? = null,
    val sex: EerSex20? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val activity: EerActivity20? = null,
    val optedIn: Boolean = false,
    val adultMaintenanceScope: Boolean = false,
)

sealed interface MaintenancePreview20 {
    data class Estimate(val kcal: Double) : MaintenancePreview20 {
        val roundedKcal: Int get() = kcal.roundToInt()
    }
    data class Unavailable(val reason: EerBlock20) : MaintenancePreview20
}

/** NASEM 2023 Dietary Reference Intakes for Energy, Table 5-16 (adults 19+).
 * A population estimate for maintenance, not a medical prescription or a resting-energy estimate.
 * The app opts out of clinical/special life-stage use and rejects implausible or unit-misread inputs.
 */
object MaintenanceEer20 {
    private data class Coefficients(val intercept: Double, val height: Double, val mass: Double)
    private val male = mapOf(
        EerActivity20.INACTIVE to Coefficients(753.07, 6.50, 14.10),
        EerActivity20.LOW_ACTIVE to Coefficients(581.47, 8.30, 14.94),
        EerActivity20.ACTIVE to Coefficients(1004.82, 6.52, 15.91),
        EerActivity20.VERY_ACTIVE to Coefficients(-517.88, 15.61, 19.11),
    )
    private val female = mapOf(
        EerActivity20.INACTIVE to Coefficients(584.90, 5.72, 11.71),
        EerActivity20.LOW_ACTIVE to Coefficients(575.77, 6.60, 12.14),
        EerActivity20.ACTIVE to Coefficients(710.25, 6.54, 12.34),
        EerActivity20.VERY_ACTIVE to Coefficients(511.83, 9.07, 12.56),
    )

    fun preview(input: MaintenanceInput20): MaintenancePreview20 {
        if (!input.optedIn) return MaintenancePreview20.Unavailable(EerBlock20.CONSENT)
        if (!input.adultMaintenanceScope) return MaintenancePreview20.Unavailable(EerBlock20.SCOPE)
        fun missing() = MaintenancePreview20.Unavailable(EerBlock20.MISSING)
        val age = input.ageYears ?: return missing()
        if (age !in 19..120) return MaintenancePreview20.Unavailable(EerBlock20.AGE)
        val cm = input.heightCm ?: return missing()
        val kg = input.weightKg ?: return missing()
        val sex = input.sex ?: return missing()
        val activity = input.activity ?: return missing()
        // Narrow app input guard for gross unit errors; not the clinical limits of the source.
        if (!cm.isFinite() || cm !in 120.0..220.0 || !kg.isFinite() || kg !in 35.0..250.0)
            return MaintenancePreview20.Unavailable(EerBlock20.INPUT)
        val formula = (if (sex == EerSex20.MALE) male else female).getValue(activity)
        val ageCost = if (sex == EerSex20.MALE) 10.83 else 7.01
        val value = formula.intercept - ageCost * age + formula.height * cm + formula.mass * kg
        return if (value.isFinite() && value > 0.0) MaintenancePreview20.Estimate(value)
            else MaintenancePreview20.Unavailable(EerBlock20.INPUT)
    }

}
