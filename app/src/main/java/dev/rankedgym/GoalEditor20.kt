package dev.rankedgym

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val EER_SOURCE20 = "https://www.nationalacademies.org/read/26818/chapter/7"
private const val EER_APPLICATION20 = "https://www.nationalacademies.org/read/26818/chapter/9"

internal fun parseManualGoal20(
    energy: String, protein: String, fat: String, carbs: String,
): FoodMacrosSnapshot20? {
    val values = ArrayList<Double?>(4)
    val decimal = Regex("""(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)""")
    for (field in listOf(energy, protein, fat, carbs)) {
        val text = field.trim()
        if (text.isEmpty()) { values.add(null); continue }
        if (!decimal.matches(text)) return null
        val number = text.replace(',', '.').toDoubleOrNull() ?: return null
        values.add(number)
    }
    val snapshot = FoodMacrosSnapshot20(values[0], values[1], values[2], values[3])
    return snapshot.takeIf { runCatching { it.validate() }.isSuccess }
}

internal enum class GoalWeightSource20 { PROFILE, RECORDED }

internal data class GoalMeasuredWeight20(val day: LocalDate, val row: BodyMeasurement14, val kg: Double)
internal data class GoalWeightWindow20(
    val entries: List<GoalMeasuredWeight20>,
    val spanDays: Long,
    val medianKg: Double?,
)

internal const val GOAL_WEIGHT_WINDOW_DAYS20 = 42L
internal const val GOAL_WEIGHT_MIN_DAYS20 = 4
internal const val GOAL_WEIGHT_MIN_SPAN20 = 21L

/** A deterministic input-smoothing rule, not a trend model or a clinical sufficiency rule. */
internal fun weightEvidenceForGoal20(facts: List<BodyMeasurement14>, through: LocalDate): GoalWeightWindow20 {
    val latestDay = through.toEpochDay()
    val rows = facts.asSequence().filter {
        it.metric == "WEIGHT" && it.side == null && it.deletedAtMs == null &&
            it.source == "MANUAL" && it.method == "MANUAL" && (it.unit == "KG" || it.unit == "LB")
    }.mapNotNull { row ->
        val day = runCatching { LocalDate.parse(row.day) }.getOrNull() ?: return@mapNotNull null
        if (latestDay - day.toEpochDay() !in 0 until GOAL_WEIGHT_WINDOW_DAYS20 ||
            runCatching { row.validate() }.isFailure) return@mapNotNull null
        GoalMeasuredWeight20(day, row, row.canonical())
    }.sortedWith(compareByDescending<GoalMeasuredWeight20> { it.day }
        .thenByDescending { it.row.recordedAtMs }.thenBy { it.row.id }).distinctBy { it.day }.toList()
    val span = if (rows.size > 1) rows.first().day.toEpochDay() - rows.last().day.toEpochDay() else 0L
    val median = if (rows.size >= GOAL_WEIGHT_MIN_DAYS20 && span >= GOAL_WEIGHT_MIN_SPAN20) {
        val sorted = rows.map { it.kg }.sorted()
        val half = sorted.size / 2
        if (sorted.size % 2 == 1) sorted[half] else (sorted[half - 1] + sorted[half]) / 2.0
    } else null
    return GoalWeightWindow20(rows, span, median)
}

internal fun inputForGoalMaintenance20(
    profile: Profile14,
    activity: EerActivity20?,
    optedIn: Boolean,
    scope: Boolean,
    source: GoalWeightSource20,
    observed: GoalWeightWindow20?,
): MaintenanceInput20 {
    val inputSex = when (profile.sex) {
        "male" -> EerSex20.MALE
        "female" -> EerSex20.FEMALE
        else -> null
    }
    val kg = if (source == GoalWeightSource20.RECORDED) observed?.medianKg else profile.weightKg
    return MaintenanceInput20(profile.ageYears, inputSex, profile.heightCm, kg, activity,
        optedIn = optedIn, adultMaintenanceScope = scope)
}

@Composable
fun GoalEditor20(day: String, prior: FoodMacrosSnapshot20, close: () -> Unit, apply: (FoodMacrosSnapshot20) -> Unit) {
    GoalEditor20(day, prior, null, emptyList(), close, apply)
}

