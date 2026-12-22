package dev.rankedgym

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

val BodyCameraSaver18: Saver<BodyCamera18, Any> = listSaver(
    save = { listOf(it.azimuth, it.zoom, it.pan) },
    restore = { BodyCamera18(it[0], it[1], it[2]).checked() },
)

@Composable
fun BodyPreview18(
    model: PaintState,
    camera: BodyCamera18,
    onCamera: (BodyCamera18) -> Unit,
    onMuscle: (Muscle) -> Unit,
    modifier: Modifier = Modifier,
    pose: RigPose18 = RigPose18.NEUTRAL,
    amount: Float = 0f,
    onStatus: (BodyModelStatus18) -> Unit = {},
    onMetrics: ((RigFrameStats18) -> Unit)? = null,
    onView: (BodyView?) -> Unit = {},
) {
    val context = LocalContext.current
    val es3 = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        (am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x00030000
    }
    val owner = LocalLifecycleOwner.current
    val picked by rememberUpdatedState(onMuscle)
    val changed by rememberUpdatedState(onCamera)
    val provided by rememberUpdatedState(onView)
    val status by rememberUpdatedState(onStatus)
    val metrics by rememberUpdatedState(onMetrics)
    var bound by remember { mutableStateOf<BodyView?>(null) }
    val label = tr("Трёхмерная модель тела", "3D body model")
    if (!es3) {
        LaunchedEffect(Unit) { status(BodyModelStatus18.UNAVAILABLE) }
        Box(modifier.background(Ink), contentAlignment = Alignment.Center) {
            Txt(tr("Модель недоступна", "Model unavailable"), 15, Muted)
        }
        return
    }
    AndroidView(
        factory = { c -> BodyView(c) { picked(it) }.also { bound = it; provided(it) } },
        modifier = modifier.semantics { contentDescription = label },
        onRelease = { view ->
            if (bound === view) { bound = null; provided(null) }
            view.release()
        },
        update = { view ->
            view.observeCamera { changed(it) }
            view.observeStatus { status(it) }
            view.observeMetrics(if (onMetrics != null) ({ sample -> metrics?.invoke(sample) }) else null)
            view.restoreCamera(camera)
            view.paint(model)
            view.pose(pose, amount)
        }
    )
    DisposableEffect(owner, bound) {
        val view = bound
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) view?.onResume()
            if (event == Lifecycle.Event.ON_PAUSE) view?.onPause()
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view?.onResume() else view?.onPause()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun motionReduced18(): Boolean {
    val context = LocalContext.current
    var system by remember { mutableStateOf(!ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { system = !ValueAnimator.areAnimatorsEnabled() }
        }
        val attached = runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
            )
        }.isSuccess
        onDispose { if (attached) context.contentResolver.unregisterContentObserver(observer) }
    }
    return system
}

