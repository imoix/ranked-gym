package dev.rankedgym

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: GymVM by viewModels()
    private lateinit var appLock26:AppLockHost26

    private var requestTraining by mutableIntStateOf(0)
    private var requestSupplements by mutableIntStateOf(0)
    private var requestNutrition23 by mutableIntStateOf(0)

    override fun onStart(){super.onStart();appLock26.start26()}
    override fun onResume(){super.onResume();appLock26.resume26()}
    override fun onPause(){appLock26.pause26();super.onPause()}
    override fun onStop(){appLock26.stop26();super.onStop()}

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.action == "dev.rankedgym.TRAIN") requestTraining++
        if (intent.action == "dev.rankedgym.SUPPLEMENTS") requestSupplements++
        if (intent.action == MOTIVATION_23_NUTRITION_LINK) requestNutrition23++
    }

    override fun onSaveInstanceState(outState:Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("rg.route.training",requestTraining)
        outState.putInt("rg.route.supplements",requestSupplements)
        outState.putInt("rg.route.nutrition",requestNutrition23)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLock26=AppLockHost26(this)
        requestTraining=savedInstanceState?.getInt("rg.route.training") ?: 0
        requestSupplements=savedInstanceState?.getInt("rg.route.supplements") ?: 0
        requestNutrition23=savedInstanceState?.getInt("rg.route.nutrition") ?: 0
        enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (savedInstanceState == null && intent.action == "dev.rankedgym.TRAIN") requestTraining++
        if (savedInstanceState == null && intent.action == "dev.rankedgym.SUPPLEMENTS") requestSupplements++
        if (savedInstanceState == null && intent.action == MOTIVATION_23_NUTRITION_LINK) requestNutrition23++
        setContent { AppLockGate26(appLock26) { App(vm, requestTraining, requestSupplements,requestNutrition23) } }
    }
}

fun Context.prefs() = getSharedPreferences("profile", Context.MODE_PRIVATE)

