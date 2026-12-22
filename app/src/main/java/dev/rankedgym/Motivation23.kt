package dev.rankedgym

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.room.withTransaction
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val MOTIVATION_23_ACTION = "dev.rankedgym.MOTIVATION_ALARM_23"
private const val MOTIVATION_23_AUTHORITY = "reminders-23"
private val MOTIVATION_23_FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
private const val MOTIVATION_23_PREFS = "reminders-local-v23"
const val MOTIVATION_23_NUTRITION_LINK = "dev.rankedgym.MOTIVATION_NUTRITION_23"

enum class Motivation23Kind(
    val notificationId: Int, val channelId: String, val defaultMinute: Int, val ru: String, val en: String,
) {
    WATER(23060, "water-reminders-v23", 11*60, "Вода", "Water"),
    FOOD(23061, "food-reminders-v23", 13*60, "Питание", "Nutrition"),
    SCHEDULE(23062, "schedule-reminders-v23", 18*60, "Расписание", "Schedule"),
}

internal data class Motivation23Ticket(val slot: Motivation23Slot, val token: String) {
    fun wire(): String = "${slot.day}@${slot.atMs}@$token"
    companion object {
        fun parse(raw: String?): Motivation23Ticket? = runCatching {
            require(raw != null && raw.length <= 90)
            val pieces = raw.split('@')
            require(pieces.size == 3 && UUID.fromString(pieces[2]).toString() == pieces[2])
            Motivation23Ticket(Motivation23Slot(LocalDate.parse(pieces[0]), pieces[1].toLong()), pieces[2])
        }.getOrNull()
    }
}

/** Only optional daily reminders; RestTimer and SupplementReminders21 retain ownership of their
 * channels, preferences, permissions and broadcasts. No history or amounts go into alarms. */
