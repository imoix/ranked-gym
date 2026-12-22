package dev.rankedgym

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

private const val RUNNING = "rest-countdown"
private const val FINISHED = "rest-complete"
private const val SET_COMPLETE = "set-complete-v16"
private const val TIMER_ID = 41
private const val ALERT_ID = 42
private const val SET_ALERT_ID = 43
private const val END = "dev.rankedgym.END"
private const val ADD = "dev.rankedgym.ADD"
private const val SKIP = "dev.rankedgym.SKIP"
private const val PAUSE = "dev.rankedgym.REST_PAUSE"
private const val RESUME = "dev.rankedgym.REST_RESUME"
private const val LATE_LIMIT_MS = 60_000L
private val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

fun Context.canNotify(): Boolean =
    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()

@Volatile private var bootForProcess16: Int? = null

private fun stamp16(c: Context): TimerNow16 {
    val boot = bootForProcess16 ?: runCatching {
        Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1).also { bootForProcess16 = it }
    return TimerNow16(now(), SystemClock.elapsedRealtime(), boot)
}

private fun Context.timerPrefs16(): SharedPreferences =
    applicationContext.getSharedPreferences("workout-timers-v16", Context.MODE_PRIVATE)

data class TimerUiState16(val mode: TimerMode16, val seconds: Long, val paused: Boolean)

/** Dedicated small preferences survive process loss. System alarms use elapsed realtime, and
 * fresh tokens invalidate any pending and in-process callbacks after pause/skip/edits. */
object RestTimer {
    private val handler = Handler(Looper.getMainLooper())
    private var callback: Runnable? = null

    private fun read(p: SharedPreferences): Countdown16? {
        val id = p.getString("timerSession", null) ?: return null
        val token = p.getString("timerToken", null) ?: return null
        val mode = runCatching { TimerMode16.valueOf(p.getString("timerMode", null) ?: "") }.getOrNull() ?: return null
        val end = p.getLong("timerEnd", 0)
        val origin = p.getLong("timerOrigin", 0)
        val pause = p.getLong("timerPaused", 0)
        if (id.isBlank() || token.isBlank() || pause !in 0L..Countdown16.MAX_MS || origin < 0 ||
            (if (pause > 0L) end != 0L else end <= 0L || end < origin || end - origin > Countdown16.MAX_MS)) return null
        return Countdown16(id, token, mode, end, origin, p.getInt("timerBoot", -1), pause)
    }

    private fun readAnchor(p: SharedPreferences): BreakAnchor16? {
        val session = p.getString("measureSession", null) ?: return null
        val id = p.getString("measureId", null) ?: return null
        val recorded = p.getLong("measureRecorded", -1L)
        val elapsed = p.getLong("measureElapsed", -1L)
        return if (recorded >= 0 && elapsed >= 0)
            BreakAnchor16(session, id, recorded, elapsed, p.getInt("measureBoot", -1))
        else null
    }

    private fun write(
        c: Context, timer: Countdown16?, at: TimerNow16, anchor: BreakAnchor16? = null,
        clearAnchor: Boolean = false,
    ): Boolean {
        val store = c.timerPrefs16().edit().putBoolean("initialized", true)
        if (timer == null) {
            listOf("timerSession", "timerToken", "timerMode", "timerEnd", "timerOrigin", "timerBoot", "timerPaused")
                .forEach { store.remove(it) }
        } else {
            store.putString("timerSession", timer.session).putString("timerToken", timer.token)
                .putString("timerMode", timer.mode.name).putLong("timerEnd", timer.deadlineElapsedMs)
                .putLong("timerOrigin", timer.originElapsedMs).putInt("timerBoot", timer.boot)
                .putLong("timerPaused", timer.pausedMs)
        }
        if (clearAnchor) listOf("measureSession", "measureId", "measureRecorded", "measureElapsed", "measureBoot")
            .forEach { store.remove(it) }
        if (anchor != null) store.putString("measureSession", anchor.session).putString("measureId", anchor.effortId)
            .putLong("measureRecorded", anchor.recordedWallMs).putLong("measureElapsed", anchor.elapsedMs)
            .putInt("measureBoot", anchor.boot)
        if (!store.commit()) return false
        mirror(c, timer, at)
        return true
    }