/** Full-screen companion to the compact Home preview, sharing its mode/group/camera state. */
@Composable
fun FullBodyScene18(
    model: PaintState,
    camera: BodyCamera18,
    onCamera: (BodyCamera18) -> Unit,
    onMode: (Int) -> Unit,
    onMuscle: (Muscle) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
    cue: RankPoseCue18? = null,
) {
    val owner = LocalLifecycleOwner.current
    val systemReduced=motionReduced18()
    val reduced=systemReduced || LocalReduced26.current
    var view by remember { mutableStateOf<BodyView?>(null) }
    var status by remember { mutableStateOf(BodyModelStatus18.LOADING) }
    var poseId by rememberSaveable { mutableStateOf(RigPose18.NEUTRAL.name) }
    val pose = RigPose18.valueOf(poseId)
    var playing by remember { mutableStateOf(false) }
    var phase by rememberSaveable { mutableFloatStateOf(0f) }
    var list by rememberSaveable { mutableStateOf(false) }
    var desiredFocus by rememberSaveable { mutableStateOf<String?>(null) }
    var modelRetry by rememberSaveable { mutableIntStateOf(0) }
    var localStill by rememberSaveable { mutableStateOf(false) }
    val still = reduced || localStill
    fun clearPose() { playing = false; phase = 0f; poseId = RigPose18.NEUTRAL.name }
    fun pickPose(next: RigPose18) {
        poseId = next.name
        phase = if (still) .5f else 0f
        playing = next != RigPose18.NEUTRAL && !still
    }
    val selectedAmount = if (pose == RigPose18.NEUTRAL) 0f else Rig18.transitionAmount(phase, still)
    LaunchedEffect(cue?.award?.token, status) {
        val award = cue?.award ?: return@LaunchedEffect
        if (status != BodyModelStatus18.LOADING) {
            cue.consumed(award.token)
            onMuscle(award.muscle)
            view?.focus(award.muscle)
            if (status == BodyModelStatus18.READY) pickPose(award.pose)
        }
    }
    LaunchedEffect(still) {
        if (still) {
            playing = false
            if (pose != RigPose18.NEUTRAL) phase = .5f
        }
    }
    LaunchedEffect(status, desiredFocus, view) {
        val group = Muscle.entries.firstOrNull { it.name == desiredFocus }
        if (group != null && status in listOf(BodyModelStatus18.READY, BodyModelStatus18.STATIC_FALLBACK)) {
            view?.let { body -> body.focus(group); desiredFocus = null }
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) playing = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(playing, still, pose) {
        if (!playing || still || pose == RigPose18.NEUTRAL) return@LaunchedEffect
        var previous = 0L
        while (phase < 1f) withFrameNanos { time ->
            if (previous > 0) phase = (phase + (time - previous) / 2_900_000_000f).coerceAtMost(1f)
            previous = time
        }
        playing = false
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Ink).safeDrawingPadding()) {
            val scrollHeight = maxHeight * .47f
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Txt(tr("Карта тела", "Body explorer"), 19, bold = true, mod = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Txt(tr("Закрыть", "Close"), 14) }
                }
                if (status == BodyModelStatus18.UNAVAILABLE || list) {
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (status == BodyModelStatus18.UNAVAILABLE) item {
                            Txt(tr("3D недоступно. Группы и дневник работают.", "3D unavailable. The list and workout still work."), 15, Muted)
                        }
                        items(Muscle.entries, key = { it.name }) { group ->
                            TextButton(onClick = {
                                onMuscle(group)
                                list = false
                                desiredFocus = group.name
                            }, modifier = Modifier.fillMaxWidth()) {
                                val rp = model.scores[group]?.rp
                                Row(Modifier.fillMaxWidth()) {
                                    Txt(group.label(), 16, bold = group == model.active, mod = Modifier.weight(1f))
                                    Txt(rp?.let { "$it RP" } ?: tr("Нет оценки", "Unrated"), 14, Muted)
                                }
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        key(modelRetry) {
                            BodyPreview18(model, camera, onCamera, onMuscle, Modifier.fillMaxSize(), pose,
                                selectedAmount, onStatus = { status = it },
                                onView = { view = it })
                        }
                        when (status) {
                            BodyModelStatus18.LOADING -> Txt(tr("Загрузка модели…", "Loading model…"), 14, Muted,
                                mod = Modifier.align(Alignment.Center))
                            BodyModelStatus18.STATIC_FALLBACK -> Txt(tr("Доступна статичная модель", "Static model available"),
                                14, Muted, mod = Modifier.align(Alignment.BottomStart))
                            else -> Unit
                        }
                    }
                }
                val labels = if (LocalEnglish.current) listOf("Rank", "Anatomy", "Recovery", "Weekly load", "Physique")
                    else listOf("Ранг", "Анатомия", "Восстановление", "Нагрузка за неделю", "Телосложение")
                Column(Modifier.fillMaxWidth().heightIn(max = scrollHeight).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    model.active?.let { group ->
                        Txt(group.label() + " · " + (model.scores[group]?.let { "${it.rp} RP" } ?: tr("Без оценки", "Unrated")),
                            16, bold = true)
                    }
                    Strip {
                        labels.forEachIndexed { i, label -> Pill(label, model.mode == i) { onMode(i) } }
                    }
                    Strip {
                        Pill(tr("Группы мышц", "Muscle groups"), list) { playing = false; list = !list }
                        if (status == BodyModelStatus18.UNAVAILABLE) {
                            Pill(tr("Повторить загрузку", "Retry model")) {
                                modelRetry++; status = BodyModelStatus18.LOADING; list = false
                            }
                        }
                        if (status != BodyModelStatus18.UNAVAILABLE) {
                            Pill(tr("Слева", "Turn left")) { view?.rotateBy(-.45f) }
                            Pill(tr("Справа", "Turn right")) { view?.rotateBy(.45f) }
                            Pill(tr("Спина", "Back view")) { view?.turn() }
                            Pill(tr("Приблизить", "Zoom in")) { view?.zoom(1.3f) }
                            Pill(tr("Отдалить", "Zoom out")) { view?.zoom(.77f) }
                            Pill(tr("Сбросить", "Reset view")) { view?.reset() }
                            model.active?.let { group -> Pill(tr("Фокус на мышце", "Focus muscle")) { view?.focus(group) } }
                        }
                    }
                    if (status == BodyModelStatus18.READY) {
                        Txt(tr("Экспериментальные позы", "Experimental poses"), 14, Muted)
                        Strip {
                            Pill(tr("Стойка", "Neutral"), pose == RigPose18.NEUTRAL, ::clearPose)
                            Pill(tr("Двойной бицепс", "Double biceps"), pose == RigPose18.FRONT_DOUBLE_BICEPS) { pickPose(RigPose18.FRONT_DOUBLE_BICEPS) }
                            Pill(tr("Грудь сбоку", "Side chest"), pose == RigPose18.SIDE_CHEST) { pickPose(RigPose18.SIDE_CHEST) }
                            Pill(tr("Широчайшие", "Lat spread"), pose == RigPose18.FRONT_LAT_SPREAD) { pickPose(RigPose18.FRONT_LAT_SPREAD) }
                            Pill(tr("Сгиб колена", "Knee bend"), pose == RigPose18.LEG_CHECK) { pickPose(RigPose18.LEG_CHECK) }
                        }
                        Strip {
                            if (!reduced) Pill(tr("Без анимации", "No animation"), localStill) {
                                playing = false
                                localStill = !localStill
                                if (localStill && pose != RigPose18.NEUTRAL) phase = .5f
                            }
                            if (pose != RigPose18.NEUTRAL) {
                                if (!still) Pill(if (playing) tr("Пауза", "Pause") else tr("Проиграть", "Play")) {
                                    if (phase >= 1f) phase = 0f
                                    playing = !playing
                                }
                                Pill(tr("Остановить позу", "Stop pose"), action = ::clearPose)
                            }
                        }
                        if (pose != RigPose18.NEUTRAL && !still) {
                            val phaseLabel = tr("Фаза позы", "Pose phase")
                            Slider(value = phase, onValueChange = { playing = false; phase = it },
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = phaseLabel })
                        }
                    }
                }
                Primary(tr("Начать тренировку", "Start workout")) { onClose(); onStart() }
            }
        }
    }
}