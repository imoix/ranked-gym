package dev.rankedgym

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private val homeOptions14 = listOf("W","D","B","R","PU")

@Composable
private fun weekday14(n: Int): String =
    DayOfWeek.of(n).getDisplayName(TextStyle.SHORT, if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru"))

@Composable
private fun mode14(value: String?) = when(value) {
    "ppl" -> tr("Жим / тяга / ноги", "Push / pull / legs")
    "free" -> tr("Без расписания", "No fixed schedule")
    "manual" -> tr("Ручной план", "Manual plan")
    "import" -> tr("Импорт плана", "Import plan")
    else -> tr("Не выбрано", "Not selected")
}

@Composable
fun OnboardingTrainingPane(ctx: OnboardingPaneContext) {
    val settings = ctx.state.settings
    val prefs = LocalContext.current.prefs()
    val book = LocalBook.current
    val active = ctx.diary.active != null
    val home = settings.facility == "home"
    var editingRack by rememberSaveable { mutableStateOf(false) }
    var editingExercises by rememberSaveable { mutableStateOf(false) }
    var editingReferences by rememberSaveable { mutableStateOf(false) }
    var importingReferences by rememberSaveable { mutableStateOf(false) }
    var planEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    val initial = runCatching { prefs.schedule() }.getOrElse { GymCalendar() }
    val storedDays = ctx.draft("training.weekdays")?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet()
    val days = storedDays ?: latestPplDays14(initial,ctx.today)
    val schedule = pplWeek14(days)
    val plan = remember(book, settings.facility, settings.homeEquip, settings.exercisePreferences) {
        onboardingPpl14(book, settings.facility, settings.homeEquip, settings.exercisePreferences)
    }

    Panel {
        Txt(tr("Где тренируешься?", "Where do you train?"), 19, bold = true)
        WrapActions {
            Pill(tr("Зал", "Gym"), settings.facility == "gym") {
                ctx.update { it.copy(settings=it.settings.copy(facility="gym")) }
            }
            Pill(tr("Дома", "Home"), home) {
                ctx.update { it.copy(settings=it.settings.copy(facility="home",homeEquip =
                    if (it.settings.facility == null && it.settings.homeEquip.isEmpty()) setOf("W") else it.settings.homeEquip)) }
            }
        }
        if (home) {
            Txt(tr("Домашнее оборудование для шаблона", "Equipment for the home template"), 14, Muted)
            WrapActions {
                homeOptions14.forEach { code ->
                    Pill(if (code == "PU") tr("Турник", "Pull-up bar") else gearTitle(code), code in settings.homeEquip) {
                        ctx.update {
                            val previous = it.settings.homeEquip
                            it.copy(settings=it.settings.copy(homeEquip=if (code in previous) previous-code else previous+code))
                        }
                    }
                }
            }
        }
        Pill(tr("Один набор: гриф и пары блинов", "One inventory: bar and plate pairs")) { editingRack = true }
        Pill(tr("Предпочтения для шаблона", "Template exercise preferences")) { editingExercises = true }
        Txt(tr("С нуля: шкала начнётся с первого подходящего подхода.",
            "Starting fresh: your first eligible set calibrates the scale."),13,Muted)
        Pill(tr("Указать ориентир вручную", "Set a manual strength target")) { editingReferences = true }
        Pill(tr("Импортировать ориентиры", "Import strength targets")) { importingReferences = true }
    }

    Panel {
        Txt(tr("План и расписание", "Plan and schedule"), 19, bold = true)
        if (active) Txt(tr("Для смены плана сначала заверши тренировку.", "Finish your workout before changing plans."), 14, Muted)
        if (!active) {
            WrapActions {
                listOf("free","manual","import").forEach { mode ->
                    Pill(mode14(mode), settings.initMode == mode) {
                        if (mode == "free") confirmation = mode
                        else {
                            ctx.update { it.copy(settings=it.settings.copy(initMode=mode)) }
                            planEditor = mode
                        }
                    }
                }
            }
        }
        Txt(tr("PPL · три дня в неделю", "PPL · three days per week"), 16, bold = true)
        Txt(tr("Выбери три дня. Первый — жим, второй — тяга, третий — ноги.",
            "Choose three days. First is push, second pull, third legs."), 13, Muted)
        WrapActions {
            for (n in 1..7) {
                val chosen = n in days
                Pill(weekday14(n), chosen) {
                    val next = if (chosen) days-n else if (days.size < 3) days+n else days
                    ctx.saveDraft("training.weekdays",next.sorted().joinToString(","))
                }
            }
        }
        split.forEachIndexed { index, name ->
            val title = when (name) {
                "Push" -> tr("Жим","Push")
                "Pull" -> tr("Тяга","Pull")
                else -> tr("Ноги","Legs")
            }
            val day = days.sorted().getOrNull(index)?.let { weekday14(it)+" · " }.orEmpty()
            Txt(day+title,15,bold=true)
            val moves = plan.find { it.title == name }?.items.orEmpty()
            if (moves.isEmpty()) Txt(tr("Нет подходящих упражнений", "No matching movements"), 13, Muted)
            else moves.forEach { target ->
                Txt((book.find(target.name)?.label() ?: target.name)+" · ${target.sets} × ${target.reps}", 13,
                    Muted, lines=Int.MAX_VALUE)
            }
        }
        Txt(tr("Вес не задан. Применение шаблона не создаёт тренировок.",
            "Weights are unset. Applying the template creates no workouts."), 13, Muted)
        Primary(tr("Применить PPL", "Apply PPL"), !active && schedule != null && plan.size == 3) { confirmation = "ppl" }
    }

    Panel {
        Txt(tr("Усилие и отдых", "Effort and rest"), 19, bold = true)
        WrapActions {
            Pill("RIR",!settings.useRpe) { ctx.update { it.copy(settings=it.settings.copy(useRpe=false)) } }
            Pill("RPE",settings.useRpe) { ctx.update { it.copy(settings=it.settings.copy(useRpe=true)) } }
        }
        Txt(tr("RIR — сколько повторов осталось. RPE — оценка усилия.",
            "RIR is reps left. RPE is perceived exertion."), 13, Muted)
        var rest by rememberSaveable { mutableStateOf(ctx.draft("training.rest") ?: settings.restSeconds.toString()) }
        Field(tr("Отдых, сек.", "Rest, seconds"), rest, number=true) { n ->
            rest=n
            val secs=n.toIntOrNull()?.takeIf { it in 1..3600 }
            ctx.update { it.copy(settings=if(secs==null) it.settings else it.settings.copy(restSeconds=secs),
                onboarding=it.onboarding.copy(draft=it.onboarding.draft + ("training.rest" to n))) }
        }
        if ((rest.toIntOrNull() ?: 0) !in 1..3600)
            Txt(tr("Не сохранено. Введи 1–3600 секунд.", "Not saved. Enter 1–3600 seconds."), 13, Muted)
    }
    if (editingRack) OnboardingRack14({ editingRack=false }) {
        ctx.applyLegacy(mapOf("rack" to it.encodeRack())) { state -> state }
    }
    if (editingExercises) OnboardingPreferences14(ctx) { editingExercises=false }
    if (editingReferences) OnboardingReferences14(ctx) { editingReferences=false }
    if (importingReferences) OnboardingReferenceImport14(ctx) { importingReferences=false }
    if (planEditor == "manual") ProgramBuilder { planEditor=null }
    if (planEditor == "import") PlanEditor { planEditor=null }
    confirmation?.let { requested ->
        val start = ctx.today.plusDays(1)
        val canApply = !active && (requested != "ppl" || (schedule != null && plan.size == 3))
        AlertDialog(
            onDismissRequest={ confirmation=null },
            title={ Text(if(requested=="ppl") tr("Применить PPL?", "Apply PPL?") else tr("Убрать фиксированное расписание?", "Remove the fixed schedule?")) },
            text={ Text(if(requested=="ppl") tr(
                "Текущий план заменится. Новое расписание с $start заменит будущие дни и переносы. Записанные занятия останутся.",
                "This replaces your current plan. From $start it replaces future calendar days and moves. Logged workouts stay."
            ) else tr(
                "С $start будущие дни и переносы исчезнут из календаря. План и записанные занятия останутся.",
                "Future calendar days and moves are removed from $start. Your plan and logged workouts stay."
            )) },
            confirmButton={
                var failed by remember(requested) { mutableStateOf(false) }
                Column {
                    TextButton(enabled=canApply, onClick={
                        val fresh=runCatching { prefs.schedule().revise(start, if (requested=="ppl") requireNotNull(schedule) else emptyMap()) }.getOrNull()
                        if (fresh==null) failed=true else {
                            val change=buildMap {
                                put("schedule",fresh.encodeCalendar())
                                if (requested=="ppl") {
                                    val encoded=planJson(plan)
                                    val previous=prefs.getString("plan",null)
                                    if(previous!=null && previous!=encoded) put("priorPlan",previous)
                                    put("plan",encoded)
                                }
                            }
                            ctx.applyLegacy(change) { it.copy(settings=it.settings.copy(initMode=requested)) }
                            confirmation=null
                        }
                    }) { Text(tr("Применить", "Apply")) }
                    if (failed) Text(tr("Расписание не изменено", "Schedule not changed"))
                }
            },
            dismissButton={ TextButton(onClick={ confirmation=null }) { Text(tr("Отмена","Cancel")) } }
        )
    }
}

@Composable
fun OnboardingTrainingSummary(ctx: OnboardingPaneContext) {
    val s = ctx.state.settings
    PairLine(tr("Способ настройки плана","Plan setup"), mode14(s.initMode))
    PairLine(tr("Усилие и отдых","Effort and rest"),
        (if(s.useRpe) "RPE" else "RIR") + " · " + s.restSeconds + tr(" сек.", " s"))
}

@Composable
private fun OnboardingRack14(close: () -> Unit, save: (Rack) -> Unit) {
    val prefs=LocalContext.current.prefs()
    val baseline=remember { runCatching { prefs.rack() }.getOrElse { Rack() } }
    var bar by rememberSaveable { mutableStateOf(baseline.bar.inputText()) }
    val counts=remember { mutableStateMapOf<Double,Int>().apply { putAll(baseline.pairs) } }
    Sheet(tr("Гриф и блины", "Bar and plates"), close) {
        Field(tr("Масса грифа, кг", "Bar weight, kg"),bar,number=true) { bar=it }
        Txt(tr("Пара = по одному блину с каждой стороны.", "A pair means one plate on each side."), 14, Muted)
        plateSizes.forEach { kg ->
            val n=counts[kg]?:0
            PairLine(kg.inputText()+tr(" кг", " kg"), n.toString())
            WrapActions {
                Pill(tr("− пара", "− pair")) { if(n>0) counts[kg]=n-1 }
                Pill(tr("+ пара", "+ pair")) { if(n<20) counts[kg]=n+1 }
            }
        }
        Primary(tr("Сохранить инвентарь", "Save inventory"), (bar.num() ?: 0.0) in .001..100.0) {
            save(Rack(bar.num()!!,counts.toMap())); close()
        }
    }
}

@Composable
private fun OnboardingPreferences14(ctx: OnboardingPaneContext, close: () -> Unit) {
    val settings=ctx.state.settings
    val book=LocalBook.current
    var query by rememberSaveable { mutableStateOf("") }
    Sheet(tr("Предпочтения упражнений","Exercise preferences"),close) {
        Field(tr("Поиск", "Search"),query) { query=it }
        Txt(tr("Избранные идут первыми в шаблоне; исключённые в него не попадут.",
            "Preferred movements come first in the template; excluded ones are hidden from it."),13,Muted)
        val candidates=book.visible().filter { it.matches(query) &&
            (settings.facility!="home" || homeAllowed14(it,settings.homeEquip)) }
            .sortedByDescending { it.id in settings.exercisePreferences }
        if(candidates.isEmpty()) Txt(tr("Ничего не найдено","No matching movements"),14,Muted)
        if(candidates.size>18) Txt(tr("Уточни поиск, чтобы увидеть нужное упражнение.","Narrow the search to find another movement."),13,Muted)
        candidates.take(18).forEach { m ->
            Txt(m.label(),16,bold=true)
            val choice=settings.exercisePreferences[m.id]
            WrapActions {
                listOf("preferred","avoid").forEach { tag ->
                    val label=if(tag=="preferred") tr("Предпочитаю","Prefer") else tr("Исключить","Exclude")
                    Pill(label,choice==tag) {
                        ctx.update {
                            val map=it.settings.exercisePreferences
                            it.copy(settings=it.settings.copy(exercisePreferences=if(map[m.id]==tag) map-m.id else map+(m.id to tag)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingReferences14(ctx: OnboardingPaneContext, close: () -> Unit) {
    val book=LocalBook.current
    val prefs=LocalContext.current.prefs()
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var kg by rememberSaveable { mutableStateOf("") }
    val movement=book.all.firstOrNull { it.id==chosen }
    Sheet(tr("Силовые ориентиры","Strength calibration"),close) {
        Txt(tr("Если не указать ориентир, личная шкала начнётся с первого подходящего подхода.",
            "Without a target, your personal scale starts on the first eligible set."),14,Muted)
        Txt(tr("Ручной ориентир не создаёт подход, тренировку или рекорд. Это вес для 1500 игровых очков силы, не совет о нагрузке.",
            "A manual target never creates a set, workout, or PR. It is the weight for 1500 game strength points, not a load recommendation."),13,Muted)
        Field(tr("Упражнение", "Movement"),query) { query=it; chosen=null; kg="" }
        if(movement==null && query.isNotBlank()) book.visible().filter { it.matches(query) }.take(12).forEach { m ->
            Pill(m.label()) {
                val last=ctx.diary.calibrationFacts.filter { it.movementId==m.id }
                    .maxWithOrNull(compareBy<RankCalibrationRecord> { it.atMs }.thenBy { it.id })
                chosen=m.id
                kg=if(last==null) prefs.getString("target:"+m.name,"").orEmpty() else last.referenceKg?.inputText().orEmpty()
            }
        }
        if(movement!=null) {
            Txt(movement.label(),16,bold=true)
            Field(tr("Ориентир, кг", "Target, kg"),kg,number=true) { kg=it }
            val target=kg.num()
            Primary(tr("Сохранить ориентир", "Save target"), kg.isBlank() || (target ?: 0.0) in .1..2000.0) {
                val value=kg
                val fact=RankCalibrationRecord(uid(),movement.id,now(),ZoneId.systemDefault().id,target)
                ctx.vm.write {
                    saveCalibration(fact)
                    prefs.edit().putString("target:"+movement.name,value).apply()
                }
                close()
            }
            Txt(tr("Пустое поле возвращает личную шкалу.","Leave blank to return to personal calibration."),13,Muted)
        }
    }
}