    private fun mirror(c: Context, timer: Countdown16?, at: TimerNow16) {
        val running = timer?.takeIf { it.pausedMs == 0L && it.remaining(at) > 0L }
        val old = c.prefs()
        val session = timer?.session
        val time = running?.wallForDisplay(at) ?: 0L
        val paused = timer?.pausedMs ?: 0L
        if (old.getString("restSession", null) == session && old.getLong("restUntil", 0L) == time &&
            old.getLong("pausedRest", 0L) == paused) return
        old.edit().putString("restSession", session).putLong("restUntil", time).putLong("pausedRest", paused).apply()
    }

    private fun endpoint(c: Context, action: String, id: String, token: String): PendingIntent {
        val uri = Uri.Builder().scheme("rankedgym").authority("rest").appendPath(id).appendPath(token).build()
        return PendingIntent.getBroadcast(c, 0, Intent(c, RestReceiver::class.java).setData(uri).setAction(action), flags)
    }

    private fun cancelSchedule(c: Context, old: Countdown16?) {
        callback?.let(handler::removeCallbacks)
        callback = null
        if (old != null && old.deadlineElapsedMs > 0L)
            c.getSystemService(AlarmManager::class.java).cancel(endpoint(c, END, old.session, old.token))
    }

    private fun transition(c: Context, next: Countdown16?, at: TimerNow16, anchor: BreakAnchor16? = null,
        clearAnchor: Boolean = false): Boolean {
        val previous = read(c.timerPrefs16())
        if (!write(c, next, at, anchor, clearAnchor)) return false
        cancelSchedule(c, previous)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.cancel(ALERT_ID)
        schedule(c, next, at)
        return true
    }

