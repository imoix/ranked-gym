package dev.rankedgym

internal enum class SetupStep14(val key: String, val fields: Set<String> = emptySet()) {
    LANGUAGE("language"),
    BASIC("basic", setOf("name", "age", "sex")),
    BODY("body", setOf("height", "weight")),
    GOALS("goals", setOf("goal", "experience", "limitations")),
    MEASURE("measure"),
    TRAINING("training"),
    DAILY("daily"),
    REVIEW("review");

    companion object {
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: LANGUAGE
    }
}

internal fun Profile14.setupValues14(): Map<String, String> = mapOf(
    "name" to name.orEmpty(),
    "age" to ageYears?.toString().orEmpty(),
    "sex" to sex.orEmpty(),
    "height" to heightCm?.toString().orEmpty(),
    "weight" to weightKg?.toString().orEmpty(),
    "goal" to goal?.toString().orEmpty(),
    "experience" to experienceMonths?.toString().orEmpty(),
    "limitations" to limitations.orEmpty(),
)

private val setupDecimalPattern14 = Regex("""(?:[0-9]{1,6}(?:[.,][0-9]{1,3})?|[.,][0-9]{1,3})""")

internal fun setupDecimal14(input: String): Double? =
    input.trim().takeIf(setupDecimalPattern14::matches)?.replace(',', '.')?.toDoubleOrNull()?.takeIf(Double::isFinite)

internal fun setupFieldValid14(key: String, raw: String): Boolean {
    val value = raw.trim()
    if (value.isEmpty()) return true
    return when (key) {
        "name" -> value.length <= 80
        "age" -> (value.toIntOrNull() ?: -1) in 1..120
        "sex" -> value in setOf("female", "male", "other", "prefer_not")
        "height" -> (setupDecimal14(value) ?: -1.0) in 30.0..300.0
        "weight" -> (setupDecimal14(value) ?: -1.0) in 0.1..1000.0
        "goal" -> (value.toIntOrNull() ?: -1) in 0..4
        "experience" -> (value.toIntOrNull() ?: -1) in 0..1200
        "limitations" -> value.length <= 1000
        else -> false
    }
}

/** Missing keys are untouched. Explicitly blank edits clear nullable values only on accept. */
internal fun Profile14.applySetupFields14(step: SetupStep14, draft: Map<String, String>): Profile14 {
    val edits = draft.filterKeys { it in step.fields }
    require(edits.all { (key, value) -> setupFieldValid14(key, value) })
    fun text(key: String, old: String?) =
        if (key in edits) edits.getValue(key).trim().takeIf(String::isNotEmpty) else old
    fun integer(key: String, old: Int?) =
        if (key in edits) edits.getValue(key).trim().toIntOrNull() else old
    fun decimal(key: String, old: Double?) =
        if (key in edits) setupDecimal14(edits.getValue(key)) else old
    return copy(
        name = text("name", name),
        ageYears = integer("age", ageYears),
        sex = text("sex", sex),
        heightCm = decimal("height", heightCm),
        weightKg = decimal("weight", weightKg),
        goal = integer("goal", goal),
        experienceMonths = integer("experience", experienceMonths),
        limitations = text("limitations", limitations),
    )
}

/** Existing values stay out of first-run prompts, but explicit review edits reveal them. */
internal fun openSetupFields14(
    step: SetupStep14,
    profile: Profile14,
    revisit: Boolean,
    draft: Map<String, String>,
): Set<String> {
    if (revisit) return step.fields
    val saved = profile.setupValues14()
    return step.fields.filterTo(linkedSetOf()) { saved[it].isNullOrBlank() || it in draft }
}

internal fun nextSetupStep14(
    step: SetupStep14,
    profile: Profile14,
    draft: Map<String, String>,
    fromReview: Boolean,
): SetupStep14 {
    if (fromReview) return SetupStep14.REVIEW
    return SetupStep14.entries.drop(step.ordinal + 1)
        .firstOrNull { it.fields.isEmpty() || openSetupFields14(it, profile, false, draft).isNotEmpty() }
        ?: SetupStep14.REVIEW
}

internal fun previousSetupStep14(step: SetupStep14, visited: Set<String>): SetupStep14 =
    SetupStep14.entries.take(step.ordinal).lastOrNull { it.key in visited }
        ?: SetupStep14.entries.getOrNull((step.ordinal - 1).coerceAtLeast(0))
        ?: SetupStep14.LANGUAGE
