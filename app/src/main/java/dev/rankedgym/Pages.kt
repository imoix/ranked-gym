package dev.rankedgym

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*

@Composable
fun Meter(name: String, current: Int, total: Int, unit: String, color: Color = Accent) {
    PairLine(name, "$current / $total $unit")
    LinearProgressIndicator(
        progress = { (current.toFloat() / total).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
        color = color,
        trackColor = Line,
    )
}

@Composable
fun Nutrition(s: State, vm: GymVM, today: LocalDate, settings: ProfileSettings14) {
    var dayOffset by rememberSaveable { mutableLongStateOf(0) }
    val date = today.minusDays(dayOffset)
    val items = s.entries.filter { it.day == date.toString() }
    var add by rememberSaveable { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Entry?>(null) }
    val glass = settings.glassMl
    val target = settings.calorieGoal
    val water = settings.waterGoalMl
    val total = items.sumOf { it.kcal }
    val ml = items.sumOf { it.water }
    Page(tr("Питание", "Nutrition")) {
        Strip {
            Pill("←") { dayOffset++ }
            Txt(if (dayOffset == 0L) tr("Сегодня", "Today") else date.toString(), 16, bold = true)
            if (dayOffset > 0) Pill("→") { dayOffset-- }
        }
        Panel {
            if (target > 0) Meter(tr("Энергия", "Energy"), total, target, tr("ккал", "kcal"))
            else Txt("$total " + tr("ккал", "kcal"), 26, bold = true)
            val g = tr(" г", " g")
            PairLine(tr("Белки", "Protein"), items.sumOf { it.protein }.fmt() + g)
            PairLine(tr("Жиры", "Fat"), items.sumOf { it.fat }.fmt() + g)
            PairLine(tr("Углеводы", "Carbs"), items.sumOf { it.carbs }.fmt() + g)
            Primary(tr("Добавить еду", "Add food")) { add = true }
        }
        Panel {
            val unit = tr("мл", "ml")
            if (water > 0) Meter(tr("Вода", "Water"), ml, water, unit, Color(0xff77c7ff))
            else PairLine(tr("Вода", "Water"), "$ml $unit")
            Strip {
                Glyph(Mark.WATER, Color(0xff77c7ff))
                listOf(glass, 100, 500).distinct().forEach { n ->
                    Pill("+$n $unit", n == glass) {
                        vm.write { add(Entry(day = date.toString(), water = n)) }
                    }
                }
            }
        }
        if (items.isNotEmpty()) Txt(tr("Записи", "Entries"), 19, bold = true)
        items.forEach { e ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (e.water > 0)
                        PairLine(tr("Вода", "Water"), e.water.toString() + tr(" мл", " ml"))
                    else PairLine(e.name, e.kcal.toString() + tr(" ккал", " kcal"))
                }
                Orb(Mark.CLOSE, tr("Удалить", "Remove")) { remove = e }
            }
        }
    }
    remove?.let { e ->
        Sheet(tr("Удалить запись?", "Delete entry?"), { remove = null }) {
            Primary(tr("Удалить", "Delete")) {
                vm.write { delete(e) }
                remove = null
            }
        }
    }
    if (add)
        Sheet(tr("КБЖУ порции", "Serving macros"), { add = false }) {
            var name by rememberSaveable { mutableStateOf("") }
            var kcal by rememberSaveable { mutableStateOf("") }
            var p by rememberSaveable { mutableStateOf("") }
            var f by rememberSaveable { mutableStateOf("") }
            var carb by rememberSaveable { mutableStateOf("") }
            Field(tr("Блюдо", "Food"), name) { name = it }
            Field(tr("Калории, ккал", "Energy, kcal"), kcal, number = true) { kcal = it }
            Field(tr("Белки, г", "Protein, g"), p, number = true) { p = it }
            Field(tr("Жиры, г", "Fat, g"), f, number = true) { f = it }
            Field(tr("Углеводы, г", "Carbs, g"), carb, number = true) { carb = it }
            Primary(
                tr("Сохранить", "Save"),
                name.isNotBlank() &&
                    (kcal.toIntOrNull() ?: 0) in 1..50000 &&
                    listOf(p, f, carb).all { it.isBlank() || (it.num() ?: -1.0) in 0.0..10000.0 },
            ) {
                val item =
                    Entry(
                        day = date.toString(),
                        name = name.trim(),
                        kcal = kcal.toInt(),
                        protein = p.num() ?: 0.0,
                        fat = f.num() ?: 0.0,
                        carbs = carb.num() ?: 0.0,
                    )
                vm.write { add(item) }
                add = false
            }
        }
}