    private fun schedule(c: Context, timer: Countdown16?, at: TimerNow16) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val left = timer?.remaining(at) ?: 0L
        if (timer == null || left <= 0L) { nm.cancel(TIMER_ID); return }
        if (timer.pausedMs == 0L) {
            val action = Runnable { fire(c, timer.session, timer.token) }
            callback = action
            handler.postDelayed(action, left)
        }
        if (!c.canNotify() || !c.prefs().getBoolean("restAlerts", true)) { nm.cancel(TIMER_ID); return }
        if (timer.pausedMs == 0L) {
            val alarm = c.getSystemService(AlarmManager::class.java)
            val alarmIntent = endpoint(c, END, timer.session, timer.token)
            val exact = if (alarm.canScheduleExactAlarms()) runCatching {
                alarm.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.deadlineElapsedMs, alarmIntent)
            }.isSuccess else false
            if (!exact) alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, timer.deadlineElapsedMs, alarmIntent)
        }
        createChannels(c)
        val en = c.prefs().getBoolean("en", false)
        val title = when (timer.mode) {
            TimerMode16.REST -> if (en) "Rest between sets" else "Отдых между подходами"
            TimerMode16.INTERVAL -> if (en) "Interval timer" else "Таймер интервала"
        }
        val builder = notification(c, RUNNING).setContentTitle(title)
            .setContentText(if (timer.pausedMs > 0L) {
                (if (en) "Paused · " else "Пауза · ") + clock((timer.pausedMs + 999) / 1000)
            } else if (en) "Open workout" else "К тренировке")
            .setOngoing(true).setOnlyAlertOnce(true)
        fun button(text: String, action: String) {
            builder.addAction(Notification.Action.Builder(null, text, endpoint(c, action, timer.session, timer.token)).build())
        }
        if (timer.pausedMs > 0L) button(if (en) "Resume" else "Продолжить", RESUME)
        else {
            builder.setWhen(timer.wallForDisplay(at)).setUsesChronometer(true).setChronometerCountDown(true)
                .setTimeoutAfter(left + LATE_LIMIT_MS)
            button(if (en) "+15 s" else "+15 с", ADD)
            button(if (en) "Pause" else "Пауза", PAUSE)
        }
        button(if (en) "Skip" else "Пропустить", SKIP)
        nm.notify(TIMER_ID, builder.build())
    }

    /** Compatibility for older edit/close callers. The new UI uses monotonic operations below. */
    @Synchronized
    fun set(c: Context, session: String, time: Long, paused: Long = 0L) {
        val app = c.applicationContext
        val at = stamp16(app)
        val timer = when {
            paused > 0L -> Countdown16(session, uid(), TimerMode16.REST, 0L, at.elapsedMs, at.boot,
                paused.coerceAtMost(Countdown16.MAX_MS))
            time > at.wallMs -> Countdown16.running(session, uid(), TimerMode16.REST, time - at.wallMs, at)
            else -> null
        }
        transition(app, timer, at)
    }

    @Synchronized
    fun recordSet(c: Context, session: String, effortId: String, recordedWallMs: Long, durationSeconds: Int) {
        val app = c.applicationContext
        val p = app.timerPrefs16()
        if (readAnchor(p)?.let { it.session == session && it.effortId == effortId } == true) return
        val at = stamp16(app)
        val elapsedAtSet = (at.elapsedMs - (at.wallMs - recordedWallMs).coerceIn(0L, at.elapsedMs))
        val anchor = BreakAnchor16(session, effortId, recordedWallMs, elapsedAtSet, at.boot)
        val length = (durationSeconds.toLong().coerceIn(0L, Countdown16.MAX_MS / 1000L) * 1000L -
            (at.elapsedMs - elapsedAtSet)).coerceAtLeast(0L)
        val timer = if (length > 0L) Countdown16.running(session, uid(), TimerMode16.REST, length, at) else null
        if (transition(app, timer, at, anchor) && app.timerPrefs16().getBoolean("setTimerSignal16", false)) completed(app, false)
    }

    @Synchronized
    fun actualSeconds(c: Context, session: String, effortId: String, recordedWallMs: Long): Long? {
        val at = stamp16(c)
        val anchor = readAnchor(c.timerPrefs16())
        return if (anchor?.let { it.session == session && it.effortId == effortId && it.recordedWallMs == recordedWallMs } == true)
            anchor.seconds(session, effortId, recordedWallMs, at)
        else JournalRules.elapsed(recordedWallMs, at.wallMs)
    }

    @Synchronized
    fun startInterval(c: Context, session: String, seconds: Int) {
        require(seconds in 1..(Countdown16.MAX_MS / 1000L).toInt())
        val app = c.applicationContext
        val at = stamp16(app)
        transition(app, Countdown16.running(session, uid(), TimerMode16.INTERVAL, seconds * 1000L, at), at)
    }

    @Synchronized fun pause(c: Context, session: String) = change(c, session) { t, at -> t.pause(uid(), at) }
    @Synchronized fun resume(c: Context, session: String) = change(c, session) { t, at -> t.resume(uid(), at) }
    @Synchronized fun shift(c: Context, session: String, seconds: Int) = change(c, session) { t, at -> t.shift(uid(), seconds, at) }
    @Synchronized fun skip(c: Context, session: String) = change(c, session) { _, _ -> null }

    private fun change(c: Context, session: String, f: (Countdown16, TimerNow16) -> Countdown16?) {
        val app = c.applicationContext
        val old = read(app.timerPrefs16())?.takeIf { it.session == session } ?: return
        val at = stamp16(app)
        transition(app, f(old, at), at)
    }

    @Synchronized
    fun closeSession(c: Context, session: String) {
        val app = c.applicationContext
        val p = app.timerPrefs16()
        val timer = read(p)
        val matching = timer?.session == session
        val anchor = readAnchor(p)?.session == session
        if (!matching && !anchor) return
        transition(app, if (matching) null else timer, stamp16(app), clearAnchor = anchor)
        app.getSystemService(NotificationManager::class.java).cancel(SET_ALERT_ID)
    }

    @Synchronized
    fun snapshot(c: Context, session: String): TimerUiState16? {
        val timer = read(c.timerPrefs16())?.takeIf { it.session == session } ?: return null
        val left = timer.remaining(stamp16(c))
        return if (left > 0L) TimerUiState16(timer.mode, (left + 999) / 1000, timer.pausedMs > 0L) else null
    }

    /** Recover after a process restart or return from permission settings. Never emit stale alerts. */
    @Synchronized
    fun restore(c: Context, session: String? = null) {
        val app = c.applicationContext
        val p = app.timerPrefs16()
        val at = stamp16(app)
        if (!p.getBoolean("initialized", false)) {
            val prior = app.prefs()
            val id = prior.getString("restSession", null)
            if (id != null && (session == null || id == session)) {
                set(app, id, prior.getLong("restUntil", 0L), prior.getLong("pausedRest", 0L))
            }
        }
        val t = read(p) ?: return
        if (session != null && t.session != session) {
            transition(app, null, at, clearAnchor = true)
            return
        }
        if (t.pausedMs == 0L && t.remaining(at) == 0L) {
            fire(app, t.session, t.token)
            return
        }
        cancelSchedule(app, t)
        mirror(app, t, at)
        schedule(app, t, at)
    }

    @Synchronized
    fun refreshAlerts(c: Context, enabled: Boolean) {
        if (!enabled) {
            val app = c.applicationContext
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.cancel(TIMER_ID)
            nm.cancel(ALERT_ID)
            cancelSchedule(app, read(app.timerPrefs16()))
        }
        restore(c)
    }

    @Synchronized
    fun receive(c: Context, action: String?, id: String, token: String) {
        val app = c.applicationContext
        val old = read(app.timerPrefs16()) ?: return
        if (old.session != id || old.token != token) return
        when (action) {
            END -> fire(app, id, token)
            ADD -> shift(app, id, 15)
            PAUSE -> pause(app, id)
            RESUME -> resume(app, id)
            SKIP -> skip(app, id)
        }
    }

    @Synchronized
    private fun fire(c: Context, id: String, token: String) {
        val timer = read(c.timerPrefs16()) ?: return
        val at = stamp16(c)
        if (timer.session != id || timer.token != token || timer.pausedMs > 0L) return
        if (!timer.sameBoot(at)) { transition(c, null, at); return }
        if (!timer.due(at, id, token)) {
            cancelSchedule(c, timer)
            schedule(c, timer, at)
            return
        }
        if (!transition(c, null, at)) return
        if (at.elapsedMs - timer.deadlineElapsedMs <= LATE_LIMIT_MS && c.prefs().getBoolean("restAlerts", true))
            completed(c, true, timer.mode)
    }

    internal fun createChannels(c: Context) {
        val en = c.prefs().getBoolean("en", false)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(RUNNING, if (en) "Rest timer" else "Таймер отдыха",
            NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(FINISHED, if (en) "End of rest" else "Конец отдыха",
            NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        nm.createNotificationChannel(NotificationChannel(SET_COMPLETE, if (en) "Set saved" else "Подход записан",
            NotificationManager.IMPORTANCE_DEFAULT).apply { enableVibration(true) })
    }

    private fun notification(c: Context, channel: String): Notification.Builder {
        val destination = Intent(c, MainActivity::class.java).setAction("dev.rankedgym.TRAIN")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return Notification.Builder(c, channel).setSmallIcon(R.drawable.rest_icon)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .setContentIntent(PendingIntent.getActivity(c, 12, destination, flags))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
    }

    private fun completed(c: Context, rest: Boolean, mode: TimerMode16 = TimerMode16.REST) {
        if (!c.canNotify()) return
        createChannels(c)
        val en = c.prefs().getBoolean("en", false)
        val name = if (rest) FINISHED else SET_COMPLETE
        val title = if (!rest) {
            if (en) "Set saved" else "Подход записан"
        } else if (mode == TimerMode16.INTERVAL) {
            if (en) "Interval complete" else "Интервал завершён"
        } else if (en) "Rest complete" else "Отдых завершён"
        val nm = c.getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(name) ?: return
        if (channel.importance == NotificationManager.IMPORTANCE_NONE) return
        if (c.timerPrefs16().getBoolean("duckTimerSound16", false)) TimerAudio16.tryDuck(c, channel, nm)
        nm.notify(if (rest) ALERT_ID else SET_ALERT_ID, notification(c, name).setAutoCancel(true)
            .setContentTitle(title).setContentText(if (en) "Return to your workout" else "Вернуться к тренировке")
            .setTimeoutAfter(if (rest) LATE_LIMIT_MS else 6_000L).build())
    }
}

/** NotificationManager owns playback and channel preferences. Audio focus is opportunistic;
 * Android 15+ can deny it outside the top app. No stream/ringer/effect volume is changed. */
private object TimerAudio16 {
    private val handler = Handler(Looper.getMainLooper())
    private var active: Pair<AudioManager, AudioFocusRequest>? = null
    @Synchronized
    private fun release() {
        active?.let { (manager, request) -> manager.abandonAudioFocusRequest(request) }
        active = null
    }
    @Synchronized
    fun tryDuck(c: Context, channel: NotificationChannel, nm: NotificationManager) {
        if (channel.sound == null || channel.importance < NotificationManager.IMPORTANCE_DEFAULT ||
            nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
        val audio = c.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        release()
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        var ticket: AudioFocusRequest? = null
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0) synchronized(this) { if (active?.second === ticket) release() }
            }, handler)
            .build()
        ticket = request
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val entry = audio to request
        active = entry
        handler.postDelayed({ synchronized(this) { if (active === entry) release() } }, 900L)
    }
}

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val parts = intent.data?.pathSegments ?: return
        if (intent.data?.authority != "rest" || parts.size != 2) return
        RestTimer.receive(context, intent.action, parts[0], parts[1])
    }
}

