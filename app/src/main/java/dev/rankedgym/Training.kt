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
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlinx.coroutines.delay

internal fun List<Effort>.workRepetitions() = filterNot { it.warmup }.sumOf { it.repCount() }

@Composable
fun Training(
    s: State,
    vm: GymVM,
    next: String,
    suggested: String?,
    consume: () -> Unit,
    start: (String) -> Unit,
    diarySessionId: String? = null,
    closeDiarySession: () -> Unit = {},
    workspace17:ProgramWorkspace17?=null,
    recommended17:ProgramStart17?=null,
    startProgram17:(ProgramStart17?)->Unit={},
) {
    val book = LocalBook.current
    var browse by remember { mutableStateOf(false) }
    if (browse) MovementPicker(catalogue, emptyList(), { browse = false }, browse = true) {}
    val session = s.active
    val modern17=workspace17?.active
    val frozen17=remember(session?.frozenProgram17) { session?.programDay17() }
    val prefs = LocalContext.current.prefs()
    val block = LocalBlock.current
    val base = prefs.plan()
    val cal = LocalCalendar.current
    val date =
        cal.schedule.sourceDay(
            session?.started?.day() ?: cal.today,
            session?.title ?: cal.schedule.at(cal.today)?.title,
        )
    val plan =
        remember(block, base, date, book) { block?.resolve(base, date.toEpochDay(), book) ?: base }
    var blocks by rememberSaveable { mutableStateOf(false) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    val calendar = LocalCalendar.current
    var recordsOpen by rememberSaveable { mutableStateOf(false) }
    var growthOpen by rememberSaveable { mutableStateOf(false) }
    var maxCalc by rememberSaveable { mutableStateOf(false) }
    var standalonePlates by rememberSaveable { mutableStateOf(false) }
    var planDialog by rememberSaveable { mutableStateOf(false) }
    var workshop17 by rememberSaveable { mutableStateOf(false) }
    var workshopCalendar17 by rememberSaveable { mutableStateOf(false) }
    var atlasOpen19 by rememberSaveable { mutableStateOf(false) }
    var atlasPick19 by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var justFinished16 by rememberSaveable { mutableStateOf<String?>(null) }
    val diaryTarget = diarySessionId ?: justFinished16
    if (diaryTarget != null && s.history.any { it.id == diaryTarget }) DiaryWorkoutSheet(s, diaryTarget) {
        if (diarySessionId != null) closeDiarySession() else justFinished16 = null
    }
    if (session == null) {
        fun repeatWorkout(source: Session) {
            vm.write { start(Session(title = source.title, repeatId = source.id)) }
        }
        val free = tr("Свободная", "Freestyle")
        Page(tr("Тренировки", "Workouts")) {
            Panel {
                Txt(
                    (if(modern17!=null) recommended17?.appointment?.date else calendar.next?.date)
                        ?.let { dayLabel(it,calendar.today) } ?: tr("Следующая тренировка","Next in rotation"),
                    14,
                    Muted,
                )
                Txt(next, 23, bold = true)
                if(modern17==null) block?.slot(base,(calendar.next?.source ?: cal.today).toEpochDay())?.let {
                    Txt(tr("Неделя ","Week ")+(it+1)+" / "+block.weeks.size,14,Accent)
                }
                if(modern17!=null) {
                    PairLine(tr("Программа","Program"),modern17.name)
                    val appointment=recommended17?.appointment
                    if(appointment!=null && appointment.source!=appointment.date)
                        PairLine(tr("Исходный день","Original day"),appointment.source.toString())
                }
                Primary(tr("Начать","Start")) {
                    if(modern17!=null) startProgram17(recommended17) else start(next)
                }
                WrapActions {
                    if(workspace17!=null && modern17!=null) {
                        val performed=s.programHistory17(modern17.programId).map { it.second }
                            .filter { it.scheduled }.map { it.source to it.day.id }.toSet()
                        modern17.days.forEach { day ->
                            val chosen=resolveProgramStart17(workspace17,calendar.today,day.id,excluded=book.hidden)
                            if(chosen!=null && chosen.resolved.day.slots.all { book.resolve(it.movementId)!=null }) {
                                Pill(day.title) {
                                    if(chosen.frozen.scheduled && (chosen.frozen.source to day.id) in performed)
                                        startProgram17(chosen.copy(appointment=null,frozen=FrozenProgramDay17(
                                            chosen.frozen.programId,chosen.frozen.revision,chosen.frozen.source,chosen.frozen.day,
                                        )))
                                    else startProgram17(chosen)
                                }
                            }
                        }
                        Pill(free) { startProgram17(null) }
                    } else (plan.map { it.title }.ifEmpty { split } + free).forEach { name ->
                        Pill(name) { start(name) }
                    }
                }
            }
            WrapActions {
                Pill(tr("Календарь","Calendar"),true) {
                    if(modern17==null) calendarOpen=true else { workshopCalendar17=true;workshop17=true }
                }
                Pill(tr("Каталог", "Library"), true) { browse = true }
                Pill(tr("Блины", "Plates")) { standalonePlates = true }
                Pill(tr("Калькулятор 1ПМ", "1RM calculator")) { maxCalc = true }
                Pill(tr("Блоки","Blocks")) {
                    if(modern17==null) blocks=true else { workshopCalendar17=true;workshop17=true }
                }
                Pill(tr("Программы","Programs"),true) { workshopCalendar17=false;workshop17=true }
                Pill(if(modern17==null) tr("Мой план","My plan") else tr("Прежний редактор","Legacy editor")) { planDialog=true }
                Pill(tr("Рекорды", "Records")) { recordsOpen = true }
                Pill(tr("Прогрессия", "Progression")) { growthOpen = true }
                Pill(tr("Импорт заметок", "Import notes"), true) { importing = true }
                s.history.firstOrNull()?.let {
                    Pill(tr("Повторить", "Repeat")) { repeatWorkout(it) }
                }
            }
            if (modern17==null && !calendar.compatible)
                Txt(
                    tr(
                        "План изменился. Обнови дни в календаре. Пока действует цикл.",
                        "Plan changed. Update your schedule. Rotation is active for now.",
                    ),
                    14,
                    Accent,
                )
            Pill(tr("Атлас техники","Technique atlas")) { atlasOpen19=true }
            History(s, vm, ::repeatWorkout)
        }
        if (calendarOpen)
            WorkoutCalendar({ calendarOpen = false }) {
                calendarOpen = false
                start(it)
            }
        if (recordsOpen) RecordLog(s) { recordsOpen = false }
        if (blocks) BlockEditor(base, block) { blocks = false }
        if (growthOpen) {
            if(workspace17!=null && modern17!=null) ProgramGrowthScreen17(s,calendar.today,workspace17,recommended17) { growthOpen=false }
            else Growth(s,plan,date) { growthOpen=false }
        }
        if (maxCalc) MaxCalculator { maxCalc = false }
        if (standalonePlates) Plates("", { standalonePlates = false })
        if (planDialog) ProgramBuilder { planDialog = false }
        if(workshop17) ProgramWorkshop17(calendar.today,activeWorkout=false,busyDates=s.occupiedProgramDates17(),
            calendarInitially=workshopCalendar17) { workshop17=false }
        if (atlasOpen19) MovementPicker(book.visible(),emptyList(),{atlasOpen19=false}) { selected ->
            atlasOpen19=false;atlasPick19=selected.id
        }
        atlasPick19?.let(book::resolve)?.let { selected ->
            TechniqueAtlasWithPilot19(selected) { atlasPick19=null }
        }
        if (importing) ImportNotes(vm) { importing = false }
    } else
        key(session.id) {
            val originalPlan=when {
                session.repeatId!=null -> emptyList()
                frozen17!=null -> frozen17.day.slots.map { it.target() }
                session.frozenProgram17!=null || modern17!=null -> emptyList()
                else -> plan.find { it.title==session.title }?.items.orEmpty()
            }
            val prescribed = originalPlan.mapNotNull { t ->
                val original = t.movementId?.let(book::resolve) ?: book.find(t.name) ?: return@mapNotNull null
                val chosen = book.forDay(session.id, original)
                if (chosen.id in book.hidden && frozen17==null) null
                else if (chosen.id == original.id) t.copy(name = chosen.name, movementId = chosen.id)
                else t.replaceWith(chosen.name).copy(movementId = chosen.id)
            }
            val saved = s.sets.filter { it.session == session.id }
            val group = split.indexOf(session.title)
            val preferred = splitGroups.getOrNull(group).orEmpty()
            val choices =
                remember(group,book,prescribed,frozen17) {
                    val frozenMoves=if(frozen17==null) emptyList() else prescribed.mapNotNull { target ->
                        target.movementId?.let(book::resolve)
                    }
                    (book.visible()+frozenMoves).distinctBy { it.id }.sortedByDescending { it.muscle in preferred }
                }
            val old =
                s.history.find {
                    if (session.repeatId != null) it.id == session.repeatId
                    else if(frozen17!=null) it.programDay17()?.let { snapshot ->
                        snapshot.programId==frozen17.programId && snapshot.day.id==frozen17.day.id
                    }==true else it.title == session.title
                }
            val prior = s.sets.filter { it.session == old?.id && it.movementId !in book.hidden }
            var swap by remember { mutableStateOf(false) }
            var copying by remember { mutableStateOf<Movement?>(null) }
            var progress by remember { mutableStateOf<Movement?>(null) }
            if (choices.isEmpty()) {
                Page(tr("Каталог", "Library")) {
                    Txt(
                        tr(
                            "Все упражнения исключены. Верни упражнение или создай своё.",
                            "All exercises are hidden. Restore or create one.",
                        )
                    )
                    Primary(tr("Каталог", "Library")) { browse = true }
                }
            } else {
                val repeating = session.repeatId != null && prior.isNotEmpty()
                val repeatNames =
                    remember(session.id, prior, book, repeating) {
                        if (repeating) book.repeatNames(session.id, prior) else emptyList()
                    }
                fun keyFor(name: String, id: String? = null): String =
                    journalKey15(name, id ?: book.find(name)?.id)
                val remaining =
                    remember(repeatNames, saved, book) {
                        fun slot(e: Effort, key: String): String {
                            val link = e.link16() ?: return key
                            return "$key/${link.kind}/${link.round}/${link.slot}"
                        }
                        JournalRules.remaining(repeatNames.mapIndexed { index, n -> slot(prior[index], keyFor(n)) },
                            saved.map { slot(it, keyFor(it.name, it.movementId)) })
                    }
                val upcoming = remaining.firstOrNull()?.let { repeatNames[it] }
                var name by rememberSaveable {
                    mutableStateOf(
                        suggested
                            ?: book.lastChoice(session.id)?.name
                            ?: upcoming
                            ?: saved.lastOrNull { it.movementId !in book.hidden }?.name
                            ?: prescribed.firstOrNull()?.name
                            ?: prior.firstOrNull()?.name
                            ?: choices.first().name
                    )
                }
                LaunchedEffect(name, book) {
                    if (book.find(name)?.id in book.hidden && (frozen17==null || prescribed.none { it.name==name }))
                        name = choices.first().name
                }
                var form by rememberSaveable { mutableStateOf(false) }
                var target by rememberSaveable { mutableStateOf(false) }
                var edit by remember { mutableStateOf<Effort?>(null) }
                val activeKey = keyFor(name)
                val template =
                    remaining
                        .firstOrNull { keyFor(repeatNames[it]) == activeKey }
                        ?.let { prior[it] }
                        ?.takeIf { keyFor(it.name, it.movementId) == activeKey }
                val previous =
                    template
                        ?: saved.lastOrNull { keyFor(it.name, it.movementId) == activeKey }
                        ?: s.complete.lastOrNull { keyFor(it.name, it.movementId) == activeKey }
                val customs = remember { mutableStateMapOf<String, Muscle>() }
                val muscle =
                    customs[name]
                        ?: template?.muscle
                        ?: book.find(name)?.muscle
                        ?: previous?.muscle
                        ?: Muscle.CHEST
                val prescription = prescribed.find { keyFor(it.name, it.movementId) == activeKey }
                val rowsForGoal = saved.filter { keyFor(it.name, it.movementId) == activeKey }
                val warmDone = rowsForGoal.count { it.warmup }
                val workDone = rowsForGoal.size - warmDone
                var skipWarm by rememberSaveable(name) { mutableStateOf(false) }
                val cursor =
                    prescription
                        ?.takeIf { it.steps.isNotEmpty() }
                        ?.nextIndex(if (skipWarm) 8 else warmDone, workDone)
                val goal = cursor?.let { prescription?.steps?.getOrNull(it) }
                var plates by rememberSaveable { mutableStateOf(false) }
                var kg by
                    rememberSaveable(name, template?.id, cursor) {
                        mutableStateOf(
                            (if (goal != null) goal.kg
                                else if (cursor == null) prescription?.kg ?: previous?.kg
                                else previous?.kg)
                                ?.inputText() ?: ""
                        )
                    }
                var reps by
                    rememberSaveable(name, template?.id, cursor) {
                        mutableStateOf(
                            (goal?.reps ?: prescription?.reps ?: previous?.reps ?: 10).toString()
                        )
                    }
                var score by rememberSaveable(name) { mutableStateOf<Int?>(null) }
                var useRpe by rememberSaveable { mutableStateOf(prefs.getBoolean("useRpe", false)) }
                val movement = book.find(name) ?: template?.movement()
                var typedJson by rememberSaveable(activeKey, template?.id, cursor) {
                    mutableStateOf(template?.typedLoadJson)
                }
                val typedLoad = typedJson?.let(::decodeTypedLoad15)
                var sideKey by rememberSaveable(activeKey, template?.id) {
                    mutableStateOf(template?.side15?.name)
                }
                val side = sideKey?.let(TrainingSide15::valueOf)
                var kind by
                    rememberSaveable(name, template?.id, cursor) {
                        mutableStateOf(
                            if (goal?.warm == true) SetKind.WARMUP
                            else template?.kind ?: movement?.defaultKind() ?: SetKind.WORK
                        )
                    }
                var changeStructure16 by rememberSaveable { mutableStateOf(false) }
                val plannedLink17=if(goal?.warm==true || kind==SetKind.WARMUP) null else
                    frozen17?.linkFor17(session.id,movement?.id,workDone)
                var rawLink16 by rememberSaveable(activeKey,template?.id,plannedLink17?.round) {
                    mutableStateOf((template?.link16()?.copy(
                        id=session.id.take(36)+"-"+template.link16()!!.id.takeLast(36),
                    ) ?: plannedLink17)?.let(::encodeLink16))
                }
                var rawComplex16 by rememberSaveable(activeKey, template?.id) { mutableStateOf(template?.complex16Json) }
                val link16 = rawLink16?.let(::decodeLink16)
                val complex16 = rawComplex16?.let(::decodeComplex16)
                val activeLinks16 = saved.mapNotNull(Effort::link16)
                val warm = kind == SetKind.WARMUP
                var arms by
                    rememberSaveable(name, template?.id, cursor) {
                        mutableStateOf(
                            if (movement?.paired == true) previous?.arms ?: Arms.BOTH else null
                        )
                    }
                val notesByName = rememberSaveable { mutableStateOf(mapOf<String, String>()) }
                val note = notesByName.value[name].orEmpty()
                var notes by rememberSaveable { mutableStateOf(false) }
                var setNotes by rememberSaveable { mutableStateOf(false) }
                var pick by rememberSaveable { mutableStateOf(false) }
                var ending by rememberSaveable { mutableStateOf(false) }
                var current by remember { mutableLongStateOf(now()) }
                val context = LocalContext.current
                fun deadline(key: String) =
                    if (prefs.getString("restSession", null) == session.id) prefs.getLong(key, 0L)
                    else 0L
                var until by remember { mutableLongStateOf(deadline("restUntil")) }
                var paused by remember { mutableLongStateOf(deadline("pausedRest")) }
                DisposableEffect(session.id) {
                    val listener =
                        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
                            until = deadline("restUntil")
                            paused = deadline("pausedRest")
                        }
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                    onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
                }
                fun rest(deadline: Long, pauseMs: Long = 0) {
                    RestTimer.set(context, session.id, deadline, pauseMs)
                }
                var pendingSave16 by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(saved, pendingSave16) {
                    if (saved.any { it.id == pendingSave16 }) pendingSave16 = null
                }
                var commitError16 by remember { mutableStateOf(false) }
                val scroll = rememberScrollState()
                LaunchedEffect(suggested) {
                    if (suggested != null) {
                        name = suggested
                        consume()
                    }
                }
                LaunchedEffect(Unit) {
                    while (true) {
                        current = now()
                        delay(500)
                    }
                }
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll).padding(17.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(session.title, 24, White, true, Modifier.weight(1f), 1)
                        Txt(
                            clock(((current - session.started) / 1000).coerceAtLeast(0)),
                            17,
                            Muted,
                            true,
                        )
                    }
                    val restLabel16 = when {
                        paused > 0 -> tr("Пауза · ", "Paused · ") + clock((paused + 999) / 1000)
                        until > current -> tr("Отдых · ", "Rest · ") + clock(Rest.remaining(until,current))
                        else -> null
                    }
                    WorkoutFocusActions16(session, s.workoutNotes16,
                        if (group >= 0 && originalPlan.isNotEmpty()) "v1-split:" + group else null,
                        movement?.id, restLabel16,
                        { f,l -> vm.write { setSessionModes16(session.id,f,l) } },
                        { v -> vm.write { setWellbeing16(session.id,v) } },
                        { scope,id,body -> vm.write { if(body==null) removeNote16(scope,id)
                            else saveNote16(WorkoutNote16(scope,id,body)) } },
                        programLabel=session.title, movementLabel=movement?.label())
                    WrapActions {
                        Pill(
                            if (session.note == null) tr("+ Заметка", "+ Workout note")
                            else tr("Моя заметка", "Workout note"),
                            session.note != null,
                        ) {
                            notes = true
                        }
                        if (repeating)
                            repeatNames
                                .groupBy { it }
                                .forEach { (n, rows) ->
                                    val count = saved.count { it.name == n }
                                    Pill(
                                        "${exercise(n)?.label()?:n}  $count/${rows.size}",
                                        n == name,
                                    ) {
                                        name = n
                                    }
                                }
                    }
                    if (upcoming != null && name != upcoming) {
                        val nextLabel = exercise(upcoming)?.label() ?: upcoming
                        Pill(tr("Далее · ", "Next · ") + nextLabel, true) { name = upcoming }
                    }
                    if (notes)
                        Sheet(tr("Тренировка", "Workout"), { notes = false }) {
                            var text by rememberSaveable { mutableStateOf(session.note.orEmpty()) }
                            NoteInput(text, true) { text = it }
                            Primary(tr("Сохранить", "Save")) {
                                vm.write { annotate(session.id, text.trim().ifBlank { null }) }
                                notes = false
                            }
                        }
                    if (prescribed.size < originalPlan.size)
                        Txt(
                            tr(
                                "Исключённые упражнения плана скрыты.",
                                "Excluded plan items are hidden.",
                            ),
                            14,
                            Muted,
                        )
                    if (prescribed.isNotEmpty())
                        Strip {
                            prescribed.forEach { t ->
                                val done = saved.count { it.name == t.name && !it.warmup }
                                val title = book.find(t.name)?.label() ?: t.name
                                Pill("$title  $done/" + targetText(t), name == t.name) {
                                    name = t.name
                                }
                            }
                        }
                    WorkoutTimerControls16(session.id)
                    saved
                        .lastOrNull()
                        ?.takeIf { it.restSec == null }
                        ?.let { last ->
                            val elapsed = RestTimer.actualSeconds(context, session.id, last.id, last.recorded) ?: 0L
                            Pill(
                                tr("Начать подход · прошло ", "Start set · elapsed ") +
                                    clock(elapsed),
                                true,
                            ) {
                                RestTimer.actualSeconds(context, session.id, last.id, last.recorded)?.let { seconds ->
                                    vm.write { measure(last.id, seconds) }
                                    rest(0)
                                }
                            }
                        }
                    Panel {
                        Txt(exercise(name)?.label() ?: name, 19, bold = true)
                        WrapActions {
                            Pill(tr("Выбрать упражнение", "Choose exercise"), true) { pick = true }
                            if (movement != null) {
                                Pill(tr("Замена", "Swap")) { swap = true }
                                Pill(tr("Прогресс", "Progress")) { progress = movement }
                            }
                            if (!session.focus16 && movement?.equipment == "B")
                                Pill(tr("Блины", "Plates"), true) { plates = true }
                            if (!session.focus16) Pill("1RM") { target = true }
                            Txt(muscle.label(), 13, Muted)
                        }
                        if (goal != null) {
                            Txt(
                                tr("Цель ", "Target ") +
                                    (cursor!! + 1) +
                                    " · " +
                                    goalText(goal, movement?.defaultKind() == SetKind.HOLD),
                                15,
                                Accent,
                                true,
                            )
                            if (goal.warm)
                                Pill(tr("К рабочим подходам", "Skip warm-ups")) { skipWarm = true }
                            else if (skipWarm && workDone == 0)
                                Pill(tr("Вернуть разминку", "Restore warm-up")) { skipWarm = false }
                        } else if (cursor != null)
                            Txt(
                                tr("План упражнения выполнен", "Exercise targets complete"),
                                14,
                                Accent,
                            )
                        if (!session.focus16 && movement != null)
                            Pill(tr("Техника движения","Exercise technique"),true) { form=true }
                        Pill(tr("Связка и этапы", "Group and stages"), link16 != null || complex16 != null) {
                            changeStructure16 = true
                        }
                        link16?.let { PairLine(groupKind16(it.kind), tr("Раунд ", "Round ") + it.round + " / " + it.slot) }
                        complex16?.let { PairLine(workoutKind16(it.kind), it.stages.size.toString() + tr(" этапа", " stages")) }
                        if (complex16 == null) {
                            if (typedLoad == null) DumbbellOptions(movement, arms) { arms = it }
                            TypedLoadEditor15(movement, typedLoad) { typedJson = it?.let(::encodeTypedLoad15) }
                        }
                        SidePicker15(side) { sideKey = it?.name }
                        if (previous != null)
                            PairLine(
                                if (template != null) tr("По образцу", "From history")
                                else tr("Прошлый подход", "Previous set"),
                                effortLoadLabel15(previous) ?: ("${previous.kg.inputText()} × ${previous.reps}" +
                                    if (previous.kind == SetKind.HOLD) tr(" с", " s") else ""),
                            )
                        if (
                            previous != null && (previous.typedLoadJson != typedJson ||
                                (typedLoad == null && (kg.num() != previous.kg || reps.toIntOrNull() != previous.reps)))
                        )
                            Pill(tr("Вернуть вес и повторы", "Reuse weight and reps")) {
                                typedJson = previous.typedLoadJson
                                if (typedJson == null) {
                                    kg = previous.kg.inputText()
                                    reps = previous.reps.toString()
                                }
                            }
                        if (typedLoad == null && complex16 == null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Field(weightTitle(movement), kg, Modifier.weight(1f), true) {
                                kg = it
                            }
                            Field(countTitle(kind, arms), reps, Modifier.weight(1f), true) {
                                reps = it
                            }
                        }
                        if (typedLoad == null && complex16 == null) Strip {
                            Pill("−2.5") {
                                kg = ((kg.num() ?: 0.0) - 2.5).coerceAtLeast(0.0).inputText()
                            }
                            Pill("+2.5") { kg = ((kg.num() ?: 0.0) + 2.5).inputText() }
                            Pill("−1") {
                                reps = ((reps.toIntOrNull() ?: 1) - 1).coerceAtLeast(1).toString()
                            }
                            Pill("+1") { reps = ((reps.toIntOrNull() ?: 0) + 1).toString() }
                        }
                        WrapActions {
                            if(complex16 == null) KindButton(kind) { kind = it }
                            Pill(
                                tr("Заметка к подходу", "Set note"),
                                setNotes || note.isNotEmpty(),
                            ) {
                                setNotes = !setNotes
                            }
                        }
                        if (setNotes)
                            NoteInput(note, false) {
                                notesByName.value = notesByName.value + (name to it)
                            }
                        RatingPicker(
                            useRpe,
                            score,
                            { mode ->
                                useRpe = mode
                                prefs.edit().putBoolean("useRpe", mode).apply()
                            },
                        ) {
                            score = it
                        }
                        var assisted by rememberSaveable(name) { mutableStateOf(false) }
                        var techniqueViolation by rememberSaveable(name) { mutableStateOf(false) }
                        if (!warm) SetRecordFlags(assisted, techniqueViolation, { assisted = it }, { techniqueViolation = it })
                        val weight = kg.num() ?: -1.0
                        val count = reps.toIntOrNull() ?: 0
                        if(commitError16) Txt(tr("Подход не сохранён. Проверь поля.", "Set not saved. Check the fields."), 14, Accent)
                        Primary(
                            tr("Записать подход", "Save set"),
                            pendingSave16 == null && !(warm && complex16 != null) && (complex16 != null || typedLoad != null ||
                                    (weight in 0.0..2000.0 && count in 1..999)),
                        ) click@{
                            if (pendingSave16 != null || (warm && complex16 != null)) return@click
                            commitError16 = false
                            val item =
                                Effort(
                                    session = session.id,
                                    name = name,
                                    muscle = muscle,
                                    kg = if (typedLoad != null || complex16 != null) 0.0 else weight,
                                    reps = if (typedLoad != null || complex16 != null) 1 else count,
                                    rir = if (useRpe) null else score,
                                    rpe = if (useRpe) score else null,
                                    note = note.trim().ifBlank { null },
                                    warmup = warm,
                                    kind = kind,
                                    arms = arms,
                                    movementId = movement?.id,
                                    assisted = !warm && assisted,
                                    techniqueViolation = !warm && techniqueViolation,
                                    side15 = side,
                                ).let { item -> if (typedLoad == null || complex16 != null) item else item.withLoad15(typedLoad) }
                                    .withStructure16(link16, complex16)
                            pendingSave16 = item.id
                            val forName16 = name
                            vm.write {
                                try {
                                    save(item)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    pendingSave16 = null; commitError16 = true; return@write
                                }
                                score = null
                                assisted = false
                                techniqueViolation = false
                                notesByName.value = notesByName.value - forName16
                                setNotes = false
                                if (template == null) { rawLink16 = null; rawComplex16 = null }
                                RestTimer.recordSet(context, session.id, item.id, item.recorded,
                                    if (warm) 60 else prefs.getInt("restSeconds", 90))
                            }
                        }
                    }
                    if (saved.isEmpty())
                        Txt(
                            tr("Для собственного веса укажи 0 кг.", "For bodyweight enter 0 kg."),
                            13,
                            Muted,
                        )
                    Primary(
                        if (saved.isEmpty()) tr("Отменить тренировку", "Cancel workout")
                        else tr("Завершить тренировку", "Finish workout")
                    ) {
                        ending = true
                    }
                    if (saved.isNotEmpty())
                        Txt(countLabel26(saved.size,CountUnit26.SET,LocalEnglish.current), 17, bold = true)
                    saved.asReversed().forEach { item ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { edit = item }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) { SetRow(item) }
                            Glyph(Mark.ARROW, Muted, 18)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
                if (changeStructure16) SetStructureEditor16(link16, complex16, activeLinks16, kg.num(),
                    reps.toIntOrNull(), !warm && movement?.defaultKind() != SetKind.HOLD,
                    { changeStructure16 = false }) { newLink, newComplex ->
                        rawLink16 = newLink?.let(::encodeLink16)
                        rawComplex16 = newComplex?.let(::encodeComplex16)
                    }
                if (plates) Plates(kg, { plates = false }) { kg = it.inputText() }
                if(form && movement!=null) TechniqueAtlasWithPilot19(movement){form=false}
                if (target)
                    Sheet(tr("Ориентир силы", "Strength target"), { target = false }) {
                        val movementKey = movement?.id
                            ?: ("legacy:" + muscle.name + ":" + name.trim().lowercase(java.util.Locale.ROOT))
                        val savedReference = s.calibrationFacts.asSequence().filter { it.movementId == movementKey }
                            .maxWithOrNull(compareBy<RankCalibrationRecord> { it.atMs }.thenBy { it.id })
                        var ref by rememberSaveable(movementKey) {
                            mutableStateOf(if (savedReference == null) prefs.getString("target:" + name, "").orEmpty()
                                else savedReference.referenceKg?.inputText().orEmpty())
                        }
                        Txt(exercise(name)?.label() ?: name, 17, bold = true)
                        Txt(
                            tr(
                                "Какой расчётный максимум соответствует 1500 баллам силы? Оставь пустым для калибровки от первого подхода в 600 баллов. Это игровая шкала.",
                                "Set the estimated 1RM for 1500 strength points. Leave empty to calibrate from the first set at 600 points. This is a game scale.",
                            ),
                            14,
                            Muted,
                        )
                        Field(tr("Вес, кг", "Weight, kg"), ref, number = true) { ref = it }
                        Primary(
                            tr("Сохранить", "Save"),
                            ref.isBlank() || (ref.num() ?: 0.0) in 0.1..2000.0,
                        ) {
                            val targetKey = "target:" + name
                            val reference = RankCalibrationRecord(uid(), movementKey, now(), ZoneId.systemDefault().id, ref.num())
                            vm.write {
                                saveCalibration(reference)
                                prefs.edit().putString(targetKey, ref).apply()
                            }
                            target = false
                        }
                    }
                progress?.let { m ->
                    ProgressCard(
                        m,
                        { progress = null },
                        {
                            progress = null
                            copying = m
                        },
                    )
                }
                copying?.let { m ->
                    CreateMovement("", m, { copying = null }) { created ->
                        name = created.name
                        copying = null
                    }
                }
                if (swap && movement != null)
                    Alternatives(
                        movement,
                        (prescribed.map { it.name } + repeatNames).toSet(),
                        { swap = false },
                    ) { to, reason ->
                        val original =
                            originalPlan
                                .mapNotNull { target -> target.movementId?.let(book::resolve) ?: book.find(target.name) }
                                .find { book.forDay(session.id, it).id == movement.id }
                        val from =
                            original
                                ?: prior
                                    .mapNotNull { it.movement() }
                                    .find {
                                        repeating && book.forDay(session.id, it).id == movement.id
                                    }
                                ?: movement
                        val adjusted =
                            if (from == to) book.copy(swaps = book.swaps - from.id)
                            else book.swap(session.id, from.id, to.id, reason)
                        prefs.updateBook(adjusted)
                        name = to.name
                        swap = false
                    }
                if (pick)
                    MovementPicker(
                        choices,
                        if (repeating) emptyList() else prior,
                        { pick = false },
                    ) { selected ->
                        val n = selected.name
                        val g = selected.muscle
                        name = n
                        pick = false
                        if (exercise(n) == null) {
                            customs[n] = g
                        }
                    }
                edit?.let { item ->
                    Sheet(tr("Изменить подход", "Edit set"), { edit = null }) {
                        var k by remember { mutableStateOf(item.kg.inputText()) }
                        var r by remember { mutableStateOf(item.reps.toString()) }
                        var details by remember { mutableStateOf(item) }
                        Txt(exercise(item.name)?.label() ?: item.name)
                        var stageEdit16 by remember { mutableStateOf(false) }
                        val complex = details.complex16()
                        if (complex == null) SetModeEdit(details) { details = it }
                        else Pill(tr("Этапы", "Stages")) { stageEdit16 = true }
                        if(stageEdit16 && complex != null) SetStructureEditor16(details.link16(), complex,
                            activeLinks16, null,null,true,{ stageEdit16 = false }) { link, updated ->
                            if(updated != null) details = details.withStructure16(link,updated)
                        }
                        if (details.typedLoadJson == null && complex == null) {
                            Field(weightTitle(item.movement()), k, number = true) { k = it }
                            Field(countTitle(details.kind, details.arms), r, number = true) { r = it }
                        }
                        SidePicker15(details.side15) { details = details.copy(side15 = it) }
                        SetDetails(details) { details = it }
                        Primary(
                            tr("Сохранить", "Save"),
                            complex != null || details.typedLoadJson != null ||
                                ((k.num() ?: -1.0) in 0.0..2000.0 && (r.toIntOrNull() ?: 0) in 1..999),
                        ) {
                            val replacement = if (complex != null || details.typedLoadJson != null) details
                                else details.copy(kg = k.num()!!, reps = r.toInt())
                            vm.write { save(replacement) }
                            edit = null
                        }
                        Pill(tr("Удалить подход", "Remove set")) {
                            vm.write { delete(item) }
                            edit = null
                        }
                    }
                }
                if (ending) WorkoutFinishSheet16(session, saved, { ending = false }) { mode, manual, discard, show ->
                    vm.write {
                        val result = finishWorkout16(session.id, mode, now(), manual, discard)
                        if (result == FinishResult16.FINISHED || result == FinishResult16.DISCARDED || result == FinishResult16.ALREADY_CLOSED) {
                            RestTimer.closeSession(context,session.id)
                            ending = false
                            if (result == FinishResult16.FINISHED) justFinished16 = session.id
                        }
                        show(result)
                    }
                }
            }
        }
}

