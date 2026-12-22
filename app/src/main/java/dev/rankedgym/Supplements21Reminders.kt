package dev.rankedgym

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val REMINDER_CHANNEL21 = "personal-scheduled-entries-21"
private const val REMINDER_ACTION21 = "dev.rankedgym.SUPPLEMENT_REMINDER_21"
private const val REMINDER_ID21 = 2105
private const val REMINDER_RECENT_MS21 = 60 * 60 * 1000L
private const val REMINDER_DATA21 = "supplement-reminder-21"
private val reminderFlags21 = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

internal fun supplementOccurrence21(day:LocalDate, minute:Int):String = "$day@$minute"

internal fun nextSupplementReminder21(
    rules:List<SupplementSlot21>, excludes:Set<String>, zone:ZoneId, afterMs:Long,
    quietStart:Int?=null, quietEnd:Int?=null,
):Long? {
    if(rules.isEmpty())return null
    val day=Instant.ofEpochMilli(afterMs).atZone(zone).toLocalDate()
    fun quiet(minute:Int):Boolean {
        if(quietStart==null || quietEnd==null || quietStart==quietEnd)return false
        return if(quietStart<quietEnd) minute in quietStart until quietEnd
            else minute>=quietStart || minute<quietEnd
    }
    return (0L..14L).asSequence().map { day.plusDays(it) }.flatMap { date ->
        val bit=1 shl (date.dayOfWeek.value-1)
        rules.asSequence().filter { r->(r.daysMask and bit)!=0 && !quiet(r.minute) &&
            supplementOccurrence21(date,r.minute) !in excludes }.map { r ->
            date.atTime(LocalTime.of(r.minute/60,r.minute%60)).atZone(zone).toInstant().toEpochMilli()
        }
    }.filter { it>afterMs }.minOrNull()
}

object SupplementReminders21 {
    private fun prefs(c:Context)=c.applicationContext.getSharedPreferences("supplement-reminders-v21",Context.MODE_PRIVATE)
    fun enabled(c:Context):Boolean=prefs(c).getBoolean("enabled",false)

    @Synchronized fun setEnabled(c:Context,value:Boolean) {
        if(!value) { disableAfterRestore21(c);return }
        prefs(c).edit().putBoolean("enabled",true).apply()
        reschedule(c)
    }

    /** Caller keeps its durable restore marker if this local write fails. Quiet hours stay local. */
    @Synchronized fun disableAfterRestore21(context:Context) {
        check(prefs(context).edit().putBoolean("enabled",false).remove("times").remove("resolved").commit()) {
            "Could not persist disabled supplement reminders"
        }
        arm(context,null)
        context.getSystemService(NotificationManager::class.java).cancel(REMINDER_ID21)
    }

    fun quiet(c:Context):Pair<Int?,Int?> {
        val p=prefs(c)
        return p.getInt("quietStart",-1).takeIf { it in 0..1439 } to
            p.getInt("quietEnd",-1).takeIf { it in 0..1439 }
    }

    @Synchronized fun setQuiet(c:Context,start:Int?,end:Int?) {
        require((start==null && end==null) || start!=null && end!=null && start in 0..1439 && end in 0..1439 && start!=end)
        prefs(c).edit().putInt("quietStart",start ?: -1).putInt("quietEnd",end ?: -1).apply()
        reschedule(c)
    }

    /** The alarm process sees only times and resolved occurrence keys; never names, doses or calories. */
    @Synchronized
    fun sync(c:Context,cards:List<SupplementCard21>,events:List<SupplementEvent21>,atMs:Long=now()) {
        val scheduled=cards.filter { it.remind && !it.archived }
        val allowed=scheduled.map { it.id }.toSet()
        val since=Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val through=since.plusDays(14)
        val prior=events.filter { it.cardId in allowed && it.undoneAtMs==null && it.slotMinute!=null &&
            it.day>=since.toString() && it.day<=through.toString() }
            .groupBy { it.day to it.slotMinute }
        val byDayMinute = buildMap<Int,Map<Int,Set<String>>> {
            for(bit in 0..6) {
                val buckets=mutableMapOf<Int,MutableSet<String>>()
                scheduled.forEach { card ->
                    decodeSupplementSchedule21(card.scheduleRaw).filter { (it.daysMask and (1 shl bit))!=0 }.forEach {
                        buckets.getOrPut(it.minute) { mutableSetOf() }.add(card.id)
                    }
                }
                put(bit,buckets)
            }
        }
        val excluded = prior.mapNotNull { (key,marked) ->
            val date=parseSupplementDay21(key.first) ?: return@mapNotNull null
            val minute=key.second ?: return@mapNotNull null
            val expected=byDayMinute[date.dayOfWeek.value-1]?.get(minute).orEmpty()
            if(expected.isNotEmpty() && marked.map { it.cardId }.containsAll(expected))
                supplementOccurrence21(date,minute) else null
        }.toSet()
        val rules = mutableMapOf<Int,Int>()
        byDayMinute.forEach { (bit,minutes) -> minutes.keys.forEach { minute ->
            rules[minute]=(rules[minute] ?: 0) or (1 shl bit)
        } }
        val raw=rules.toSortedMap().map { (minute,mask) -> "$mask@$minute" }.toSet()
        prefs(c).edit().putStringSet("times",raw).putStringSet("resolved",excluded).apply()
        reschedule(c,atMs)
    }