@Composable
fun App(vm: GymVM, requestTraining: Int, requestSupplements: Int = 0, requestNutrition23:Int = 0) {
    val context = LocalContext.current
    val prefs = context.prefs()
    val profileStore = remember(context.applicationContext) { context.profileStore14() }
    val uiScope = rememberCoroutineScope()
    var seriesPlanRevision23 by remember { mutableIntStateOf(0) }
    var blockRaw by remember { mutableStateOf(prefs.getString("block", null)) }
    var schedule by remember { mutableStateOf(prefs.schedule()) }
    var book by remember { mutableStateOf(prefs.book()) }
    var workspace17 by remember { mutableStateOf(runCatching { prefs.readProgramWorkspace17() }.getOrNull()) }
    var rotation by remember { mutableStateOf(prefs.plan().map { it.title }.ifEmpty { split }) }
    DisposableEffect(prefs) {
        val observer =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
                if (k == "restAlerts" || k == null) RestTimer.refreshAlerts(context, prefs.getBoolean("restAlerts", true))
                if (k == null || k in setOf("en", "glass", "water", "kcal")) refreshWidgets(context)
                if (k == null || k in setOf("plan","block","schedule",PROGRAM_WORKSPACE_KEY17)) seriesPlanRevision23++
                if (k == "block" || k == null) blockRaw = prefs.getString("block", null)
                if (k == PROGRAM_WORKSPACE_KEY17 || k == null)
                    workspace17 = runCatching { prefs.readProgramWorkspace17() }.getOrNull()
                if (k == "library" || k == null) book = prefs.book()
                if (k == "schedule" || k == null) schedule = prefs.schedule()
                if (k == "plan" || k == null)
                    rotation = prefs.plan().map { it.title }.ifEmpty { split }
            }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    var profile by remember { mutableStateOf<ProfileState14?>(null) }
    var profileReadError by remember { mutableStateOf(false) }
    var reloadProfile by remember { mutableIntStateOf(0) }
    var editProfile by rememberSaveable { mutableStateOf(false) }
    var firstRunDismissed by remember { mutableStateOf(false) }
    var profileUpdateError by remember { mutableStateOf(false) }
    val en = profile?.settings?.english ?: prefs.getBoolean("en", false)
    val access26=observeAccessibility26()
    val lowMotion26=systemReduced23() || access26.reduced
    val trainingState26=rememberSaveableStateHolder()
    LaunchedEffect(profileStore, reloadProfile) {
        profileReadError = false
        profile = null
        try {
            vm.data.finishRestore(prefs)
            val initial = profileStore.read()
            vm.data.freezeLegacyRankFacts(prefs.portable(), ZoneId.systemDefault().id)
            rotation = prefs.plan().map { it.title }.ifEmpty { split }
            book = prefs.book()
            schedule = prefs.schedule()
            workspace17 = runCatching { prefs.readProgramWorkspace17() }.getOrNull()
            profile = initial
            profileStore.state.collect { profile = it }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            profileReadError = true
        }
    }
    if (profile != null) {
        val dao = remember(context.applicationContext) { GymDb.get(context.applicationContext).supplements21() }
        SupplementReminderBinding21(dao)
        Motivation23Binding(vm.data)
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var diarySessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var rankPolicyOpen by rememberSaveable { mutableStateOf(false) }
    var bodyOpen by rememberSaveable { mutableStateOf(false) }
    var trainingHandled26 by rememberSaveable {mutableIntStateOf(0)}
    var supplementHandled26 by rememberSaveable {mutableIntStateOf(0)}
    var nutritionHandled26 by rememberSaveable {mutableIntStateOf(0)}
    LaunchedEffect(requestTraining) {
        if(requestTraining>trainingHandled26){trainingHandled26=requestTraining; bodyOpen=false;tab=1}
    }
    var supplementsOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(requestSupplements) {
        if (requestSupplements > supplementHandled26) {
            supplementHandled26=requestSupplements
            bodyOpen = false
            tab = 2
            supplementsOpen = true
        }
    }
    LaunchedEffect(requestNutrition23){if(requestNutrition23>nutritionHandled26){nutritionHandled26=requestNutrition23;bodyOpen=false;tab=2;supplementsOpen=false}}
    var suggested by rememberSaveable { mutableStateOf<String?>(null) }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            zone = ZoneId.systemDefault()
            date = LocalDate.now()
            delay(15000)
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val gameDb23=remember(context.applicationContext){GymDb.get(context.applicationContext)}
    if(profile != null) SeriesActivityBinding23(gameDb23.series23(),gameDb23.achievements23(),date,seriesPlanRevision23,book)
    CompositionLocalProvider(
        LocalEnglish provides en, LocalBook provides book,
        LocalAccess26 provides access26, LocalReduced26 provides lowMotion26,
    ) {
        ProvideHealthAccess24(profile!=null,date,zone) {
        AppearanceProvider26(profile?.settings) {
            Box(Modifier.fillMaxSize().background(Ink)) {
                GlassBackdrop(Modifier.matchParentSize())
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    val s = state
                    val profileState = profile
                    if (profileReadError) {
                        Page(tr("Не удалось загрузить данные", "Could not load data")) {
                            Txt(tr("Проверь свободное место и попробуй ещё раз.",
                                "Check available storage and try again."), 15, Muted)
                            Primary(tr("Повторить", "Try again")) { reloadProfile++ }
                        }
                        return@Column
                    }
                    if (s == null || profileState == null) {
                        LinearProgressIndicator()
                        return@Column
                    }
                    if (profileUpdateError) {
                        PairLine(tr("Настройки не сохранены", "Settings not saved"), tr("Повтори попытку", "Try again"))
                    }

                    val trainingKey26="train:"+s.active?.id.orEmpty()
                    var previousTrainingKey26 by rememberSaveable{mutableStateOf(trainingKey26)}
                    LaunchedEffect(trainingKey26){
                        if(previousTrainingKey26!=trainingKey26)trainingState26.removeState(previousTrainingKey26)
                        previousTrainingKey26=trainingKey26
                    }
                    val calendar =
                        remember(schedule, date, zone, s, rotation) {
                            CalendarView(schedule, date, rotation, s.finishedDays())
                        }
                    val legacyNext =
                        calendar.next?.title
                            ?: rotation[
                                (s.history
                                    .firstNotNullOfOrNull { session ->
                                        rotation.indexOf(session.title).takeIf { it >= 0 }
                                    }
                                    ?.plus(1) ?: 0) % rotation.size]
                    val program17=workspace17?.takeIf { it.active!=null }
                    val uiFree17=tr("Свободная","Freestyle")
                    val recommended17=remember(program17,date,s,book) { program17?.let { s.recommendedProgram17(it,date,book) } }
                    val next=if(program17!=null) recommended17?.frozen?.day?.title ?: uiFree17 else legacyNext
                    var earlyProgram17 by remember { mutableStateOf<ProgramStart17?>(null) }
                    var early by remember { mutableStateOf(false) }
                    fun launchWorkout(name: String) {
                        if (s.active == null) vm.write { start(Session(title = name)) }
                        tab = 1
                    }
                    fun beginProgram17(plan:ProgramStart17?=null,separate:Boolean=false) {
                        if(s.active==null) {
                            if(plan==null) {
                                vm.write { start(Session(title=uiFree17)) }
                            } else {
                                val snapshot=if(separate) FrozenProgramDay17(plan.frozen.programId,plan.frozen.revision,
                                    plan.frozen.source,plan.frozen.day,scheduled=false) else plan.frozen
                                val raw=encodeFrozenProgramDay17(snapshot)
                                vm.write { start(Session(title=snapshot.day.title,frozenProgram17=raw)) }
                            }
                        }
                        tab=1
                    }
                    val onProgramStart17:(ProgramStart17?)->Unit = { plan ->
                        if(s.active==null && plan?.appointment?.date?.let { it>date }==true)
                            earlyProgram17=plan
                        else beginProgram17(plan)
                    }
                    earlyProgram17?.let { plan ->
                        ProgramStartPreview17(plan,date,{ earlyProgram17=null;suggested=null }) {
                            earlyProgram17=null
                            beginProgram17(plan,separate=true)
                        }
                    }
                    val requestStart: (String) -> Unit = { name ->
                        if (
                            s.active == null &&
                                calendar.next?.title == name &&
                                calendar.next.date > date
                        )
                            early = true
                        else launchWorkout(name)
                    }
                    if (early && calendar.next != null)
                        EarlyStart(
                            calendar,
                            {
                                early = false
                                suggested = null
                            },
                        ) {
                            early = false
                            launchWorkout(legacyNext)
                        }
                    BackHandler(tab != 0 || bodyOpen) {
                        if (bodyOpen) bodyOpen = false else tab = 0
                    }
                    val ranks = rememberRankTimeline(s, date)
                    val openDiary: (String) -> Unit = { id -> diarySessionId = id; tab = 1 }
                    if (rankPolicyOpen) RankPolicyEditor(s,date,vm) { rankPolicyOpen = false }
                    var priorRankState by remember { mutableStateOf<State?>(null) }
                    var priorRankDate by remember { mutableStateOf<LocalDate?>(null) }
                    LaunchedEffect(s, ranks.date) {
                        val previous = priorRankState
                        val reason = when {
                            previous == null -> "open-or-upgrade"
                            previous.sessions != s.sessions -> "session-history-changed"
                            previous.sets != s.sets -> "effort-history-changed"
                            previous.calibrationFacts != s.calibrationFacts -> "calibration-changed"
                            previous.pauseFacts != s.pauseFacts || previous.floorFacts != s.floorFacts || previous.rankOptions != s.rankOptions -> "policy-changed"
                            priorRankDate != ranks.date -> "selected-day-changed"
                            else -> null
                        }
                        if (reason != null) vm.data.rebuildRankDay(ranks.date,reason)
                        priorRankState = s; priorRankDate = ranks.date
                    }
                    CompositionLocalProvider(
                        LocalJournal provides s,
                        LocalCalendar provides calendar,
                        LocalBlock provides remember(blockRaw, book) { readBlock(blockRaw, book) },
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (bodyOpen) {
                                BodyJournalRoute14(vm, profileState.profile, date) { bodyOpen = false }
                            } else when (tab) {
                                0 ->
                                    Home(s,next,date,
                                        { if(program17!=null) onProgramStart17(recommended17) else requestStart(legacyNext) },
                                        { tab=4 },ranks,openDiary,program17!=null,recommended17?.appointment?.date) {
                                        muscle ->
                                        suggested =
                                            book.visible().firstOrNull { it.muscle == muscle }?.name
                                        if(program17!=null) onProgramStart17(recommended17) else requestStart(legacyNext)
                                    }
                                1 -> trainingState26.SaveableStateProvider(trainingKey26) {
                                    Training(
                                        s,
                                        vm,
                                        next,
                                        suggested,
                                        { suggested = null },
                                        requestStart,
                                        diarySessionId,
                                        { diarySessionId = null },
                                        program17,recommended17,onProgramStart17,
                                    )
                                }
                                2 -> {
                                    val nutritionContext=LocalContext.current
                                    val food=remember(nutritionContext) { GymDb.get(nutritionContext).foodJournal20() }
                                    NutritionMealRoute20(s,food,date,profileState.settings,profileState.profile,
                                        openSupplements=supplementsOpen, onOpenSupplements={ supplementsOpen=false })
                                }
                                3 -> StatsHub22(s, date, openDiary) { Stats(s, date, ranks, openDiary, onBody = { bodyOpen = true }, onRankPolicy = { rankPolicyOpen = true }) }
                                else ->
                                    Profile(
                                        s,
                                        profileState,
                                        { english ->
                                            uiScope.launch {
                                                try {
                                                    profileStore.update { it.copy(settings = it.settings.copy(english = english)) }
                                                    profileUpdateError = false
                                                } catch (cancel: CancellationException) {
                                                    throw cancel
                                                } catch (_: Exception) {
                                                    profileUpdateError = true
                                                }
                                            }
                                        },
                                        { editProfile = true },
                                        { bodyOpen = true },
                                        { bodyOpen = false; tab = 2; supplementsOpen = true },
                                    )
                            }
                        }
                    }
                    DashboardDock26(tab) { index -> bodyOpen = false; tab = index }
                    val onboardingVisible23=editProfile || (!profileState.onboarding.complete && !firstRunDismissed && s.sessions.isEmpty())
                    AwardsHost23(gameDb23.achievements23(),gameDb23.promotions23(),s.active!=null,
                        tab==0 && !bodyOpen && !rankPolicyOpen && !onboardingVisible23,
                        reduceMotion=lowMotion26)
                    if (onboardingVisible23) {
                        ProfileOnboarding(profileState, profileStore, s, vm, date, editingExisting = editProfile) {
                            firstRunDismissed = true
                            editProfile = false
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
fun Home(
    s: State,
    next: String,
    date: LocalDate,
    start: () -> Unit,
    openProfile: () -> Unit,
    timeline: RankUiTimeline,
    onDiary: (String) -> Unit,
    modernProgram17:Boolean=false,
    nextProgramDate17:LocalDate?=null,
    add: (Muscle) -> Unit,
) {
    val c = LocalContext.current
    val scores = timeline.scores
    var allGroups by remember { mutableStateOf(false) }
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var active by remember { mutableStateOf<Muscle?>(null) }
    var body by remember { mutableStateOf<BodyView?>(null) }
    var camera18 by rememberSaveable(stateSaver=BodyCameraSaver18) { mutableStateOf(BodyCamera18()) }
    var full18 by rememberSaveable { mutableStateOf(false) }
    var modelStatus18 by remember { mutableStateOf(BodyModelStatus18.LOADING) }
    val gameDb23=remember(c.applicationContext){GymDb.get(c.applicationContext)}
    val xp23=gameDb23.xpJournal23()
    val legacy23=c.prefs().getInt("prestige",0)
    val career23 by remember(xp23,legacy23){xp23.careerFlow23(legacy23)}.collectAsState(initial=XpCareer23(legacy23))
    val level23 by produceState(s.level(legacy23),s,career23){ value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){Xp23.progress(s.xpLedger23(),career23).level} }
    val modes =
        if (LocalEnglish.current) listOf("Rank", "Anatomy", "Recovery", "Weekly load", "Physique")
        else listOf("Ранг", "Анатомия", "Восстановление", "Нагрузка за 7 дней", "Телосложение")
    val group = active
    val weekNumber =
        if(modernProgram17) null else LocalBlock.current?.slot(
            c.prefs().plan(),
            (LocalCalendar.current.next?.source ?: date).toEpochDay(),
        )
    val home=LocalAppearance26.current.layout()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val sceneHeight=(maxHeight*.55f).coerceIn(220.dp,520.dp)
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.rg),
                null,
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Txt("Ranked-gym", 21, bold = true, mod = Modifier.weight(1f))
            Pill("LVL $level23", true, action = openProfile)
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        home.visible.forEach { block -> key(block.id) { when(block) {
        Block26.RANK -> { RankBar(scores.body, true); RankTimelinePicker(timeline) }
        Block26.SERIES -> WeeklySeriesPanel23(gameDb23.series23(),s,date,LocalBook.current)
        Block26.BODY -> {
        Spacer(Modifier.height(5.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(modes[mode], 17, White, true)
            Pill(tr("На весь экран", "Full screen")) { full18=true }
            Txt(
                tr("Все группы  ›", "All groups  ›"),
                14,
                Accent,
                true,
                Modifier.clickable { allGroups = true }.padding(6.dp),
            )
        }
        val frame = RoundedCornerShape(26.dp)
        Box(Modifier.fillMaxWidth().height(sceneHeight).clip(frame).border(1.dp, GlassEdge, frame)) {
            if (!full18) {
                BodyPreview18(timeline.paint(mode,active),camera18,{camera18=it},{active=it},
                    Modifier.fillMaxSize(),onView={body=it},onStatus={modelStatus18=it})
                if (modelStatus18 == BodyModelStatus18.UNAVAILABLE) {
                    Box(Modifier.align(Alignment.BottomCenter).padding(10.dp)) {
                        Pill(tr("Список групп", "Muscle list")) {allGroups=true}
                    }
                }
            }
            GlassBackdrop(Modifier.matchParentSize().graphicsLayer { alpha = .38f }, true)
            Column(
                Modifier.align(Alignment.CenterEnd)
                    .padding(end = 6.dp, top = 6.dp, bottom = 6.dp)
                    .verticalScroll(rememberScrollState())
                    .clip(CircleShape)
                    .background(if(LocalGlassEffects.current) CardBg.copy(.96f) else CardBg)
                    .border(1.dp, GlassEdge, CircleShape)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                listOf(Mark.TARGET, Mark.BODY, Mark.RECOVER, Mark.LOAD, Mark.USER).forEachIndexed {
                    i,
                    mark ->
                    Orb(mark, modes[i], mode == i) { mode = i }
                }
                HorizontalDivider(
                    Modifier.width(48.dp).padding(vertical = 2.dp, horizontal = 8.dp),
                    color = Line,
                )
                Orb(Mark.TURN, tr("Вид сзади", "Rotate")) { body?.turn() }
                Orb(Mark.RESET, tr("Сбросить вид", "Reset")) { body?.reset() }
            }
        }
        Txt(
            when (mode) {
                0 ->
                    tr(
                        "Игровой рейтинг  ·  ${scores.groups.size} из 20 групп",
                        "Game rating  ·  ${scores.groups.size} of 20 groups",
                    )
                2 -> tr("Игровая оценка восстановления", "Estimated recovery • game indicator")
                4 -> tr("Виртуальное развитие мышц", "Virtual muscle development")
                else -> tr("Поверни модель или нажми на мышцу", "Rotate the model or tap a muscle")
            },
            12,
            Muted,
            mod = Modifier.align(Alignment.CenterHorizontally),
        )
        } // Body
        } } } // when, keyed block, ordered blocks
        if(home.visible.isEmpty()) Txt(tr("Все блоки скрыты. Изменить их можно в профиле.",
            "All blocks are hidden. Change them in Profile."),14,Muted)
        }
        Spacer(Modifier.height(4.dp))
        Panel {
            val title = s.active?.title ?: next
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(
                    if (s.active != null) tr("В процессе", "In progress")
                    else
                        (if(modernProgram17) nextProgramDate17 else LocalCalendar.current.next?.date)?.let { dayLabel(it,date) }
                            ?: tr("Далее по плану","Up next"),
                    13,
                    Accent,
                    true,
                    Modifier.weight(1f),
                )
                Txt(
                    if (s.active != null)
                        tr("Подходов: ", "Sets: ") + s.sets.count { it.session == s.active.id }
                    else if (weekNumber != null) tr("Неделя ", "Week ") + (weekNumber + 1)
                    else if (modernProgram17 || c.prefs().contains("plan")) tr("МОЙ ПЛАН", "MY PLAN")
                    else "PUSH / PULL / LEGS",
                    11,
                    Muted,
                    true,
                )
            }
            val target =
                if (modernProgram17 || c.prefs().contains("plan")) ""
                else
                    when (title) {
                        "Push" -> tr("Грудь, плечи и трицепс", "Chest, shoulders and triceps")
                        "Pull" -> tr("Спина и бицепс", "Back and biceps")
                        "Legs" -> tr("Ноги и ягодицы", "Legs and glutes")
                        else -> ""
                    }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(title, 21, bold = true, lines = 1, mod = Modifier.weight(1f, false))
                if (target.isNotBlank()) Txt("   $target", 13, Muted, lines = 1)
            }
            Primary(
                if (s.active == null) tr("Начать тренировку", "Start workout")
                else tr("Продолжить", "Continue"),
                action = start,
            )
        }
    }
    } // available home viewport
    if (allGroups)
        Sheet(tr("Все группы", "Muscle groups"), { allGroups = false }) {
            Muscle.entries.forEach { m ->
                Box(
                    Modifier.fillMaxWidth()
                        .clickable {
                            allGroups = false
                            active = m
                        }
                        .padding(vertical = 10.dp)
                ) {
                    PairLine(m.label(), rankLabel(scores.groups[m]?.rp))
                }
            }
        }
    if (full18) FullBodyScene18(timeline.paint(mode,active),camera18,{camera18=it},{mode=it},
        {active=it},{full18=false;start()},{full18=false;active=null})
    if (group != null && !full18) {
        Sheet(group.label(), { active = null }) {
            RankHistoryDetails(timeline,group) { id -> active = null; onDiary(id) }
            HorizontalDivider(color = Line)
            LocalBook.current.visible().filter { it.muscle == group }.forEach { Txt(it.label()) }
            Primary(tr("К тренировке", "Open workout")) {
                active = null
                add(group)
            }
        }
    }
}