object Motivation23 {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(MOTIVATION_23_PREFS, Context.MODE_PRIVATE)
    private fun notificationManager(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun minuteKey(k: Motivation23Kind) = "minute:${k.name}"
    private fun armedKey(k: Motivation23Kind) = "armed:${k.name}"
    private fun deliveredKey(k: Motivation23Kind) = "delivered:${k.name}"

    internal fun configured(c: Context): Boolean = Motivation23Kind.entries.any { minute(c,it) != null }

    fun minute(c: Context, k: Motivation23Kind): Int? =
        prefs(c).getInt(minuteKey(k), -1).takeIf { it in 0 until MOTIVATION_23_MINS }

    fun quiet(c: Context): Motivation23Quiet? = SupplementReminders21.quiet(c).let { (start, end) ->
        if (start != null && end != null && start != end) Motivation23Quiet(start, end) else null
    }

    private fun last(p: SharedPreferences, k: Motivation23Kind): LocalDate? =
        p.getString(deliveredKey(k), null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun endpoint(c: Context, kind: Motivation23Kind, token: String): PendingIntent =
        PendingIntent.getBroadcast(c, kind.notificationId,
            Intent(c, Motivation23Receiver::class.java).setAction(MOTIVATION_23_ACTION).setData(
                Uri.Builder().scheme("rankedgym").authority(MOTIVATION_23_AUTHORITY)
                    .appendPath(kind.name).appendPath(token).build()
            ), MOTIVATION_23_FLAGS)

    private fun stop(c: Context, kind: Motivation23Kind, ticket: Motivation23Ticket) {
        val previous = endpoint(c, kind, ticket.token)
        c.getSystemService(AlarmManager::class.java).cancel(previous)
        previous.cancel()
    }

    private fun arm(c: Context, k: Motivation23Kind, slot: Motivation23Slot?, force: Boolean) {
        val p = prefs(c)
        val old = Motivation23Ticket.parse(p.getString(armedKey(k), null))
        if (!force && old?.slot == slot) return
        old?.let { stop(c, k, it) }
        val next = slot?.let { Motivation23Ticket(it, UUID.randomUUID().toString()) }
        val ok = if (next == null) p.edit().remove(armedKey(k)).commit()
            else p.edit().putString(armedKey(k), next.wire()).commit()
        if (ok && next != null) {
            val alarm = c.getSystemService(AlarmManager::class.java)
            // Daily prompts do not need exact alarm access or a foreground service.
            try {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.slot.atMs, endpoint(c, k, next.token))
            } catch (_: SecurityException) {
                p.edit().remove(armedKey(k)).commit()
                stop(c, k, next)
            }
        }
    }

    private fun canPost(c: Context, k: Motivation23Kind): Boolean =
        c.canNotify() && notificationManager(c).getNotificationChannel(k.channelId)?.importance != NotificationManager.IMPORTANCE_NONE

    @Synchronized
    fun setMinute(c: Context, k: Motivation23Kind, minute: Int?): Boolean {
        require(minute == null || minute in 0 until MOTIVATION_23_MINS)
        if (minute != null && !c.canNotify()) return false
        val p = prefs(c)
        val saved = if (minute == null) p.edit().remove(minuteKey(k)).commit() else p.edit().putInt(minuteKey(k), minute).commit()
        if (!saved) return false
        notificationManager(c).cancel(k.notificationId)
        rearm(c, k)
        return true
    }

    @Synchronized
    fun setQuiet(c: Context, value: Motivation23Quiet?) {
        // Single quiet-hours policy with the existing supplement preferences/UI.
        SupplementReminders21.setQuiet(c, value?.start, value?.end)
        clearVisible(c)
        refresh(c)
    }

    @Synchronized
    fun clearVisible(c: Context) {
        Motivation23Kind.entries.forEach { notificationManager(c).cancel(it.notificationId) }
    }

    @Synchronized
    fun scheduleChanged(c: Context) {
        val k = Motivation23Kind.SCHEDULE
        notificationManager(c).cancel(k.notificationId)
        // Invalidate queued broadcasts even if the replacement program uses the same time.
        rearm(c, k, force = true)
    }

    @Synchronized
    fun refresh(c: Context, force: Boolean = false) {
        Motivation23Kind.entries.forEach { rearm(c, it, force = force) }
    }

    private fun rearm(c: Context, kind: Motivation23Kind, atMs: Long = now(), force: Boolean = false) {
        val m = minute(c, kind)
        val permitted = m != null && canPost(c, kind)
        if (!permitted) notificationManager(c).cancel(kind.notificationId)
        val slot = if (permitted && m != null) {
            motivation23NextSlot(m, atMs, ZoneId.systemDefault(), quiet(c), last(prefs(c), kind))
        } else null
        arm(c, kind, slot, force)
    }

    /** Keep Journal's durable restore marker on a failed local commit. Existing workout and
     * supplement services are untouched; local prompts aren't imported from any archive. */
    @Synchronized
    fun disableAfterRestore(c: Context) {
        val p = prefs(c)
        val edit = p.edit()
        for (k in Motivation23Kind.entries) {
            Motivation23Ticket.parse(p.getString(armedKey(k), null))?.let { stop(c, k, it) }
            edit.remove(armedKey(k)).remove(minuteKey(k))
        }
        clearVisible(c)
        check(edit.commit()) { "Could not persist disabled optional reminders" }
    }

    @Synchronized
    internal fun suspendUnverified(c: Context) {
        Motivation23Kind.entries.forEach { arm(c, it, null, force=true) }
        clearVisible(c)
    }

    internal fun ticket(c: Context, kind: Motivation23Kind, token: String): Motivation23Ticket? =
        Motivation23Ticket.parse(prefs(c).getString(armedKey(kind), null))?.takeIf { it.token == token }

    @Synchronized
    internal fun fire(c: Context, kind: Motivation23Kind, token: String, inWorkout: Boolean, hasAppointment: () -> Boolean) {
        val ticket = ticket(c, kind, token) ?: return
        val at = now()
        if (at < ticket.slot.atMs) return
        val p = prefs(c)
        val m = minute(c, kind)
        val valid = m != null &&
            motivation23MayPost(ticket.slot, m, at, ZoneId.systemDefault(), quiet(c), last(p, kind), canPost(c, kind),inWorkout) &&
            (kind != Motivation23Kind.SCHEDULE || runCatching(hasAppointment).getOrDefault(false))

        // Consume before side effects, including any Android/OS retry of this same callback.
        val editor = p.edit().remove(armedKey(kind))
        if (valid) editor.putString(deliveredKey(kind), ticket.slot.day.toString())
        if (!editor.commit()) return
        stop(c, kind, ticket)
        try {
            if (valid) post(c, kind)
        } finally {
            rearm(c, kind, at)
        }
    }

    private fun post(c: Context, kind: Motivation23Kind) {
        val en = c.prefs().getBoolean("en", false)
        val manager = notificationManager(c)
        manager.createNotificationChannel(NotificationChannel(kind.channelId, if (en) kind.en else kind.ru,
            NotificationManager.IMPORTANCE_LOW).apply {
            lockscreenVisibility = Notification.VISIBILITY_SECRET
            setShowBadge(false)
        })
        if (!canPost(c, kind)) return
        val intent = Intent(c, MainActivity::class.java).setAction(
            if (kind == Motivation23Kind.SCHEDULE) "dev.rankedgym.TRAIN" else MOTIVATION_23_NUTRITION_LINK
        ).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val click = PendingIntent.getActivity(c, kind.notificationId, intent, MOTIVATION_23_FLAGS)
        val title = when (kind) {
            Motivation23Kind.WATER -> if (en) "Water reminder" else "Напоминание о воде"
            Motivation23Kind.FOOD -> if (en) "Nutrition journal reminder" else "Напоминание о дневнике питания"
            Motivation23Kind.SCHEDULE -> if (en) "Check today's plan" else "Проверь план на сегодня"
        }
        try {
            manager.notify(kind.notificationId, Notification.Builder(c,kind.channelId)
                .setSmallIcon(R.drawable.rest_icon).setCategory(Notification.CATEGORY_REMINDER)
                .setContentTitle(title).setContentText(if (en) "Open Ranked-gym" else "Открой Ranked-gym")
                .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true)
                .setTimeoutAfter(MOTIVATION_23_RECENT_MS).setContentIntent(click).build())
        } catch (_: SecurityException) {
            // Runtime notification permission can be revoked between canPost() and notify().
        }
    }
}

