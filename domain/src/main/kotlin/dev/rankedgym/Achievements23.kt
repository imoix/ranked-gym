package dev.rankedgym

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters.previousOrSame
import java.time.DayOfWeek.MONDAY
import java.util.Locale

/** Immutable v1 achievement vocabulary. No measurement targets, XP, RP, titles or challenges. */
enum class AchievementRarity23(val id: String, val ru: String, val en: String, val rgb: Int) {
    COMMON("common", "Обычное", "Common", 0xA5ADB9),
    UNCOMMON("uncommon", "Необычное", "Uncommon", 0x7DD3A4),
    RARE("rare", "Редкое", "Rare", 0x77B6FC),
    EPIC("epic", "Эпическое", "Epic", 0xBC9AFA),
    LEGENDARY("legendary", "Легендарное", "Legendary", 0xF7C66A),
    MYTHIC("mythic", "Мифическое", "Mythic", 0xFC8D97),
    AURORA("aurora", "Полярное", "Aurora", 0x7BDFDB)
}

enum class AchievementMetric23(
    val id: String,
    val ru: String,
    val en: String,
    val detailRu: String,
    val detailEn: String,
    val motif: String,
    internal val steps: List<Int>,
) {
    WORKOUTS("workouts", "Тренировки", "Workouts",
        "Завершённые тренировки с рабочими подходами", "Completed workouts with working sets",
        "dumbbell", listOf(1, 5, 10, 25, 50, 100, 200)),
    SETS("sets", "Рабочие подходы", "Working sets",
        "Не включает разминку и незавершённые тренировки", "Warm-ups and unfinished workouts do not count",
        "stack", listOf(1, 10, 30, 75, 150, 350, 750)),
    TRAINING_DAYS("training-days", "Дни с тренировками", "Training days",
        "День считается один раз, даже если тренировок было несколько", "Each day counts once, even with multiple workouts",
        "day", listOf(1, 3, 7, 15, 30, 60, 120)),
    TRAINING_WEEKS("training-weeks", "Недели с тренировками", "Training weeks",
        "Недели с тренировками не обязаны идти подряд", "Training weeks do not need to be consecutive",
        "week", listOf(1, 2, 4, 8, 16, 32, 52)),
    TRAINING_MONTHS("training-months", "Месяцы с тренировками", "Training months",
        "Достаточно одной завершённой тренировки за месяц", "One completed workout in a month is enough",
        "moon", listOf(1, 2, 3, 4, 6, 9, 12)),
    MOVEMENTS("movements", "Разные упражнения", "Distinct exercises",
        "Повторы одного упражнения считаются один раз", "Repeat logs of the same exercise count once",
        "arrows", listOf(1, 3, 5, 8, 12, 18, 25)),
    MUSCLES("muscles", "Основные группы мышц", "Primary muscle groups",
        "Основные группы из рабочих подходов в дневнике", "Primary groups from logged working sets",
        "anatomy", listOf(1, 2, 3, 4, 5, 7, 9)),
    PROGRAM_WORKOUTS("program-workouts", "Тренировки по программе", "Program workouts",
        "Учитываются завершённые тренировки, начатые из программы", "Counts completed workouts started from a program",
        "calendar", listOf(1, 3, 5, 10, 20, 40, 80)),
    NOTES("noted-workouts", "Тренировки с заметками", "Workouts with notes",
        "Считаются заметки к тренировке, а не их длина", "Counts workout notes, regardless of length",
        "note", listOf(1, 2, 4, 8, 15, 30, 60)),
    STRUCTURES("structured-workouts", "Тренировки со связками", "Structured workouts",
        "Тренировки со связками подходов или сложными подходами", "Workouts with linked or complex sets",
        "link", listOf(1, 2, 3, 5, 10, 20, 40)),
    MIXED_EXERCISE_DAYS("exercise-variety", "Дни с разными упражнениями", "Days with varied exercises",
        "Дни хотя бы с двумя разными упражнениями", "Days with at least two distinct exercises",
        "shuffle", listOf(1, 2, 4, 8, 15, 30, 60)),
    FOOD_DAYS("food-days", "Дни с записями о еде", "Food journal days",
        "Количество еды и калорий не влияет на награду", "Food amounts and calories do not affect this reward",
        "plate", listOf(1, 2, 4, 7, 14, 28, 56)),
    WATER_DAYS("water-days", "Дни с записями воды", "Water journal days",
        "Количество выпитой воды не влияет на награду", "The amount of water does not affect this reward",
        "drop", listOf(1, 2, 4, 7, 14, 28, 56)),
    BODY_DAYS("body-days", "Дни с замерами", "Measurement journal days",
        "Значения замеров и изменения тела не влияют на награду", "Measurement values and body changes do not affect this reward",
        "ruler", listOf(1, 2, 3, 4, 6, 9, 12)),
    TRAINING_AND_FOOD("workout-food-days", "Тренировка и питание в дневнике", "Workout and food journal days",
        "Дни с записями и о тренировке, и о питании", "Days with both a workout and a food journal entry",
        "paired", listOf(1, 2, 4, 7, 14, 28, 56)),
    CROSS_JOURNAL_DAYS("varied-diary-days", "Дни с разными записями", "Cross-journal days",
        "Дни с записями хотя бы в двух разделах дневника", "Days with entries in at least two journal sections",
        "notebook", listOf(1, 2, 4, 7, 14, 28, 56)),
}

data class AchievementCosmetic23(val id: String, val motif: String, val rgb: Int)