@Composable
fun EffortLine(e: Effort) {
    PairLine(
        (e.movement()?.label() ?: e.name) +
            (if (e.kind != SetKind.WORK) " · " + e.kind.title() else "") +
            (e.rir?.let { " · RIR $it" + if (it == 5) "+" else "" }
                ?: e.rpe?.let { " · RPE $it" }
                ?: ""),
        effortLoadLabel15(e) ?: ("${e.kg.inputText()} × ${e.reps}" + if (e.kind == SetKind.HOLD) tr(" с", " s") else ""),
        !e.warmup,
    )
}

@Composable
fun ImportNotes(vm: GymVM, close: () -> Unit) {
    val today = LocalDate.now()
    var text by rememberSaveable { mutableStateOf("") }
    var enteredDate by rememberSaveable { mutableStateOf("") }
    var duplicate by remember(text, enteredDate) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var acceptedIssues by rememberSaveable(text,enteredDate) { mutableStateOf(false) }
    val book = LocalBook.current
    val preview = remember(text, today) { parseNotesImport16(text, today) }
    val date = enteredDate.ifBlank { (preview.date ?: today).toString() }
    val day = runCatching { LocalDate.parse(date) }.getOrNull()
    val groups = remember(text) { mutableStateMapOf<String, Muscle>() }
    val locale = if (LocalEnglish.current) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("ru")
    Sheet(tr("Импорт одной тренировки", "Import one workout"), { if(!saving) close() }) {
        Field(tr("Дата ГГГГ-ММ-ДД", "Date YYYY-MM-DD"), date) { enteredDate = it.take(10) }
        Txt(tr("Примеры: 70 кг × 10, 45 lb × 8, bw × 10, hold 30 s, distance 100 m. Название можно записать строкой выше.",
            "Examples: 70 kg × 10, 45 lb × 8, bw × 10, hold 30 s, distance 100 m. Put the exercise name above the values."),
            14, Muted)
        Field(tr("Заметка", "Note"), text, multiline = true) { text = it.take(120001) }
        val mismatchedDate = preview.date != null && day != preview.date
        if (mismatchedDate || preview.dateConflict) Txt(tr(
            "Дата в тексте не совпадает с выбранной или указана неоднозначно. Исправь перед записью.",
            "The date in the note is inconsistent or ambiguous. Correct it before saving."),14,Accent)
        val units = mapOf(MassUnit15.KG to tr("кг", "kg"), MassUnit15.LB to "lb")
        val seconds = tr(" с"," s")
        val bw = tr("Свой вес","Bodyweight")
        val assumed = tr(" · предполагаем кг"," · assumed kg")
        fun label(r: NotesSet16): String = when(r.load.kind) {
            LoadKind15.EXTERNAL -> "${r.load.mass?.inputText()} ${units[r.load.massUnit]} × ${r.load.reps}"
            LoadKind15.BODYWEIGHT -> "$bw × ${r.load.reps}"
            LoadKind15.HOLD -> "${r.load.seconds}$seconds"
            LoadKind15.DISTANCE -> "${r.load.distance?.inputText()} ${r.load.distanceUnit?.name?.lowercase(locale)}"
            else -> r.load.kind.name
        } + if (r.assumedKg) assumed else ""
        preview.sets.groupBy { it.name }.forEach { (n,l) ->
            val matched = book.find(n)
            Txt(matched?.label() ?: n,16,bold=true)
            l.forEach { row -> Txt("${row.line}. ${label(row)}", 13, Muted) }
            if(matched?.dumbbell == true && l.any { it.load.kind == LoadKind15.EXTERNAL }) {
                Txt(tr("Вес одной гантели для силовой записи", "Strength entries use one dumbbell's weight"),13,Muted)
            }
            if(matched==null) Strip {
                Muscle.entries.forEach { m -> Pill(m.label(),groups[n]==m) { groups[n]=m } }
            } else Txt(matched.muscle.label(),13,Accent)
        }
        preview.issues.forEach { issue ->
            val detail=when(issue.reason) {
                NotesIssueReason16.NO_MOVEMENT -> tr("Нет названия упражнения","Missing exercise name")
                NotesIssueReason16.INVALID_LOAD -> tr("Значение вне диапазона","Invalid load")
                NotesIssueReason16.AMBIGUOUS -> tr("Неоднозначная строка","Ambiguous line")
                NotesIssueReason16.INVALID_DATE -> tr("Недопустимая дата","Invalid date")
                NotesIssueReason16.MULTIPLE_DATES -> tr("Несколько дат","Multiple dates")
                NotesIssueReason16.TOO_LONG -> tr("Слишком длинная запись","Input too long")
            }
            Txt("${issue.line}. $detail: ${issue.text}",13,Accent)
        }
        val verify=preview.issues.isNotEmpty() || preview.sets.any { it.assumedKg }
        if(verify && !preview.dateConflict && !mismatchedDate) Pill(
            tr("Подтверждаю единицы и пропуск отмеченных строк","Confirm units and skip flagged lines"),acceptedIssues) {
            acceptedIssues=!acceptedIssues
        }
        val canSave = day != null && day.year >= 1971 && day <= today && !preview.dateConflict && !mismatchedDate &&
            preview.sets.isNotEmpty() && (!verify || acceptedIssues) &&
            preview.sets.all { book.find(it.name)!=null || groups[it.name]!=null }
        if (duplicate) Txt(tr("Эти подходы уже существуют на выбранную дату. Проверь историю и корзину.",
            "These sets already exist on that date. Check history and Trash."),14,Accent)
        val label = tr("Из заметок","Notes")
        Primary(tr("Сохранить","Save") + " · ${preview.sets.size}", canSave && !saving) {
            if(!saving && canSave) {
                val t=day!!.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val session=Session(title=label,started=t,ended=t)
                val items=preview.sets.map { row ->
                    val m=book.find(row.name)
                    val kind=if(row.load.kind==LoadKind15.HOLD) SetKind.HOLD else SetKind.WORK
                    val load=if(m?.dumbbell==true && row.load.kind==LoadKind15.EXTERNAL)
                        row.load.copy(entry=MassEntry15.PER_DUMBBELL)
                    else row.load
                    Effort(session=session.id,name=m?.name ?: row.name,movementId=m?.id,
                        muscle=m?.muscle ?: groups.getValue(row.name),kind=kind,kg=0.0,reps=1,recorded=t).withLoad15(load)
                }
                saving=true
                vm.write {
                    try {
                        if(importHistory(session,items)) close() else duplicate=true
                    } finally { saving=false }
                }
            }
        }
    }
}
