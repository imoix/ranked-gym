package dev.rankedgym

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val RECOVERY_PREFS24="health_sleep_display_24"
private const val RECOVERY_KEY24="use_wake_day_sleep"
private const val READ_SLEEP24="android.permission.health.READ_SLEEP"
private fun recoveryPrefs24(c:Context)=c.applicationContext.getSharedPreferences(RECOVERY_PREFS24,Context.MODE_PRIVATE)
/** Restore and explicit disconnect never reactivate use of a sensor input. */
fun disableHealthSleep24(context:Context){recoveryPrefs24(context).edit().remove(RECOVERY_KEY24).apply()}
val LocalHealthSleep24=compositionLocalOf { RecoverySleepView24(LocalDate.MIN,Instant.EPOCH) }
private val LocalSleepControl24=compositionLocalOf<(Boolean)->Unit> { {} }

/** Counts here are provider aggregates for this attributed wake day; never deduplicate by summing sessions in UI.
 * Do not call provider reads on composition or request permissions on startup. Explicit sync populates this DAO.
 * On permission loss, stop observing immediately and project manual values only. */
@Composable
fun ProvideHealthSleep24(dao:HealthImportDao24,linked:Boolean,sleepReadEnabled:Boolean,permissionGranted:Boolean,
    today:LocalDate,zone:ZoneId,content:@Composable ()->Unit) {
    val c=LocalContext.current.applicationContext
    val prefs=remember(c){recoveryPrefs24(c)}
    var opted by remember(prefs){mutableStateOf(prefs.getBoolean(RECOVERY_KEY24,false))}
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { p,k ->
            if(k==null || k==RECOVERY_KEY24)opted=p.getBoolean(RECOVERY_KEY24,false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {prefs.unregisterOnSharedPreferenceChangeListener(listener)}
    }
    var resumed by remember {mutableStateOf(false)}
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME){resumed=true}
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE){resumed=false}
    var tick by remember {mutableStateOf(Instant.now())}
    LaunchedEffect(resumed,linked,sleepReadEnabled,permissionGranted,opted) {
        tick=Instant.now()
        if(resumed && linked && sleepReadEnabled && permissionGranted && opted)while(true){
            delay(60_000);tick=Instant.now()
        }
    }
    val checked=linked && sleepReadEnabled && permissionGranted && resumed &&
        remember(tick,permissionGranted,resumed) {c.checkSelfPermission(READ_SLEEP24)==PackageManager.PERMISSION_GRANTED}
    val a=SleepAccess24(linked,sleepReadEnabled,checked,opted)
    val fact=if(a.canUse) key(dao,today,zone) {
        val value by remember(dao,today,zone) {
            dao.observeDay24("SLEEP",today.toString(),zone.id).map { row ->
                row?.takeIf { it.kind=="SLEEP" && it.day==today.toString() && it.zone==zone.id }?.let {
                    WakeSleep24(today,it.value,it.origins.split('\n'),it.observedAtMs?.let(Instant::ofEpochMilli),
                        Instant.ofEpochMilli(it.refreshedAtMs),it.estimatedZone)
                }
            }.catch { emit(null) }
        }.collectAsStateWithLifecycle(initialValue=null)
        value
    } else null
    val sampledNow=remember(tick,fact,a.canUse,today) { Instant.now() }
    val access=RecoverySleepView24(today,sampledNow,a,fact)
    val change:(Boolean)->Unit={ requested ->
        if(!requested || (linked && sleepReadEnabled && permissionGranted && resumed &&
              c.checkSelfPermission(READ_SLEEP24)==PackageManager.PERMISSION_GRANTED)){
            opted=requested
            prefs.edit().putBoolean(RECOVERY_KEY24,requested).apply()
        }
    }
    CompositionLocalProvider(LocalHealthSleep24 provides access,LocalSleepControl24 provides change,content=content)
}

@Composable
fun HealthSleepSettings24() {
    val view=LocalHealthSleep24.current
    val select=LocalSleepControl24.current
    val a=view.access
    Panel {
        Txt(tr("Сон в игровом восстановлении","Sleep in game recovery"),18,bold=true)
        Txt(tr("Ручная запись имеет приоритет. Из Health Connect берётся только свежий итог за дату пробуждения. Переключатель не запрашивает доступ у Android.",
            "A manual entry wins. Health Connect provides only a fresh total for the wake date. This switch does not request Android access."),14,Muted)
        val available=a.linked && a.readEnabled && a.granted
        val enable=tr("Использовать сон из Health Connect","Use Health Connect sleep")
        val disable=tr("Вернуться к ручному режиму","Use manual mode")
        if(a.useForRecovery) Pill(disable,true) {select(false)}
        else if(available) Pill(enable) {select(true)}
        else Txt(tr("Сейчас ручной режим. Для подключения выбери сон и разреши его чтение.",
            "Manual mode. To connect sleep, select it and grant read access."),14,Muted)
        HealthSleepProvenance24(RecoveryContext13(),view.today)
    }
}

/** Pass the original manual context here, never the result of a previous projection. */
@Composable
fun HealthSleepProvenance24(manual:RecoveryContext13,day:LocalDate) {
    val view=LocalHealthSleep24.current
    val p=view.project(manual,day)
    val reason=when(p.reason) {
        SleepReason24.MANUAL -> tr("Ручная запись за день","Manual entry for this day")
        SleepReason24.OFF -> tr("Только ручные данные","Manual data only")
        SleepReason24.NO_ACCESS -> tr("Нет доступа к сну; используется ручной режим","Sleep access unavailable; using manual mode")
        SleepReason24.HISTORICAL -> tr("Прошлая дата: только записи дневника","Past date: diary entries only")
        SleepReason24.MISSING -> tr("Нет свежих данных за дату пробуждения","No fresh data for the wake date")
        SleepReason24.STALE -> tr("Последний результат устарел и не используется","Last result is stale and was not used")
        SleepReason24.INCOMPLETE -> tr("Нет подтверждённого итога сна; пропуск не равен нулю","No verified sleep total; missing is not zero")
        SleepReason24.HEALTH_CONNECT -> "Health Connect"
    }
    PairLine(tr("Источник сна","Sleep source"),reason)
    p.context.sleepMinutes?.let {PairLine(tr("Длительность","Duration"),"$it "+tr("мин","min"))}
    if(p.reason==SleepReason24.HEALTH_CONNECT){
        val en=LocalEnglish.current
        val zone=ZoneId.systemDefault()
        val formatter=DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
            .withLocale(if(en)Locale.ENGLISH else Locale.forLanguageTag("ru")).withZone(zone)
        PairLine(tr("Приложения-источники","Source apps"),p.origins.joinToString(", "))
        p.observedAt?.let { observed->
            val age=Duration.between(observed,view.now).toMinutes().coerceAtLeast(0)
            PairLine(tr("Окончание сна","Sleep ended"),formatter.format(observed)+" · "+zone.id)
            PairLine(tr("Давность","Age"),"$age "+tr("мин","min"))
        }
        p.refreshedAt?.let { PairLine(tr("Проверено локально","Last local refresh"),formatter.format(it)) }
        if(p.estimatedZone) Txt(tr("У источника не было смещения времени: для даты использована запасная зона.",
            "No source time offset was available; the date uses a fallback zone."),13,Muted)
    }
    Txt(tr("Сон показан как фактор игровой оценки. Утверждённого коэффициента сна нет: число восстановления и RP от него не меняются. Это не медицинская оценка.",
        "Sleep is a game-estimate input. No sleep adjustment has been calibrated: it changes neither the recovery score nor RP. This is not a medical assessment."),13,Muted)
}