@ConsistentCopyVisibility
data class AchievementDefinition23 internal constructor(
    val id: String,
    val metric: AchievementMetric23,
    val rarity: AchievementRarity23,
    val threshold: Int,
) {
    val cosmetic: AchievementCosmetic23 = AchievementCosmetic23("emblem.$id", metric.motif, rarity.rgb)
    fun name(en: Boolean) = (if (en) metric.en else metric.ru) + " · " + threshold
    fun details(en: Boolean) = if (en) metric.detailEn else metric.detailRu
}

data class AchievementProgress23(val definition: AchievementDefinition23, val value: Int) {
    val complete: Boolean get() = value >= definition.threshold
    val fraction: Float get() = (value.toFloat() / definition.threshold).coerceIn(0f, 1f)
    fun text(en: Boolean) = if (en) "$value of ${definition.threshold}" else "$value из ${definition.threshold}"
}

class AchievementStats23(counts: Map<AchievementMetric23, Int> = emptyMap()) {
    private val values = counts.toMap().also { require(it.values.all { count -> count >= 0 }) }
    operator fun get(metric: AchievementMetric23): Int = values[metric] ?: 0
}

data class AchievementWorkout23(
    val id: String, val day: LocalDate, val finished: Boolean,
    val trashed: Boolean = false, val fromProgram: Boolean = false, val hasNote: Boolean = false,
)

data class AchievementEffort23(
    val id: String, val workoutId: String, val movementId: String?, val legacyName: String,
    val primaryGroup: String, val warmup: Boolean = false, val structured: Boolean = false,
) {
    internal fun movementKey(): String? = movementId?.trim()?.takeIf { it.isNotEmpty() }?.let { "id:$it" }
        ?: legacyName.trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }?.let { "legacy:$primaryGroup:$it" }
}

object Achievements23 {
    const val RULE_VERSION = 1
    /** Level codes are persisted and intentionally independent of the current rarity labels. */
    private val levelCodes = listOf("i", "ii", "iii", "iv", "v", "vi", "vii")
    val catalogue: List<AchievementDefinition23> = java.util.Collections.unmodifiableList(
        AchievementMetric23.entries.flatMap { metric ->
            metric.steps.zip(AchievementRarity23.entries).mapIndexed { level, (threshold, rarity) ->
                AchievementDefinition23("achievement.${metric.id}.${levelCodes[level]}", metric, rarity, threshold)
            }
        },
    )
    private val byId = catalogue.associateBy { it.id }
    private val byCosmeticId = catalogue.associateBy { it.cosmetic.id }
    fun definition(id: String) = byId[id]
    fun forCosmetic(id: String) = byCosmeticId[id]
    fun progress(stats: AchievementStats23) = catalogue.map { AchievementProgress23(it, stats[it.metric]) }

    fun measure(
        workouts: Iterable<AchievementWorkout23>,
        efforts: Iterable<AchievementEffort23>,
        foodDays: Set<LocalDate> = emptySet(),
        waterDays: Set<LocalDate> = emptySet(),
        bodyDays: Set<LocalDate> = emptySet(),
    ): AchievementStats23 {
        val good = workouts.uniqueById(AchievementWorkout23::id).filterValues { it.finished && !it.trashed }
        val workSets = efforts.uniqueById(AchievementEffort23::id).values
            .filter { !it.warmup && it.workoutId in good }
        val setsByWorkout = workSets.groupBy(AchievementEffort23::workoutId)
        val completed = good.values.filter { it.id in setsByWorkout }
        val byDate = completed.groupBy(AchievementWorkout23::day)
        val dates = byDate.keys
        val varietyDays = byDate.values.count { sessions ->
            sessions.asSequence().flatMap { setsByWorkout.getValue(it.id).asSequence() }
                .mapNotNull(AchievementEffort23::movementKey).distinct().take(2).count() == 2
        }
        val journals = listOf(dates, foodDays, waterDays, bodyDays)
        val byJournal = journals.flatten().groupingBy { it }.eachCount()
        return AchievementStats23(mapOf(
            AchievementMetric23.WORKOUTS to completed.size,
            AchievementMetric23.SETS to workSets.size,
            AchievementMetric23.TRAINING_DAYS to dates.size,
            AchievementMetric23.TRAINING_WEEKS to dates.map { it.with(previousOrSame(MONDAY)) }.toSet().size,
            AchievementMetric23.TRAINING_MONTHS to dates.map(YearMonth::from).toSet().size,
            AchievementMetric23.MOVEMENTS to workSets.mapNotNull(AchievementEffort23::movementKey).toSet().size,
            AchievementMetric23.MUSCLES to workSets.map(AchievementEffort23::primaryGroup).filter(String::isNotBlank).toSet().size,
            AchievementMetric23.PROGRAM_WORKOUTS to completed.count(AchievementWorkout23::fromProgram),
            AchievementMetric23.NOTES to completed.count(AchievementWorkout23::hasNote),
            AchievementMetric23.STRUCTURES to setsByWorkout.values.count { rows -> rows.any(AchievementEffort23::structured) },
            AchievementMetric23.MIXED_EXERCISE_DAYS to varietyDays,
            AchievementMetric23.FOOD_DAYS to foodDays.size,
            AchievementMetric23.WATER_DAYS to waterDays.size,
            AchievementMetric23.BODY_DAYS to bodyDays.size,
            AchievementMetric23.TRAINING_AND_FOOD to dates.count { it in foodDays },
            AchievementMetric23.CROSS_JOURNAL_DAYS to byJournal.count { it.value >= 2 },
        ))
    }

    private fun <T> Iterable<T>.uniqueById(key: (T) -> String): Map<String, T> = buildMap {
        for (row in this@uniqueById) {
            val id = key(row)
            require(id.isNotBlank()) { "Missing source identity" }
            val old = putIfAbsent(id, row)
            require(old == null || old == row) { "Conflicting achievement source identity" }
        }
    }
}
