package dev.rankedgym

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.room.withTransaction
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class WidgetFace23(val text:String,val value:Int=0,val max:Int=0,val bar:Boolean=false)
internal fun weeklyWidgetFace23(s:SeriesSummary23,en:Boolean,expanded:Boolean,next:String?):WidgetFace23 {
    val week=s.current
    val top=if(en) "Weekly streak: "+s.streak else "Недель подряд: "+s.streak
    val part=if(week.target>0) "${week.done}/${week.target}"
        else if(en) "No weekly goal" else "Нет цели на неделю"
    val suffix=when {
        week.status==SeriesStatus23.FROZEN -> if(en) " · Frozen" else " · Заморозка"
        week.deload -> if(en) " · Deload" else " · Разгрузка"
        else -> ""
    }
    val detail=if(expanded && !next.isNullOrBlank()) "\n"+(if(en) "Next: " else "Далее: ")+next else ""
    return WidgetFace23("$top · $part$suffix$detail",week.done,week.target,week.target>0)
}

internal fun foodFace23(value:FoodWidgetValue20,expanded:Boolean)=WidgetFace23(
    if(expanded) value.summary else value.summary.substringBefore('\n'),
    value.progress,value.max,value.showProgress)
internal fun expandedWidget23(minWidthDp:Int,minHeightDp:Int,fontScale:Float):Boolean =
    minWidthDp>=220 && minHeightDp >= (76*(fontScale.coerceIn(1f,2f))).toInt()

// Device-local launcher disclosure choice; not reset by restoring somebody's archive.
private const val WIDGET_PREF23="ranked_widget_visibility23"
private const val WIDGET_HIDE23="hide_values"
internal fun widgetsPrivate23(c:Context):Boolean=c.getSharedPreferences(WIDGET_PREF23,Context.MODE_PRIVATE)
    .getBoolean(WIDGET_HIDE23,false)

internal fun setWidgetsPrivate23(c:Context,hidden:Boolean) {
    c.getSharedPreferences(WIDGET_PREF23,Context.MODE_PRIVATE).edit().putBoolean(WIDGET_HIDE23,hidden).apply()
    refreshWidgets(c)
}
private val views23=listOf(WaterSmall::class.java,WaterWide::class.java,KcalWidget::class.java,SeriesWidget::class.java)
private const val TICK23="dev.rankedgym.WIDGETS23_DAY"

internal fun widgetWake23(c:Context) {
    val manager=AppWidgetManager.getInstance(c)
    val alarm=c.getSystemService(AlarmManager::class.java) ?: return
    val op=PendingIntent.getBroadcast(c,2323,Intent(c,Widgets23ClockReceiver::class.java).setAction(TICK23),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    if(views23.any { manager.getAppWidgetIds(ComponentName(c,it)).isNotEmpty() }) {
        val clock=Clock.systemDefaultZone()
        // System may defer an inexact alarm in Doze. Refresh again on launcher updates and unlock.
        alarm.set(AlarmManager.RTC,waterNextDayMillis21(clock.millis(),clock.zone),op)
    } else alarm.cancel(op)
}
class Widgets23ClockReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action !in setOf(TICK23,Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_USER_UNLOCKED,Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_DATE_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED)) return
        refreshWidgets(context); widgetWake23(context)
    }
}
private fun base23(c:Context):RemoteViews=RemoteViews(c.packageName,R.layout.widget).apply {
    setOnClickPendingIntent(R.id.widgetroot,PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    setViewVisibility(R.id.drink,View.GONE)
    setOnClickPendingIntent(R.id.drink,null)
}
private fun masked23(c:Context):RemoteViews=base23(c).apply {
    setTextViewText(R.id.summary,"Ranked-gym");setContentDescription(R.id.widgetroot,"Ranked-gym")
    setViewVisibility(R.id.progress,View.GONE)
}
// Call under Water21Widgets' renderLock before reading the journal or processing a water token.
// Includes a last-second privacy check when painting a visible view, too.
internal fun paintPrivateWidgets23(c:Context,manager:AppWidgetManager,ids:List<Int>):Boolean {
    if(!widgetsPrivate23(c)) return false
    if(ids.isNotEmpty()) manager.updateAppWidget(ids.toIntArray(),masked23(c))
    return true
}
internal object Widgets23 {
    private val gate=Mutex()
    fun receive(context:Context,type:Class<out DashboardWidget>,result:BroadcastReceiver.PendingResult) {
        val c=context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                gate.withLock {
                    val manager=AppWidgetManager.getInstance(c)
                    val ids=manager.getAppWidgetIds(ComponentName(c,type))
                    widgetWake23(c)
                    if(ids.isEmpty() || paintPrivateWidgets23(c,manager,ids.toList())) return@withLock
                    val db=GymDb.get(c); val journal=db.journal()
                    journal.finishRestore(c.prefs())
                    val settings=c.profileStore14().read().settings
                    val english=settings.english
                    val today=LocalDate.now()
                    val day=today.toString()
                    val kcal=type==KcalWidget::class.java
                    val food=if(kcal) db.withTransaction {
                        val f=db.foodJournal20()
                        val base=dailyFood20(day,f.mealsForDay20(day),journal.readEntriesForDay20(day))
                        val total=base.withSupplementEnergy21(supplementEnergy21(db.supplements21().takenSupplementEvents21(day),day))
                        foodWidgetValue20(total,f.goalForDay20(day),settings.calorieGoal,english)
                    } else null
                    val series=if(kcal) null else db.withTransaction {
                        val rows=journal.readSessions()
                        seriesSummary23(db.series23().snapshotSeries23(),rows,today) to rows
                    }
                    val next=series?.let { (_,rows)->
                        c.prefs().readProgramWorkspace17()?.let { w->
                            val start=State(rows,emptyList(),emptyList()).recommendedProgram17(w,today,c.prefs().book())
                            start?.let {
                                val fmt=DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                                    .withLocale(if(english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
                                listOfNotNull(it.appointment?.date?.format(fmt),it.resolved.day.title).joinToString(" · ")
                            }
                        }
                    }
                    for(id in ids){
                        val sizes=manager.getAppWidgetOptions(id)
                        val expanded=expandedWidget23(sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                            sizes.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),c.resources.configuration.fontScale)
                        val face=if(food!=null) foodFace23(food,expanded) else weeklyWidgetFace23(requireNotNull(series).first,english,expanded,next)
                        val view=base23(c).apply {
                            setTextViewText(R.id.summary,face.text)
                            setContentDescription(R.id.widgetroot,face.text)
                            val max=face.max.coerceAtLeast(1)
                            setProgressBar(R.id.progress,max,face.value.coerceIn(0,max),false)
                            setViewVisibility(R.id.progress,if(face.bar && face.max>0)View.VISIBLE else View.GONE)
                        }
                        if(!paintPrivateWidgets23(c,manager,listOf(id))) manager.updateAppWidget(id,view)
                    }
                }
            } catch(e:CancellationException){throw e}
            catch(_:Exception){
                // Avoid fresh-looking stale medical/nutrition values after a failed read.
                val m=AppWidgetManager.getInstance(c); val ids=m.getAppWidgetIds(ComponentName(c,type))
                if(ids.isNotEmpty()) m.updateAppWidget(ids,masked23(c))
            } finally { result.finish() }
        }
    }
}