@Composable
fun WorkoutTimerControls16(session: String) {
    val c = LocalContext.current
    var timer by remember(session) { mutableStateOf(RestTimer.snapshot(c, session)) }
    var choose by rememberSaveable(session) { mutableStateOf(false) }
    var interval by rememberSaveable(session) { mutableStateOf("60") }
    LaunchedEffect(session) {
        RestTimer.restore(c, session)
        while (true) {
            timer = RestTimer.snapshot(c, session)
            delay(250L)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { RestTimer.restore(c, session) }
    fun update(action: () -> Unit) { action(); timer = RestTimer.snapshot(c, session) }
    WrapActions {
        val t = timer
        if (t != null) {
            val name = if (t.mode == TimerMode16.REST) tr("Отдых", "Rest") else tr("Интервал", "Interval")
            Txt(name + " " + clock(t.seconds), 16, Accent, true)
            Pill("−15") { update { RestTimer.shift(c, session, -15) } }
            Pill("+15") { update { RestTimer.shift(c, session, 15) } }
            if (t.paused) Pill(tr("Продолжить", "Resume")) { update { RestTimer.resume(c, session) } }
            else Pill(tr("Пауза", "Pause")) { update { RestTimer.pause(c, session) } }
            Pill(tr("Пропустить", "Skip")) { update { RestTimer.skip(c, session) } }
        }
        Pill(tr("Интервал", "Interval timer")) { choose = true }
    }
    if (choose) Sheet(tr("Запустить интервал", "Start interval"), { choose = false }) {
        Field(tr("Длительность, с", "Duration, s"), interval, number = true) { interval = it }
        if (timer != null) Txt(tr("Новый интервал заменит текущий отсчёт.", "The new interval replaces the current countdown."), 13, Muted)
        val seconds = interval.toIntOrNull()
        Primary(tr("Запустить интервал", "Start interval"), seconds != null && seconds in 1..14400) {
            if (seconds != null && seconds in 1..14400) update { RestTimer.startInterval(c, session, seconds) }
            choose = false
        }
    }
}

@Composable
fun TimerSettings() {
    val c = LocalContext.current
    val alarm = c.getSystemService(AlarmManager::class.java)
    val prefs = c.prefs()
    val timerPrefs = c.timerPrefs16()
    var allowed by remember { mutableStateOf(c.canNotify()) }
    var precise by remember { mutableStateOf(alarm.canScheduleExactAlarms()) }
    var duration by remember { mutableIntStateOf(prefs.getInt("restSeconds", 90)) }
    var alerts by remember { mutableStateOf(prefs.getBoolean("restAlerts", true)) }
    var setSound by remember { mutableStateOf(timerPrefs.getBoolean("setTimerSignal16", false)) }
    var duck by remember { mutableStateOf(timerPrefs.getBoolean("duckTimerSound16", false)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = c.canNotify()
        RestTimer.restore(c)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = c.canNotify()
        precise = alarm.canScheduleExactAlarms()
        RestTimer.restore(c)
    }
    DisposableEffect(prefs) {
        val observer = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "restSeconds") duration = prefs.getInt("restSeconds", 90)
            if (key == null || key == "restAlerts") alerts = prefs.getBoolean("restAlerts", true)
        }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(observer) }
    }
    fun channelSettings(id: String) {
        RestTimer.createChannels(c)
        runCatching { c.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, id)) }
    }
    Panel {
        Txt(tr("Отдых между подходами", "Rest between sets"), 18, bold = true)
        WrapActions {
            listOf(30, 60, 90, 120, 180, 240, 300).forEach { n ->
                Pill(clock(n.toLong()), duration == n) {
                    duration = n
                    prefs.edit().putInt("restSeconds", n).apply()
                }
            }
        }
        Txt(tr("После разминки — 60 секунд. Таймер запускается после записи подхода.",
            "Warm-up rest is 60 s. The countdown starts after a set is saved."), 13, Muted)
        if (!allowed) {
            Txt(tr("Без разрешения отсчёт работает, но сигнал и уведомление недоступны.",
                "The countdown works without permission, but alerts and notifications are unavailable."), 13, Muted)
            Pill(tr("Включить уведомления", "Enable notifications")) { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        } else {
            PairLine(tr("Сигнал конца отдыха", "End-of-rest alert"),
                if (alerts) tr("Включён в профиле", "On in profile") else tr("Выключен в профиле", "Off in profile"))
            WrapActions {
                Pill(tr("Звук и вибрация: отдых", "Rest sound and vibration")) { channelSettings(FINISHED) }
                Pill(tr("Звук и вибрация: подход", "Set sound and vibration")) { channelSettings(SET_COMPLETE) }
            }
        }
        WrapActions {
            Pill(tr("Сигнал записи подхода", "Set saved alert"), setSound) {
                setSound = !setSound
                timerPrefs.edit().putBoolean("setTimerSignal16", setSound).apply()
            }
            Pill(tr("Кратко приглушать музыку", "Briefly duck music"), duck) {
                duck = !duck
                timerPrefs.edit().putBoolean("duckTimerSound16", duck).apply()
            }
        }
        if (duck) Txt(tr("Только если Android выдаёт аудиофокус. Громкость устройства не меняется.",
            "Only when Android grants audio focus. Device volume is never changed."), 13, Muted)
        if (allowed && alerts && !precise) {
            Txt(tr("В фоне Android может задержать сигнал. Разрешение будильников помогает, но не отменяет ограничения устройства.",
                "Android can delay background alerts. Alarm access helps but does not override device restrictions."), 13, Muted)
            Pill(tr("Настройки будильников", "Alarm settings")) {
                try {
                    c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}")))
                } catch (_: ActivityNotFoundException) {
                    c.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
    }
}