@Composable
fun GoalEditor20(
    day: String,
    prior: FoodMacrosSnapshot20,
    profile: Profile14?,
    weightFacts: List<BodyMeasurement14> = emptyList(),
    close: () -> Unit,
    apply: (FoodMacrosSnapshot20) -> Unit,
) {
    var energy by rememberSaveable(day, prior.energyKcal) { mutableStateOf(prior.energyKcal?.inputText().orEmpty()) }
    var protein by rememberSaveable(day, prior.proteinG) { mutableStateOf(prior.proteinG?.inputText().orEmpty()) }
    var fat by rememberSaveable(day, prior.fatG) { mutableStateOf(prior.fatG?.inputText().orEmpty()) }
    var carbs by rememberSaveable(day, prior.carbsG) { mutableStateOf(prior.carbsG?.inputText().orEmpty()) }
    var review by rememberSaveable(day, prior) { mutableStateOf(false) }
    // Consent and scope are intentionally temporary, and unchecked after screen recreation.
    var optedIn by remember(day, profile) { mutableStateOf(false) }
    var acceptedScope by remember(day, profile) { mutableStateOf(false) }
    var activity by remember(day, profile) { mutableStateOf<EerActivity20?>(null) }
    var weightSource by remember(day, profile) { mutableStateOf(GoalWeightSource20.PROFILE) }
    val localDay = runCatching { LocalDate.parse(day) }.getOrNull()
    val estimateProfile = profile?.takeIf { it.ageYears?.let { age -> age in 19..120 } == true }
    val needsValidDate = localDay != null && localDay >= LocalDate.now()
    val data = parseManualGoal20(energy, protein, fat, carbs)
    val changed = data != null && data != prior

    Sheet(tr("Цели КБЖУ", "Nutrition goals"), close) {
        Txt(tr("С даты: ", "Effective from: ") + (localDay?.let { localGoalDay20(it) } ?: day), 14, Muted)
        Txt(tr("Цели повторяются каждый день до следующей правки. Пустое поле означает, что цели нет.",
            "Goals repeat daily until changed. Leave a field blank for no goal."), 14, Muted)
        Field(tr("Энергия, ккал", "Energy, kcal"), energy, number = true) { energy = it; review = false }
        Field(tr("Белки, г", "Protein, g"), protein, number = true) { protein = it; review = false }
        Field(tr("Жиры, г", "Fat, g"), fat, number = true) { fat = it; review = false }
        Field(tr("Углеводы, г", "Carbohydrates, g"), carbs, number = true) { carbs = it; review = false }
        if (data == null) Txt(tr("Проверь числовые поля. Пустое значение допустимо.",
            "Check the numeric fields. Blank values are allowed."), 14, Muted)
        if (localDay == null) Txt(tr("Дата вступления цели недоступна.", "The goal’s effective date is unavailable."), 14, Muted)
        else if (!needsValidDate) Txt(tr("Прошлая дата доступна только для просмотра.",
            "Past dates are view-only."), 14, Muted)

        if (estimateProfile != null && needsValidDate) {
            Pill(tr("Опциональная оценка поддержания веса (19+)", "Optional maintenance estimate (19+)"), optedIn) {
                optedIn = !optedIn
                acceptedScope = false
                activity = null
                weightSource = GoalWeightSource20.PROFILE
            }
            if (optedIn) MaintenancePane20(estimateProfile, prior, localDay ?: LocalDate.now(), weightFacts,
                acceptedScope, {
                    acceptedScope = !acceptedScope
                    if (!acceptedScope) weightSource = GoalWeightSource20.PROFILE
                }, activity, { activity = it }, weightSource, { weightSource = it }) { kcal ->
                energy = kcal.toString()
                review = false
            }
        } else if (profile != null && needsValidDate) {
            Txt(
                if (profile.ageYears == null) tr("Расчёт без указанного возраста недоступен. Ручной ввод работает.",
                    "No estimate is made without a recorded age. Manual entry is available.")
                else tr("Расчёт доступен только с 19 лет. Ручной ввод работает.",
                    "The estimate is only available from age 19. Manual entry is available."),
                13, Muted,
            )
        }
        if (review && data != null) Panel {
            Txt(tr("Было → станет", "Before → after"), 17, bold = true)
            PairLine(tr("Энергия", "Energy"), goalValue20(prior.energyKcal) + " → " + goalValue20(data.energyKcal))
            PairLine(tr("Белки", "Protein"), goalValue20(prior.proteinG) + " → " + goalValue20(data.proteinG))
            PairLine(tr("Жиры", "Fat"), goalValue20(prior.fatG) + " → " + goalValue20(data.fatG))
            PairLine(tr("Углеводы", "Carbohydrates"), goalValue20(prior.carbsG) + " → " + goalValue20(data.carbsG))
            Txt(tr("Старые записи и цели до этой даты не меняются.", "Earlier entries and goals before this date stay unchanged."),
                13, Muted)
        }
        Primary(
            if (review) tr("Сохранить цели", "Save goals") else tr("Проверить изменения", "Review changes"),
            changed && needsValidDate,
        ) {
            if (data != null && changed && needsValidDate) {
                if (!review) review = true
                else {
                    review = false
                    apply(data)
                }
            }
        }
        Pill(tr("Отмена", "Cancel"), action = close)
    }
}