@Composable
fun Stats(
    s: State,
    date: LocalDate,
    rankTimeline: RankUiTimeline? = null,
    onDiary: (String) -> Unit = {},
    onBody: (() -> Unit)? = null,
    onRankPolicy: (() -> Unit)? = null,
) {
    val timeline = rankTimeline ?: rememberRankTimeline(s, date)
    val load = s.weekly(date)
    Page(tr("Статистика", "Statistics")) {
        if (onBody != null) Primary(tr("Журнал тела", "Body journal"), action = onBody)
        ScoreDetails(timeline, onDiary, onRankPolicy)
        MuscleImpactPanel15(s, date)
        Panel {
            PairLine(tr("Тренировки", "Workouts"), s.history.size.toString(), true)
            PairLine(tr("Рабочие подходы", "Work sets"), s.complete.size.toString())
            PairLine(tr("Повторения", "Reps"), s.complete.sumOf { it.repCount() }.toString())
            PairLine(tr("Время", "Time"), clock(s.history.sumOf { it.ended!! - it.started } / 1000))
        }
        Txt(tr("Нагрузка за 7 дней", "Weekly load"), 20, bold = true)
        if (load.isEmpty())
            Txt(
                tr(
                    "Заверши тренировку или импортируй заметку, чтобы увидеть нагрузку на мышцы.",
                    "Finish a workout or import a note to view muscle activity.",
                ),
                14,
                Muted,
            )
        else
            Panel {
                load.entries
                    .sortedByDescending { it.value }
                    .forEach { (m, n) ->
                        PairLine(m.label(), n.fmt())
                        LinearProgressIndicator(
                            progress = { (n / load.values.max()).toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                            color = Accent,
                            trackColor = Line,
                        )
                    }
                Txt(
                    tr(
                        "Подходы с учётом коэффициентов участия. Разминка исключена.",
                        "Weighted sets, excluding warm-ups.",
                    ),
                    13,
                    Muted,
                )
            }
        val lifts =
            s.complete
                .filter { it.estimate() != null }
                .groupBy { it.movementId ?: "custom:" + it.name }
        if (lifts.isNotEmpty()) {
            Txt(tr("Лучший расчётный 1ПМ", "Best estimated 1RM"), 19, bold = true)
            Panel {
                lifts.forEach { (_, entries) ->
                    PairLine(
                        (entries.first().movement()?.label() ?: entries.first().name) +
                            if (entries.first().movement()?.dumbbell == true)
                                tr(" · 1 гантель", " · per dumbbell")
                            else "",
                        entries.maxOf { it.estimate()!! }.fmt() + tr(" кг", " kg"),
                    )
                }
                Txt(
                    tr(
                        "Формула Эпли, 2–12 повторений. Для одного повтора берётся поднятый вес.",
                        "Epley for 2–12 reps, actual weight for singles.",
                    ),
                    13,
                    Muted,
                )
            }
        }
    }
}

@Composable
fun goals() =
    if (LocalEnglish.current) listOf("Recomposition", "Strength", "Mass", "Fat loss", "Maintenance")
    else listOf("Рекомпозиция", "Сила", "Набор массы", "Снижение жировой массы", "Поддержание")

@Composable
fun Profile(
    s: State, profileState: ProfileState14, language: (Boolean) -> Unit,
    setup: () -> Unit, openBody: () -> Unit, openSupplements: (() -> Unit)? = null,
) {
    val en = profileState.settings.english
    val profile = profileState.profile
    val c = LocalContext.current
    val prefs = c.prefs()
    val gameDb23=remember(c.applicationContext){GymDb.get(c.applicationContext)}
    val achievements23=gameDb23.achievements23()
    val awardArchive23 by remember(achievements23){achievements23.stateFlow23()}.collectAsState(initial=AchievementArchive23())
    var collection23 by rememberSaveable {mutableStateOf(false)}
    var health24 by rememberSaveable {mutableStateOf(false)}
    if(health24){HealthSettings24 { health24=false };return}
    if(collection23){ AchievementCollection23(achievements23){collection23=false};return }
    var exchange25 by rememberSaveable { mutableStateOf(false) }
    if(exchange25){ ExchangeHub25(s,profileState,LocalDate.now()) { exchange25=false };return }
    var license by remember { mutableStateOf<String?>(null) }
    var licenseIndexB03 by rememberSaveable { mutableStateOf(false) }
    if(licenseIndexB03){ LicenseIndexPageB03(en){licenseIndexB03=false};return }
    Page(tr("Профиль", "Profile")) {
        AppearanceSection26(profileState.settings)
        Widgets23PrivacyControl()
        Panel { Primary("Health Connect"){health24=true} }
        Panel {
            Txt(
                profile.name.orEmpty().ifBlank { tr("Мой профиль", "My profile") },
                23,
                bold = true,
            )
            PairLine(tr("Цель", "Goal"), profile.goal?.let { goals().getOrNull(it) } ?: "—")
            PairLine(
                tr("Вес", "Weight"),
                profile.weightKg?.let { Units26.weight(it,en) } ?: "—",
            )
            PairLine(
                tr("Рост", "Height"),
                profile.heightCm?.let { Units26.length(it,en) } ?: "—",
            )
            Primary(tr("Настроить", "Edit profile"), action = setup)
            Primary(tr("Журнал тела", "Body journal"), action = openBody)
        }
        AppLockSettings26()
        BackupPanel(s.active != null)
        TimerSettings()
        Motivation23Settings(openSupplements)
        XpPrestigePanel23(s,gameDb23.xpJournal23(),prefs.getInt("prestige",0))
        Panel {
            SelectedAchievementEmblem23(awardArchive23)
            Primary(tr("Достижения", "Achievements")){collection23=true}
        }
        Strip {
            Pill("Русский", !en) { language(false) }
            Pill("English", en) { language(true) }
        }
        Panel { Primary(tr("AI Coach и обмен", "AI Coach & exchange")){exchange25=true} }
        AccessTools26()
        Txt("Ranked-gym   ·   ${BuildConfig.VERSION_NAME}", 15, Muted)
        Txt(
            "Écorché (github.com/Charleeh/ecorche), CC BY-SA 4.0. Based on BodyParts3D, © The Database Center for Life Science, CC BY 4.0, and Z-Anatomy by Gauthier Kervyn, CC BY-SA 4.0.",
            12,
            Muted,
        )
        Pill(tr("Лицензии и источники", "Licenses and sources")){licenseIndexB03=true}
        listOf("ATTRIBUTION.md", "CC-BY-SA-4.0.txt", "manrope-OFL.txt", "inter-OFL.txt").forEach { a
            ->
            Pill(a) { license = a }
        }
    }
    license?.let { file ->
        Sheet(file, { license = null }) {
            val text =
                remember(file) {
                    c.assets.open("credits/$file").bufferedReader().use { it.readText() }
                }
            text.chunked(3500).forEach { Txt(it, 12, Muted, lines = Int.MAX_VALUE) }
        }
    }
}
