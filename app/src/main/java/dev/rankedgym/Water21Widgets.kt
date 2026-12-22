package dev.rankedgym

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val WATER_DRINK21="dev.rankedgym.DRINK"
private const val WATER_CLOCK21="dev.rankedgym.WATER_NEXT_DAY"
private val WATER_PROVIDERS21=listOf(WaterSmall::class.java,WaterWide::class.java)

internal fun waterNextDayMillis21(instantMs:Long,zone:ZoneId):Long =
    java.time.Instant.ofEpochMilli(instantMs).atZone(zone).toLocalDate().plusDays(1)
        .atStartOfDay(zone).toInstant().toEpochMilli()

/** Shared room projection for both sizes; broadcasts are serialized across provider instances. */
internal object Water21Widgets {
    private val renderLock=Mutex()

    fun receive(context:Context,provider:Class<out DashboardWidget>,intent:Intent,result:BroadcastReceiver.PendingResult) {
        val app=context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                renderLock.withLock {
                    val manager=AppWidgetManager.getInstance(app)
                    val db=GymDb.get(app)
                    val commands=Water21Commands(db)
                    val providers=WATER_PROVIDERS21.associateWith {
                        manager.getAppWidgetIds(ComponentName(app,it)).toList()
                    }
                    val active=providers.values.flatten()
                    if(intent.action==AppWidgetManager.ACTION_APPWIDGET_DELETED) {
                        val removed=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
                        if(removed !in active) commands.forgetButton(removed)
                    }
                    widgetWake23(app)
                    if(active.isEmpty()) return@withLock
                    if(paintPrivateWidgets23(app,manager,active)) {
                        active.forEach { commands.forgetButton(it) }
                        return@withLock
                    }

                    db.journal().finishRestore(app.prefs())
                    val settings=app.profileStore14().read().settings
                    if(intent.action==WATER_DRINK21) {
                        val id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
                        val uri=intent.data
                        if(id in providers[provider].orEmpty() && uri?.scheme=="rankedgym-water"
                            && uri.authority=="glass") {
                            uri.pathSegments.singleOrNull()?.let { commands.widgetGlass(id,it,settings.glassMl) }
                        }
                        // A stale old (alpha20 or already accepted) button still gets a fresh view.
                    }
                    val clock=Clock.systemDefaultZone()
                    val today=LocalDate.now(clock)
                    val journal=db.journal()
                    val day=waterProjection21(today,journal.readEntriesForDay20(today.toString()))
                    val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    val language=settings.english
                    val goal=settings.waterGoalMl
                    val amount=formatWaterMl21(day.amountMl,language)
                    val glass=formatWaterMl21(settings.glassMl.toLong(),language)
                    providers.forEach { (type,ids) ->
                        val component=ComponentName(app,type)
                        ids.forEach { id ->
                            val options=manager.getAppWidgetOptions(id)
                            val width=options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                            val compact=if(width>0) width<(200*app.resources.configuration.fontScale.coerceIn(1f,1.5f)).toInt()
                                else type==WaterSmall::class.java
                            val token=commands.buttonToken(id)
                            val view=RemoteViews(app.packageName,R.layout.widget)
                            view.setTextViewText(R.id.summary,if(compact) amount else
                                (if(language) "Water  " else "Вода  ")+amount+if(goal>0)
                                    " / "+formatWaterMl21(goal.toLong(),language) else "")
                            view.setProgressBar(R.id.progress,goal.coerceAtLeast(1),day.progress(goal),false)
                            view.setViewVisibility(R.id.progress,if(goal>0) View.VISIBLE else View.GONE)
                            view.setOnClickPendingIntent(R.id.widgetroot,PendingIntent.getActivity(
                                app,0,Intent(app,MainActivity::class.java),flags))
                            view.setTextViewText(R.id.drink,if(compact) "+" else "+${settings.glassMl}")
                            view.setContentDescription(R.id.drink,
                                (if(language) "Add a glass: " else "Добавить стакан: ")+glass)
                            view.setOnClickPendingIntent(R.id.drink,PendingIntent.getBroadcast(
                                app,id,Intent(WATER_DRINK21).setComponent(component)
                                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id)
                                    .setData(Uri.Builder().scheme("rankedgym-water").authority("glass")
                                        .appendPath(token).build()),flags))
                            if(!paintPrivateWidgets23(app,manager,listOf(id))) manager.updateAppWidget(id,view)
                        }
                    }
                    // Inexact by design: no new permissions. Host's periodic updates also catch up.
                    val alarm=app.getSystemService(AlarmManager::class.java)
                    val at=waterNextDayMillis21(clock.millis(),clock.zone)
                    alarm?.set(AlarmManager.RTC,at,PendingIntent.getBroadcast(app,0,
                        Intent(app,Water21DateReceiver::class.java).setAction(WATER_CLOCK21),flags))
                }
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) {
                // Leave the previous widget content and its replay-safe button rather than drop data.
            } finally { result.finish() }
        }
    }
}

internal fun refreshWaterWidgets21(context:Context) {
    val manager=AppWidgetManager.getInstance(context)
    val component=WATER_PROVIDERS21.asSequence().map { ComponentName(context,it) }
        .firstOrNull { manager.getAppWidgetIds(it).isNotEmpty() } ?: return
    // Any one provider refreshes both sizes.
    context.sendBroadcast(Intent("dev.rankedgym.UPDATE").setComponent(component))
}

/** Manifest receiver for protected time/time-zone changes and our local inexact rollover. */
class Water21DateReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action !in setOf(WATER_CLOCK21,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED)) return
        refreshWaterWidgets21(context)
    }
}