/** Resolve the latest actual calendar at delivery. Moves, cancellations, completed occurrences and
 * free/paused plan days never produce a scheduled-session prompt. No appointment data is retained. */
internal fun motivation23HasAppointment(
    day: LocalDate, workspace: ProgramWorkspace17?, legacy: GymCalendar,
    legacyTitles: List<String>, history: List<Session>,
): Boolean {
    val active = workspace?.active
    val completed = history.asSequence().filter { it.ended != null && it.deletedAt == null }
    if (active != null) {
        val calendar = workspace.calendar(active.programId)
        if (calendar.sequence.at(active, day).paused) return false
        val hit = calendar.appointment(active, day) ?: return false
        return completed.none {
            val done = it.programDay17()
            done != null && done.scheduled && done.programId == hit.programId &&
                done.source == hit.source && done.day.id == hit.dayId
        }
    }
    if (!legacy.compatible(legacyTitles)) return false
    val hit = legacy.at(day) ?: return false
    return completed.none { it.title == hit.title && it.rankDiaryDay() == hit.date }
}

class Motivation23Receiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        val update = intent.action in setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED
        )
        val data = intent.data
        val path = data?.pathSegments.orEmpty()
        val kind = if (intent.action == MOTIVATION_23_ACTION && data?.scheme == "rankedgym" &&
            data.authority == MOTIVATION_23_AUTHORITY && path.size == 2)
            Motivation23Kind.entries.firstOrNull { it.name == path[0] } else null
        val token = path.getOrNull(1)
        if (update && !Motivation23.configured(c)) return
        if (!update && (kind == null || token == null || Motivation23.ticket(c,kind,token) == null)) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(6500L) {
                    val db = GymDb.get(c)
                    db.withTransaction {
                        val journal = db.journal()
                        if (journal.slotLength("pending") != null) {
                            Motivation23.disableAfterRestore(c)
                        } else if (update) {
                            Motivation23.clearVisible(c)
                            Motivation23.refresh(c,force=true)
                        } else if (kind != null && token != null) {
                            val ticket = Motivation23.ticket(c,kind,token) ?: return@withTransaction
                            val inWorkout = journal.openCount() > 0
                            val history = if (kind == Motivation23Kind.SCHEDULE && !inWorkout) journal.readSessions() else emptyList()
                            Motivation23.fire(c,kind,token,inWorkout) {
                                val p = c.prefs()
                                val workspace = p.readProgramWorkspace17()
                                val useLegacy = workspace?.active == null
                                motivation23HasAppointment(ticket.slot.day, workspace,
                                    if (useLegacy) p.schedule() else GymCalendar(),
                                    if (useLegacy) p.plan().map { it.title }.ifEmpty { split } else emptyList(), history)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Fail closed on an unreadable calendar, unknown restore state, or storage failure.
                Motivation23.suspendUnverified(c)
            } finally {
                result.finish()
            }
        }
    }
}
