package dev.rankedgym

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OnboardingPaneContext(
    val state: ProfileState14,
    val diary: State,
    val vm: GymVM,
    val today: LocalDate,
    val existingProfile: Boolean,
    val update: (((ProfileState14) -> ProfileState14) -> Unit),
    val applyLegacy: (Map<String, String>, (ProfileState14) -> ProfileState14) -> Unit,
) {
    fun draft(key: String): String? = state.onboarding.draft[key]
    fun saveDraft(key: String, value: String) {
        update { current -> current.copy(onboarding = current.onboarding.copy(
            draft = current.onboarding.draft + (key to value),
        )) }
    }
}

private val optionalCircumferences14 = listOf(
    BodyKind14.NECK, BodyKind14.SHOULDERS, BodyKind14.CHEST, BodyKind14.WAIST, BodyKind14.HIP,
    BodyKind14.ARM, BodyKind14.FOREARM, BodyKind14.THIGH, BodyKind14.CALF,
)

private fun BodyKind14.setupKey14() = "measure." + name.lowercase(java.util.Locale.ROOT)

/** First launch, durable resume mid-step, and explicit edit from the existing profile. */
@Composable
fun ProfileOnboarding(
    state: ProfileState14,
    store: ProfileStore14,
    diary: State,
    vm: GymVM,
    today: LocalDate,
    editingExisting: Boolean = false,
    onDismiss: () -> Unit,
) {
    val setup = state.onboarding
    val fromReview = setup.returnToReview
    val step = if (editingExisting && !fromReview) SetupStep14.REVIEW else SetupStep14.from(setup.step)
    val existing = editingExisting || setup.complete || diary.sessions.isNotEmpty()
    val drafts = remember { mutableStateMapOf<String, String>() }
    val combinedDraft = setup.draft + drafts
    val accepted = state.profile.setupValues14()
    val visible = openSetupFields14(step, state.profile, fromReview || step.key in setup.visitedKeys, combinedDraft)
    val measured = diary.bodyMeasurements.filter { it.deletedAtMs == null }.groupBy { it.metric }
        .mapValues { (_, rows) -> rows.maxWith(compareBy<BodyMeasurement14> { it.day }.thenBy { it.recordedAtMs }) }
    val measureFields = optionalCircumferences14.filter { it.name !in measured }
    val gate = remember(store) { Mutex() }
    var busy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf(false) }

    // Keep the writes ordered even when IME input, navigation and dialog close follow immediately.
    // ViewModel scope lets a queued save finish even if the composable leaves composition.
    fun execute(navigating: Boolean = false, run: suspend () -> Unit) {
        if (busy && navigating) return
        if (navigating) busy = true
        vm.viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            gate.withLock {
                try {
                    issue = false
                    run()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    issue = true
                } finally {
                    if (navigating) busy = false
                }
            }
        }
    }

    fun edit(key: String, value: String) {
        drafts[key] = value
        execute {
            store.update { last -> last.copy(onboarding = last.onboarding.copy(draft = last.onboarding.draft + (key to value))) }
        }
    }

    fun updateNow(transform: (ProfileState14) -> ProfileState14) {
        execute { store.update(transform) }
    }

    val pane = OnboardingPaneContext(state, diary, vm, today, existing, ::updateNow, { mirror, transform ->
        execute { store.updateLegacyAndProfile(mirror, transform) }
    })

    fun startReviewEdit(next: SetupStep14) {
        execute(true) {
            store.update { last -> last.copy(onboarding = last.onboarding.copy(
                step = next.key, returnToReview = true,
            )) }
        }
    }

    fun close() {
        execute(true) { onDismiss() }
    }

    fun back() {
        execute(true) {
            store.update { last ->
                val target = if (fromReview) SetupStep14.REVIEW else previousSetupStep14(step, last.onboarding.visitedKeys)
                last.copy(onboarding = last.onboarding.copy(
                    step = target.key, returnToReview = false,
                ))
            }
        }
    }

    fun finish() {
        execute(true) {
            store.update { last -> last.copy(onboarding = last.onboarding.copy(
                complete = true, step = SetupStep14.REVIEW.key,
                visitedKeys = last.onboarding.visitedKeys + SetupStep14.REVIEW.key, returnToReview = false,
            )) }
            onDismiss()
        }
    }

    fun advance(skip: Boolean) {
        val snapshot = combinedDraft
        val profileChanges = snapshot.filterKeys { it in visible }
        val measureKeys = measureFields.map { it.setupKey14() }.toSet()
        val toRecord = if (!skip && step == SetupStep14.MEASURE) measureFields.mapNotNull { kind ->
            val amount = snapshot[kind.setupKey14()]?.let(::setupDecimal14) ?: return@mapNotNull null
            BodyMeasurement14(
                id = "onboarding:" + today + ":" + kind.name,
                metric = kind.name, side = null, day = today.toString(), value = amount,
                unit = "CM", source = "MANUAL", method = "MANUAL", methodVersion = 1,
                recordedAtMs = now(),
            )
        } else emptyList()
        execute(true) {
            // After a crash between Room and DataStore, explicit-row IDs make retry idempotent.
            if (toRecord.isNotEmpty()) vm.data.recordInitialBody14(toRecord)
            store.update { last ->
                val applied = if (skip) last.profile else last.profile.applySetupFields14(step, profileChanges)
                val remove = if (step == SetupStep14.MEASURE) measureKeys else step.fields
                val savedDraft = if (skip) last.onboarding.draft else last.onboarding.draft - remove
                val next = nextSetupStep14(step, applied, savedDraft, fromReview)
                last.copy(profile = applied, onboarding = last.onboarding.copy(
                    step = next.key,
                    draft = savedDraft,
                    visitedKeys = last.onboarding.visitedKeys + step.key, returnToReview = false,
                    skippedKeys = if (skip) last.onboarding.skippedKeys + step.key
                        else last.onboarding.skippedKeys - step.key,
                ))
            }
            if (!skip) (if (step == SetupStep14.MEASURE) measureKeys else step.fields).forEach { drafts.remove(it) }
        }
    }

    val valid = visible.all { key -> setupFieldValid14(key, combinedDraft[key].orEmpty()) } &&
        (step != SetupStep14.MEASURE || measureFields.all { kind ->
            val value = combinedDraft[kind.setupKey14()].orEmpty()
            value.isBlank() || (setupDecimal14(value) ?: 0.0) in 0.01..999999.999
        })

    CompositionLocalProvider(LocalEnglish provides state.settings.english) {
        Sheet(if (step == SetupStep14.REVIEW) tr("Сводка", "Review")
            else setupTitle14(step) + " · " + (step.ordinal + 1) + "/7", ::close) {
            Column(
                Modifier.fillMaxWidth().imePadding().testTag("setup14:" + step.key),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (step) {
                    SetupStep14.LANGUAGE -> {
                        Txt(tr(
                            "Настрой профиль в своём темпе. Необязательные шаги можно пропустить. Данные остаются на устройстве.",
                            "Set up at your own pace. Skip any optional step. Your information stays on this device.",
                        ), 14, Muted)
                        WrapActions {
                            Pill("Русский", !state.settings.english) {
                                updateNow { it.copy(settings = it.settings.copy(english = false)) }
                            }
                            Pill("English", state.settings.english) {
                                updateNow { it.copy(settings = it.settings.copy(english = true)) }
                            }
                        }
                    }
                    SetupStep14.BASIC, SetupStep14.BODY, SetupStep14.GOALS -> {
                        if (visible.isEmpty())
                            Txt(tr("Эти поля уже заполнены. Их можно изменить в сводке.", "These fields are already filled. Edit them in Review."), 14, Muted)
                        visible.forEach { key ->
                            val value = combinedDraft[key] ?: accepted[key].orEmpty()
                            when (key) {
                                "sex" -> {
                                    Txt(fieldTitle14(key), 15, bold = true)
                                    WrapActions {
                                        listOf("female", "male", "other", "prefer_not").forEach { item ->
                                            Pill(sexLabel14(item), item == value) { edit(key, item) }
                                        }
                                        if (value.isNotBlank()) Pill(tr("Убрать", "Clear")) { edit(key, "") }
                                    }
                                }
                                "goal" -> {
                                    Txt(fieldTitle14(key), 15, bold = true)
                                    WrapActions {
                                        goals().forEachIndexed { i, name ->
                                            Pill(name, value == i.toString()) { edit(key, i.toString()) }
                                        }
                                        if (value.isNotBlank()) Pill(tr("Убрать", "Clear")) { edit(key, "") }
                                    }
                                }
                                else -> SetupInput14(
                                    key = key, title = fieldTitle14(key), value = value,
                                    numeric = key in setOf("age", "height", "weight", "experience"),
                                    multiline = key == "limitations",
                                    error = !setupFieldValid14(key, value),
                                ) { edit(key, it) }
                            }
                        }
                        if (step == SetupStep14.GOALS) Txt(tr(
                            "Цель сохраняется как предпочтение. Ограничения можно описать своими словами или оставить пустыми.",
                            "Your goal is a preference. Describe limitations in your own words, or leave them blank.",
                        ), 13, Muted)
                    }
                    SetupStep14.MEASURE -> {
                        Txt(tr(
                            "Обхваты необязательны. Только введённые значения попадут в дневник тела сегодняшней датой.",
                            "Measurements are optional. Only values you enter are saved to today's body journal.",
                        ), 14, Muted)
                        if (measureFields.isEmpty()) Txt(tr(
                            "Все эти обхваты уже есть. Исправить запись можно в дневнике тела.",
                            "These circumferences are already recorded. Edit an entry in the body journal.",
                        ), 14, Muted)
                        measureFields.forEach { kind ->
                            val key = kind.setupKey14()
                            val value = combinedDraft[key].orEmpty()
                            SetupInput14(key, measureLabel14(kind) + tr(", см", ", cm"), value, true,
                                error = value.isNotBlank() && (setupDecimal14(value) ?: 0.0) !in 0.01..999999.999,
                            ) { edit(key, it) }
                        }
                    }
                    SetupStep14.TRAINING -> OnboardingTrainingPane(pane)
                    SetupStep14.DAILY -> OnboardingDailyPane(pane)
                    SetupStep14.REVIEW -> SetupReview14(state, measured, pane, ::startReviewEdit)
                }

                if (issue) Txt(tr(
                    "Не удалось сохранить настройки. Введённые данные остались на экране, попробуй ещё раз.",
                    "Couldn't save your settings. Your entries are still on screen; try again.",
                ), 14, Accent)
                if (step == SetupStep14.REVIEW) {
                    SetupButton14(if (editingExisting) tr("Готово", "Done")
                        else tr("Открыть дневник", "Open diary"), "setup14:finish", !busy, ::finish)
                } else {
                    SetupButton14(if (fromReview) tr("Сохранить и вернуться", "Save and return")
                        else tr("Далее", "Next"), "setup14:continue", valid && !busy) { advance(false) }
                    WrapActions {
                        if (step != SetupStep14.LANGUAGE || fromReview) {
                            TextButton(::back, Modifier.testTag("setup14:back"), enabled = !busy) {
                                Txt(tr("Назад", "Back"), 14, Accent)
                            }
                        }
                        if (step != SetupStep14.LANGUAGE && !fromReview) {
                            TextButton({ advance(true) }, Modifier.testTag("setup14:skip"), enabled = !busy) {
                                Txt(tr("Пропустить", "Skip"), 14, Accent)
                            }
                        }
                        if (!fromReview) TextButton(::close, enabled = !busy) {
                            Txt(tr("Позже", "Later"), 14, Muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupButton14(text: String, tag: String, enabled: Boolean, action: () -> Unit) {
    Button(
        action, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag), enabled,
        colors = ButtonDefaults.buttonColors(containerColor = AccentFill, contentColor = OnBrand26),
    ) { Txt(text, 16, if (enabled) OnBrand26 else Muted, bold = true) }
}

@Composable
private fun SetupInput14(
    key: String, title: String, value: String, numeric: Boolean,
    multiline: Boolean = false, error: Boolean = false, edit: (String) -> Unit,
) {
    OutlinedTextField(
        value = value, onValueChange = { edit(it.take(if (multiline) 1000 else if (numeric) 32 else 80)) },
        modifier = Modifier.fillMaxWidth().testTag("setup14:field:" + key),
        label = { Text(title) }, isError = error, singleLine = !multiline,
        minLines = if (multiline) 2 else 1, maxLines = if (multiline) 5 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = if (!numeric) KeyboardType.Text
            else if (key == "age" || key == "experience") KeyboardType.Number else KeyboardType.Decimal),
    )
    if (error) Txt(when (key) {
        "age" -> tr("От 1 до 120 лет или пусто.", "Use 1–120 years, or leave blank.")
        "height" -> tr("От 30 до 300 см или пусто.", "Use 30–300 cm, or leave blank.")
        "weight" -> tr("От 0,1 до 1000 кг или пусто.", "Use 0.1–1000 kg, or leave blank.")
        "experience" -> tr("От 0 до 1200 месяцев или пусто.", "Use 0–1200 months, or leave blank.")
        else -> tr("Введи число больше нуля или оставь поле пустым.", "Enter a positive number or leave it blank.")
    }, 13, Accent)
}

@Composable
private fun SetupReview14(
    state: ProfileState14,
    measured: Map<String, BodyMeasurement14>,
    pane: OnboardingPaneContext,
    edit: (SetupStep14) -> Unit,
) {
    val p = state.profile
    val accepted = p.setupValues14()
    val missing = tr("Не указано", "Not entered")
    Txt(tr(
        "Вот что сохранено. Можно вернуться к любому разделу или открыть дневник как есть.",
        "Review your saved choices. Edit any section or open the diary as it is.",
    ), 14, Muted)
    SetupStep14.entries.takeWhile { it != SetupStep14.REVIEW }.forEach { section ->
        Panel {
            Txt(setupTitle14(section), 17, bold = true)
            when (section) {
                SetupStep14.LANGUAGE -> Txt(if (state.settings.english) "English" else "Русский", 14)
                SetupStep14.BASIC, SetupStep14.BODY, SetupStep14.GOALS -> section.fields.forEach { key ->
                    val value = when (key) {
                        "sex" -> p.sex?.let { sexLabel14(it) }
                        "goal" -> p.goal?.let { goals().getOrNull(it) }
                        "height" -> p.heightCm?.let { setupFormat14(it) }
                        "weight" -> p.weightKg?.let { setupFormat14(it) }
                        else -> accepted[key]?.takeIf { it.isNotBlank() }
                    }
                    if (key == "limitations") {
                        Txt(fieldTitle14(key), 14, Muted)
                        Txt(value ?: missing, 14)
                    } else PairLine(fieldTitle14(key), value ?: missing)
                }
                SetupStep14.MEASURE -> {
                    val known = optionalCircumferences14.mapNotNull { kind -> measured[kind.name]?.let { kind to it } }
                    if (known.isEmpty()) Txt(missing, 14, Muted)
                    else known.forEach { (kind, row) ->
                        val side = when(row.side) {
                            "LEFT" -> tr(" · слева", " · left")
                            "RIGHT" -> tr(" · справа", " · right")
                            else -> ""
                        }
                        PairLine(measureLabel14(kind) + side, setupFormat14(row.canonical()) + tr(" см", " cm"))
                    }
                }
                SetupStep14.TRAINING -> OnboardingTrainingSummary(pane)
                SetupStep14.DAILY -> OnboardingDailySummary(pane)
                SetupStep14.REVIEW -> Unit
            }
            TextButton({ edit(section) }, Modifier.testTag("setup14:edit:" + section.key)) {
                Txt(tr("Изменить", "Edit") + " · " + setupTitle14(section), 14, Accent)
            }
        }
    }
}

@Composable
private fun setupFormat14(n: Double): String =
    java.text.NumberFormat.getNumberInstance(if (LocalEnglish.current) java.util.Locale.ENGLISH
        else java.util.Locale.forLanguageTag("ru")).apply {
        isGroupingUsed = false
        maximumFractionDigits = 3
    }.format(n)

@Composable
private fun setupTitle14(s: SetupStep14): String = when(s) {
    SetupStep14.LANGUAGE -> tr("Язык", "Language")
    SetupStep14.BASIC -> tr("О тебе", "About you")
    SetupStep14.BODY -> tr("Рост и вес", "Height and weight")
    SetupStep14.GOALS -> tr("Цель и опыт", "Goals and experience")
    SetupStep14.MEASURE -> tr("Обхваты", "Circumferences")
    SetupStep14.TRAINING -> tr("Тренировки", "Training")
    SetupStep14.DAILY -> tr("На каждый день", "Daily preferences")
    SetupStep14.REVIEW -> tr("Сводка", "Review")
}

@Composable
private fun fieldTitle14(key: String) = when(key) {
    "name" -> tr("Имя или ник", "Name or alias")
    "age" -> tr("Возраст, лет", "Age, years")
    "sex" -> tr("Пол", "Sex")
    "height" -> tr("Рост, см", "Height, cm")
    "weight" -> tr("Вес, кг", "Weight, kg")
    "goal" -> tr("Цель", "Goal")
    "experience" -> tr("Стаж, месяцев", "Experience, months")
    "limitations" -> tr("Ограничения (необязательно)", "Limitations (optional)")
    else -> key
}

@Composable
private fun sexLabel14(code: String) = when(code) {
    "female" -> tr("Женский", "Female")
    "male" -> tr("Мужской", "Male")
    "other" -> tr("Другое", "Other")
    else -> tr("Предпочитаю не отвечать", "Prefer not to say")
}

@Composable
private fun measureLabel14(kind: BodyKind14) = when(kind) {
    BodyKind14.NECK -> tr("Шея", "Neck")
    BodyKind14.SHOULDERS -> tr("Плечи", "Shoulders")
    BodyKind14.CHEST -> tr("Грудь", "Chest")
    BodyKind14.WAIST -> tr("Талия", "Waist")
    BodyKind14.HIP -> tr("Бёдра", "Hips")
    BodyKind14.ARM -> tr("Плечо руки", "Upper arm")
    BodyKind14.FOREARM -> tr("Предплечье", "Forearm")
    BodyKind14.THIGH -> tr("Бедро", "Thigh")
    BodyKind14.CALF -> tr("Голень", "Calf")
    else -> kind.name
}
