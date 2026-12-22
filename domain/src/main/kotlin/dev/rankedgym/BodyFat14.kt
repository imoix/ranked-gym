package dev.rankedgym

/** Stable IDs (`.name`) and version belong to the saved measurement, not to the current profile. */
enum class BodyFatMethod14(val version: Int, val estimated: Boolean, val supportedAges: IntRange?) {
    MANUAL(1, false, null),
    DEURENBERG(1, true, 18..83),
    RFM(1, true, 20..69),
}

/** Coefficient category from the selected study. Leave unknown rather than inferring it. */
enum class BodyFatSex14 { MALE, FEMALE }

enum class BodyFatField14 { AGE, SEX, HEIGHT, WEIGHT, WAIST, MANUAL_PERCENT }
enum class BodyFatIssue14 { MISSING_FIELDS, UNSUPPORTED_AGE, INVALID_INPUT, OUTSIDE_MODEL_RANGE }

/** All lengths are cm, mass is kg, age is completed years on the observation date.
 * Manual percent is a number like 23.5, not the fraction 0.235.
 * For RFM, waist must use the NHANES upper lateral right ilium site. */
data class BodyFatInput14(
    val ageYears: Int? = null,
    val sex: BodyFatSex14? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val waistCm: Double? = null,
    val manualPercent: Double? = null,
)

sealed interface BodyFatResult14 {
    data class Valid(val percent: Double, val method: BodyFatMethod14, val version: Int) : BodyFatResult14
    data class Invalid(val issue: BodyFatIssue14, val fields: Set<BodyFatField14>) : BodyFatResult14
}

/** Whole-body percentage estimate only. Not a clinical measurement, goal, or subcutaneous percent.
 * Nothing reads or overwrites a saved measurement, supplies a default sex, or converts another method.
 * References, applicability and acceptance examples: docs/formulas/alpha14-body-fat.md. */
object BodyFat14 {
    fun estimate(method: BodyFatMethod14, input: BodyFatInput14): BodyFatResult14 = with(input) {
        if (method == BodyFatMethod14.MANUAL) {
            val manual = manualPercent ?: return invalid(BodyFatIssue14.MISSING_FIELDS, BodyFatField14.MANUAL_PERCENT)
            return if (manual.isPercent()) valid(method, manual)
                else invalid(BodyFatIssue14.INVALID_INPUT, BodyFatField14.MANUAL_PERCENT)
        }

        if (ageYears != null && ageYears !in requireNotNull(method.supportedAges))
            return invalid(BodyFatIssue14.UNSUPPORTED_AGE, BodyFatField14.AGE)
        val other = when (method) {
            BodyFatMethod14.DEURENBERG -> BodyFatField14.WEIGHT
            BodyFatMethod14.RFM -> BodyFatField14.WAIST
            BodyFatMethod14.MANUAL -> error("Manual is handled independently")
        }
        val measure = if (method == BodyFatMethod14.DEURENBERG) weightKg else waistCm
        val missing = buildSet {
            if (ageYears == null) add(BodyFatField14.AGE)
            if (sex == null) add(BodyFatField14.SEX)
            if (heightCm == null) add(BodyFatField14.HEIGHT)
            if (measure == null) add(other)
        }
        if (ageYears == null || sex == null || heightCm == null || measure == null)
            return BodyFatResult14.Invalid(BodyFatIssue14.MISSING_FIELDS, missing)

        val malformed = buildSet {
            // Deliberately wide entry guards, to catch missing, broken or mixed units.
            if (!heightCm.isFinite() || heightCm !in 50.0..300.0) add(BodyFatField14.HEIGHT)
            if (!measure.isFinite() || measure <= 0.0 ||
                method == BodyFatMethod14.RFM && measure !in 20.0..400.0) add(other)
        }
        if (malformed.isNotEmpty()) return BodyFatResult14.Invalid(BodyFatIssue14.INVALID_INPUT, malformed)

        val percent = when (method) {
            BodyFatMethod14.DEURENBERG -> {
                val heightM = heightCm / 100.0
                val bmi = measure / (heightM * heightM)
                if (bmi !in 13.9..40.9)
                    return invalid(BodyFatIssue14.OUTSIDE_MODEL_RANGE, BodyFatField14.HEIGHT, other)
                val maleCode = if (sex == BodyFatSex14.MALE) 1.0 else 0.0
                1.20 * bmi + 0.23 * ageYears - 10.8 * maleCode - 5.4
            }
            BodyFatMethod14.RFM -> {
                val femaleCode = if (sex == BodyFatSex14.FEMALE) 1.0 else 0.0
                64.0 - 20.0 * (heightCm / measure) + 12.0 * femaleCode
            }
            BodyFatMethod14.MANUAL -> error("Manual is handled independently")
        }
        if (percent.isPercent()) valid(method, percent)
        else invalid(BodyFatIssue14.OUTSIDE_MODEL_RANGE, BodyFatField14.HEIGHT, other)
    }

    private fun Double.isPercent(): Boolean = isFinite() && this > 0.0 && this < 100.0
    private fun valid(method: BodyFatMethod14, percent: Double) =
        BodyFatResult14.Valid(percent, method, method.version)
    private fun invalid(issue: BodyFatIssue14, vararg fields: BodyFatField14) =
        BodyFatResult14.Invalid(issue, fields.toSet())
}