@Composable
private fun MaintenancePane20(
    profile: Profile14,
    prior: FoodMacrosSnapshot20,
    day: LocalDate,
    facts: List<BodyMeasurement14>,
    scope: Boolean,
    toggleScope: () -> Unit,
    activity: EerActivity20?,
    selectActivity: (EerActivity20) -> Unit,
    source: GoalWeightSource20,
    selectSource: (GoalWeightSource20) -> Unit,
    draft: (Int) -> Unit,
) {
    val uri = LocalUriHandler.current
    Panel {
        Txt(tr("Оценка энергозатрат для поддержания веса", "Estimated maintenance energy"), 17, bold = true)
        Txt(tr("Средняя оценка для похожих взрослых, не назначение. Она не прогнозирует изменение веса.",
            "An average estimate for similar adults, not a prescription. It does not predict weight change."), 13, Muted)
        Txt(tr("Расчёт использует только выбранные данные на устройстве. Не для беременности, грудного вскармливания, специальных медицинских целей или намеренного изменения веса.",
            "Uses only selected data on this device. Not for pregnancy, breastfeeding, special medical needs, or intentional weight change."), 13, Muted, lines = 9)
        Pill(tr("Подтверждаю, что расчёт для поддержания подходит", "I confirm this maintenance scenario applies"),
            scope, toggleScope)
        if (scope) {
            val cm = profile.heightCm
            val through = minOf(day, LocalDate.now())
            val observed = if (source == GoalWeightSource20.RECORDED) remember(facts, through) {
                weightEvidenceForGoal20(facts, through)
            } else null
            val input = inputForGoalMaintenance20(profile, activity, optedIn = true, scope = scope, source = source, observed = observed)
            Txt(tr("Из профиля: ", "From profile: ") + listOf(
                profile.ageYears?.let { tr("$it лет", "age $it") } ?: tr("возраст неизвестен", "age unknown"),
                cm?.let { goalValue20(it) + tr(" см", " cm") } ?: tr("рост неизвестен", "height unknown"),
                when (input.sex) {
                    EerSex20.MALE -> tr("мужская группа формулы", "male equation category")
                    EerSex20.FEMALE -> tr("женская группа формулы", "female equation category")
                    null -> tr("нет подходящей категории в профиле", "no supported profile category")
                },
            ).joinToString(" · "), 13, Muted)
            Txt(tr("Источник веса для той же формулы", "Weight source for the same equation"), 14, bold = true)
            WrapActions {
                Pill(tr("Вес из профиля", "Profile weight"), source == GoalWeightSource20.PROFILE) {
                    selectSource(GoalWeightSource20.PROFILE)
                }
                Pill(tr("Медиана замеров", "Median of recorded weights"), source == GoalWeightSource20.RECORDED) {
                    selectSource(GoalWeightSource20.RECORDED)
                }
            }
            if (observed == null) {
                PairLine(tr("Вес из профиля", "Profile weight"),
                    profile.weightKg?.let { goalValue20(it) + tr(" кг", " kg") } ?: tr("Нет данных", "Not recorded"))
            } else {
                Txt(tr("Берём последний действительный замер каждой даты за 42 дня. Нужны 4 даты и не менее 21 дня между первым и последним замерами. Это правило приложения для сглаживания, не медицинская норма.",
                    "Uses the last valid measurement per date over 42 days. It needs 4 dates and a span of at least 21 days. This is an app smoothing rule, not a clinical standard."), 13, Muted, lines = 12)
                Txt(tr("Дат с замерами: ${observed.entries.size}. Интервал: ${observed.spanDays} дн.",
                    "Measurement dates: ${observed.entries.size}. Span: ${observed.spanDays} days."), 14)
                observed.entries.forEach { sample ->
                    val exact = sample.row.value.inputText().let { if (LocalEnglish.current) it else it.replace('.', ',') }
                    PairLine(localGoalDay20(sample.day), exact +
                        if (sample.row.unit == "LB") tr(" фунт", " lb") else tr(" кг", " kg"))
                }
                val median = observed.medianKg
                if (median != null) PairLine(tr("Медиана после перевода", "Median after conversion"),
                    goalValue20(median) + tr(" кг", " kg"))
                else Txt(tr("Недостаточно записей для пересчёта. Вес профиля не подставляется вместо них.",
                    "Not enough recorded data to re-estimate. Profile weight is not used as a fallback."), 14, Muted)
            }
            Txt(tr("Выбери уровень обычной активности за весь день. Мы не определяем его по шагам или числу тренировок.",
                "Choose usual activity across the whole day. We do not infer it from steps or workout count."), 14)
            WrapActions {
                EerActivity20.entries.forEach { value ->
                    Pill(eerActivityLabel20(value), activity == value) { selectActivity(value) }
                }
            }
            val preview = if (source == GoalWeightSource20.RECORDED && observed?.medianKg == null) null
                else MaintenanceEer20.preview(input)
            when (preview) {
                is MaintenancePreview20.Estimate -> {
                    val change = goalValue20(prior.energyKcal) +
                        (if (prior.energyKcal == null) "" else tr(" ккал", " kcal")) +
                        " → " + goalValue20(preview.roundedKcal.toDouble()) + tr(" ккал/день", " kcal/day")
                    PairLine(tr("Сохранённая цель → оценка", "Saved goal → estimate"), change)
                    Pill(tr("Подставить в черновик только энергию", "Use energy only in the draft")) {
                        draft(preview.roundedKcal)
                    }
                }
                is MaintenancePreview20.Unavailable -> if (preview.reason != EerBlock20.SCOPE) Txt(
                    when (preview.reason) {
                        EerBlock20.INPUT -> tr("Единицы или значения вне диапазона приложения. Ручной ввод доступен.",
                            "Values or units are outside the app’s input range. Manual entry is available.")
                        EerBlock20.AGE -> tr("Нет применимой взрослой категории возраста.", "No supported adult age category.")
                        EerBlock20.MISSING -> tr("Для оценки нужны возраст, категория формулы, рост, вес и выбранная активность.",
                            "An estimate needs age, equation category, height, weight, and a chosen activity level.")
                        else -> tr("Оценка не подтверждена.", "Estimate not authorized.")
                    }, 13, Muted,
                )
                null -> Unit
            }
            Txt(tr("Это та же формула поддержания с другим исходным весом, не коррекция по тренду. Профиль и история не меняются.",
                "This is the same maintenance equation with a different weight input, not a trend adjustment. Profile and history stay unchanged."), 13, Muted)
        }
        WrapActions {
            Pill(tr("Формула NASEM 2023", "NASEM 2023 equation")) { uri.openUri(EER_SOURCE20) }
            Pill(tr("Активность и ограничения", "Activity and limitations")) { uri.openUri(EER_APPLICATION20) }
        }
    }
}

@Composable
private fun eerActivityLabel20(value: EerActivity20): String = when (value) {
    EerActivity20.INACTIVE -> tr("Мало активности", "Inactive")
    EerActivity20.LOW_ACTIVE -> tr("Невысокая", "Low active")
    EerActivity20.ACTIVE -> tr("Активный день", "Active")
    EerActivity20.VERY_ACTIVE -> tr("Очень активный", "Very active")
}

@Composable
private fun goalLocale20(): Locale = if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru")

@Composable
private fun goalValue20(value: Double?): String = value?.let {
    NumberFormat.getNumberInstance(goalLocale20()).apply {
        maximumFractionDigits = 6
        isGroupingUsed = false
    }.format(it)
} ?: tr("Нет цели", "No goal")

@Composable
private fun localGoalDay20(day: LocalDate): String =
    day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(goalLocale20()))