    private fun pending(c:Context, t:Long):PendingIntent {
        val intent=Intent(c,SupplementReminderReceiver21::class.java).setAction(REMINDER_ACTION21)
            .setData(Uri.Builder().scheme("rankedgym").authority(REMINDER_DATA21).appendPath(t.toString()).build())
        return PendingIntent.getBroadcast(c,REMINDER_ID21,intent,reminderFlags21)
    }

    private fun arm(c:Context, at:Long?) {
        val p=prefs(c)
        val old=p.getLong("armed",-1)
        if(old==(at ?: -1L))return
        val alarm=c.getSystemService(AlarmManager::class.java)
        if(old>0)alarm.cancel(pending(c,old))
        p.edit().putLong("armed",at ?: -1L).apply()
        if(at!=null) alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pending(c,at))
    }

    @Synchronized fun reschedule(c:Context,afterMs:Long=now(),force:Boolean=false) {
        if(force)arm(c,null)
        if(!enabled(c) || !c.canNotify()) {arm(c,null);return}
        val p=prefs(c)
        val rules=p.getStringSet("times",emptySet()).orEmpty().mapNotNull { raw ->
            val items=raw.split('@')
            val mask=items.getOrNull(0)?.toIntOrNull()
            val minute=items.getOrNull(1)?.toIntOrNull()
            if(items.size==2 && mask!=null && mask in 1..127 && minute!=null && minute in 0..1439)
                SupplementSlot21(mask,minute) else null
        }
        val (start,end)=quiet(c)
        arm(c,nextSupplementReminder21(rules,p.getStringSet("resolved",emptySet()).orEmpty(),
            ZoneId.systemDefault(),afterMs,start,end))
    }

    @Synchronized internal fun suspendUnverified(c:Context) { arm(c,null) }

    @Synchronized internal fun fire(c:Context,at:Long) {
        val p=prefs(c)
        if(p.getLong("armed",-1)!=at || !enabled(c))return
        arm(c,null)
        val now=now()
        val local=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val minute=local.hour*60+local.minute
        val (start,end)=quiet(c)
        val quietNow=start!=null && end!=null &&
            (if(start<end)minute in start until end else minute>=start || minute<end)
        if(now-at in 0..REMINDER_RECENT_MS21 && c.canNotify() && !quietNow) {
            val en=c.prefs().getBoolean("en",false)
            val manager=c.getSystemService(NotificationManager::class.java)
            val channel=NotificationChannel(REMINDER_CHANNEL21,
                if(en)"Personal reminders" else "Личные напоминания",NotificationManager.IMPORTANCE_DEFAULT)
            channel.lockscreenVisibility=Notification.VISIBILITY_PRIVATE
            manager.createNotificationChannel(channel)
            val intent=Intent(c,MainActivity::class.java).setAction("dev.rankedgym.SUPPLEMENTS")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val click=PendingIntent.getActivity(c,REMINDER_ID21,intent,reminderFlags21)
            manager.notify(REMINDER_ID21,Notification.Builder(c,REMINDER_CHANNEL21)
                .setSmallIcon(R.drawable.rest_icon).setCategory(Notification.CATEGORY_REMINDER)
                .setContentTitle(if(en)"Review scheduled entries" else "Проверь запланированные записи")
                .setContentText(if(en)"Open the app to view your schedule" else "Открой приложение, чтобы посмотреть расписание")
                .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
                .setTimeoutAfter(REMINDER_RECENT_MS21).setContentIntent(click).build())
        }
        reschedule(c,maxOf(now,at))
    }
}

class SupplementReminderReceiver21:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val c=context.applicationContext
        val rearm=intent.action in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED)
        val at=if(intent.action==REMINDER_ACTION21&&intent.data?.authority==REMINDER_DATA21)
            intent.data?.lastPathSegment?.toLongOrNull()?.takeIf { it>0L } else null
        if(!rearm&&at==null)return
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(6500L) {
                    val db=GymDb.get(c)
                    db.withTransaction {
                        // Read the presence of the marker only, never restored private settings.
                        val restore=db.openHelper.readableDatabase.query(
                            "SELECT 1 FROM LocalSnapshot WHERE slot='pending' LIMIT 1",
                        ).use { it.moveToFirst() }
                        if(restore) SupplementReminders21.disableAfterRestore21(c)
                        else if(rearm) SupplementReminders21.reschedule(c,force=true)
                        else if(at!=null) SupplementReminders21.fire(c,at)
                    }
                }
            } catch(_:Exception) {
                // Fail closed. No notification or new alarm while restore state is unknown.
                SupplementReminders21.suspendUnverified(c)
            } finally {
                pending.finish()
            }
        }
    }
}
