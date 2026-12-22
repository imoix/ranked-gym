package dev.rankedgym

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Install once after profile restore. Settings are local and never included in Journal snapshots. */
@Composable
fun Motivation23Binding(journal: Journal) {
    val c = LocalContext.current.applicationContext
    val p = remember(c) { c.prefs() }
    val scope = rememberCoroutineScope()
    DisposableEffect(c,p) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key in setOf(PROGRAM_WORKSPACE_KEY17,"schedule","plan")) {
                scope.launch(Dispatchers.IO) { Motivation23.scheduleChanged(c) }
            }
        }
        p.registerOnSharedPreferenceChangeListener(listener)
        onDispose { p.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch(Dispatchers.IO) { Motivation23.refresh(c) }
    }
    LaunchedEffect(c,journal) {
        withContext(Dispatchers.IO) { Motivation23.refresh(c) }
        journal.sessions().map { rows -> rows.any { it.ended == null && it.deletedAt == null } }
            .distinctUntilChanged().collect { active ->
                if (active) withContext(Dispatchers.IO) { Motivation23.clearVisible(c) }
            }
    }
}

private fun motivation23DisplayTime(m: Int) = String.format(Locale.ROOT,"%02d:%02d",m/60,m%60)

@Composable
fun Motivation23Settings(openSupplements: (() -> Unit)? = null) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var error by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pendingKind by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingMinute by rememberSaveable { mutableStateOf<Int?>(null) }
    fun save(kind: Motivation23Kind, minute: Int?) {
        scope.launch {
            busy = true
            error = !withContext(Dispatchers.IO) { runCatching { Motivation23.setMinute(c,kind,minute) }.getOrDefault(false) }
            refresh++
            busy = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val kind = Motivation23Kind.entries.firstOrNull { it.name == pendingKind }
        val minute = pendingMinute
        pendingKind = null
        pendingMinute = null
        if (granted && kind != null && minute != null) save(kind,minute)
        else { refresh++ }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val available = remember(refresh) { c.canNotify() }
    val quiet = remember(refresh) { Motivation23.quiet(c) }
    var quietFrom by rememberSaveable { mutableStateOf(quiet?.let { motivation23DisplayTime(it.start) } ?: "22:00") }
    var quietTo by rememberSaveable { mutableStateOf(quiet?.let { motivation23DisplayTime(it.end) } ?: "07:00") }
    val from = motivation23ParseTime(quietFrom)
    val to = motivation23ParseTime(quietTo)
    val requestedQuiet = if (from != null && to != null && from != to) Motivation23Quiet(from,to) else null
    fun saveQuiet(value: Motivation23Quiet?) {
        scope.launch {
            busy = true
            error = !withContext(Dispatchers.IO) { runCatching { Motivation23.setQuiet(c,value) }.isSuccess }
            refresh++
            busy = false
        }
    }

    Panel {
        Txt(tr("Уведомления", "Notifications"), 17, bold=true)
        Txt(tr("По умолчанию включены только сигналы текущей тренировки. Остальные напоминания выбираешь сам.",
            "Only active workout alerts are on by default. Other reminders are opt-in."), 13, Muted)
        if (!available) {
            Txt(tr("Android не разрешил уведомления. Дневник и тренировки работают без них.",
                "Android notifications are unavailable. The journal and workouts work without them."), 13, Muted)
            Pill(tr("Уведомления в Android", "Android notification settings")) {
                runCatching {
                    c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        for (kind in Motivation23Kind.entries) key(kind) {
            val configured = remember(refresh,kind) { Motivation23.minute(c,kind) }
            var raw by rememberSaveable { mutableStateOf(motivation23DisplayTime(configured ?: kind.defaultMinute)) }
            val minute = motivation23ParseTime(raw)
            PairLine(tr(kind.ru,kind.en),
                if (configured == null) tr("Выкл.", "Off") else motivation23DisplayTime(configured))
            Field(tr("Местное время (ЧЧ:ММ)", "Local time (HH:MM)"), raw) { raw=it.take(5) }
            if (minute == null) Txt(tr("Укажи время от 00:00 до 23:59.",
                "Use a time from 00:00 to 23:59."),13,Muted)
            Primary(if (configured == null) tr("Включить", "Enable") else tr("Сохранить время", "Save time"),
                minute != null && !busy && pendingKind == null && minute != configured) {
                val m = minute ?: return@Primary
                error = false
                if (available) save(kind,m)
                else {
                    pendingKind = kind.name
                    pendingMinute = m
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (configured != null && !busy) Pill(tr("Выключить", "Turn off")) { save(kind,null) }
        }
        Txt(tr("Расписание: только запланированная и не выполненная тренировка. Android может задерживать фоновые напоминания.",
            "Schedule: a planned workout you have not completed. Android can delay background reminders."),13,Muted)
        if (openSupplements != null) Pill(tr("Напоминания о добавках", "Supplement reminders"), action=openSupplements)
        PairLine(tr("Тихие часы", "Quiet hours"), quiet?.let {
            motivation23DisplayTime(it.start) + "–" + motivation23DisplayTime(it.end)
        } ?: tr("Выкл.", "Off"))
        Txt(tr("Для воды, питания, расписания и добавок. Не отключают таймер текущей тренировки.",
            "Applies to water, nutrition, schedule and supplements. Does not mute an active workout timer."),13,Muted)
        Field(tr("Начало (ЧЧ:ММ)", "Start (HH:MM)"),quietFrom) { quietFrom=it.take(5) }
        Field(tr("Конец (ЧЧ:ММ)", "End (HH:MM)"),quietTo) { quietTo=it.take(5) }
        Primary(tr("Сохранить тихие часы", "Save quiet hours"),!busy && requestedQuiet != null && requestedQuiet != quiet) {
            requestedQuiet?.let(::saveQuiet)
        }
        if (quiet != null && !busy) Pill(tr("Без тихих часов", "Disable quiet hours")) { saveQuiet(null) }
        if(error) Txt(tr("Не удалось сохранить настройки напоминаний.", "Could not save reminder settings."),13,Muted)
    }
}
