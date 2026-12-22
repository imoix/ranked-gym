package dev.rankedgym

import kotlinx.serialization.Serializable

/** Undated profile stays distinct from actual (dated) measurements in Room. */
@Serializable
data class Profile14(
    val name: String? = null,
    val ageYears: Int? = null,
    val sex: String? = null,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val goal: Int? = null,
    val experienceMonths: Int? = null,
    val limitations: String? = null,
)

@Serializable
data class ProfileSettings14(
    val english: Boolean = false,
    val calorieGoal: Int = 0,
    val waterGoalMl: Int = 0,
    val glassMl: Int = 250,
    val restSeconds: Int = 90,
    val useRpe: Boolean = false,
    val facility: String? = null,
    val initMode: String? = null,
    val dietMode: String? = null,
    val supplementNotes: String? = null,
    val theme: String? = null,
    val notificationCategories: Set<String> = setOf("rest"),
    val wearInterest: Boolean = false,
    val homeEquip: Set<String> = emptySet(),
    val exercisePreferences: Map<String, String> = emptyMap(),
    val appearance26: AppearanceDisk26? = null,
)

@Serializable
data class OnboardingState14(
    val step: String = "language",
    val complete: Boolean = false,
    val draft: Map<String, String> = emptyMap(),
    val visitedKeys: Set<String> = emptySet(),
    val skippedKeys: Set<String> = emptySet(),
    val returnToReview: Boolean = false,
)

private val keyPattern14 = Regex("[a-zA-Z][a-zA-Z0-9._:-]{0,63}")
internal val onboardingLegacyPatchKeys14 = setOf("plan", "priorPlan", "schedule", "rack")

@Serializable
data class ProfileState14(
    val profile: Profile14 = Profile14(),
    val settings: ProfileSettings14 = ProfileSettings14(),
    val onboarding: OnboardingState14 = OnboardingState14(),
) {
    fun validate(): ProfileState14 {
        with(profile) {
            require(name == null || name.length <= 128)
            require(ageYears == null || ageYears in 1..120)
            require(sex == null || sex in setOf("female", "male", "other", "prefer_not"))
            require(heightCm == null || heightCm.isFinite() && heightCm in 1.0..300.0)
            require(weightKg == null || weightKg.isFinite() && weightKg in 0.1..1000.0)
            require(goal == null || goal in 0..4)
            require(experienceMonths == null || experienceMonths in 0..1200)
            require(limitations == null || limitations.length <= 1000)
        }
        with(settings) {
            require(calorieGoal in 0..50_000 && waterGoalMl in 0..50_000)
            require(glassMl in 1..2000 && restSeconds in 1..3600)
            require(facility == null || facility in setOf("gym","home"))
            require(initMode == null || initMode in setOf("ppl","free","manual","import"))
            require(dietMode == null || dietMode == "manual")
            require(supplementNotes == null || supplementNotes.length <= 500)
            require(theme == null || theme in setOf("glass","solid"))
            appearance26?.validate()
            require(notificationCategories.all { it == "rest" })
            require(homeEquip.all { it in setOf("B","D","S","P","C","W","M","R","PU") })
            require(exercisePreferences.size <= 500 && exercisePreferences.all { (k,v) ->
                keyPattern14.matches(k) && v in setOf("preferred","avoid")
            })
        }
        with(onboarding) {
            require(keyPattern14.matches(step))
            require(draft.size <= 32 && draft.all { (k,v) -> keyPattern14.matches(k) && v.length <= 1000 })
            require(visitedKeys.size <= 32 && visitedKeys.all(keyPattern14::matches))
            require(skippedKeys.size <= 32 && skippedKeys.all(keyPattern14::matches))
        }
        return this
    }

    internal fun mirrors() = mapOf(
        "name" to profile.name, "height" to profile.heightCm?.legacyInput14(),
        "weight" to profile.weightKg?.legacyInput14(), "goal" to profile.goal?.toString(),
        "en" to settings.english.toString(), "kcal" to settings.calorieGoal.toString(),
        "water" to settings.waterGoalMl.toString(),"glass" to settings.glassMl.toString(),
        "restSeconds" to settings.restSeconds.toString(), "useRpe" to settings.useRpe.toString(),
        "restAlerts" to ("rest" in settings.notificationCategories).toString(),
        "ready" to onboarding.complete.toString(),
    )

    internal fun liveLegacySettings(raw: Map<String,String>) =
        copy(settings = settings.copy(
            restSeconds = raw["restSeconds"]?.toIntOrNull()?.takeIf { it in 1..3600 } ?: settings.restSeconds,
            useRpe = raw["useRpe"]?.toBooleanStrictOrNull() ?: settings.useRpe,
        ))

    companion object {
        /** Legacy values are read once. Invalid or missing measurements are not manufactured. */
        fun fromLegacy(raw: Map<String,String>): ProfileState14 {
            fun number(key:String,min:Double,max:Double) =
                raw[key]?.trim()?.replace(',','.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it in min..max }
            fun int(key:String,min:Int,max:Int) = raw[key]?.toIntOrNull()?.takeIf { it in min..max }
            fun bool(key:String, fallback:Boolean = false) = raw[key]?.toBooleanStrictOrNull() ?: fallback
            return ProfileState14(
                profile = Profile14(name = raw["name"]?.takeIf { it.isNotBlank() && it.length <= 128 },
                    heightCm = number("height",1.0,300.0), weightKg = number("weight",0.1,1000.0),
                    goal = int("goal",0,4)),
                settings = ProfileSettings14(english = bool("en"),
                    calorieGoal = int("kcal",0,50_000) ?: 0, waterGoalMl = int("water",0,50_000) ?: 0,
                    glassMl = int("glass",1,2000) ?: 250, restSeconds = int("restSeconds",1,3600) ?: 90,
                    useRpe = bool("useRpe"), notificationCategories =
                        if (bool("restAlerts", true)) setOf("rest") else emptySet()),
                onboarding = OnboardingState14(complete = bool("ready")),
            ).validate()
        }
    }
}

internal fun Double.legacyInput14(): String = toBigDecimal().stripTrailingZeros().toPlainString()
