package dev.rankedgym

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val HEALTH_EXPORT24="exercise-export-opt-in"
private fun healthControl24(c:Context)=c.applicationContext.getSharedPreferences("ranked-health24-device",Context.MODE_PRIVATE)
fun disableHealthExport24(c:Context) { healthControl24(c).edit().remove(HEALTH_EXPORT24).remove("exercise-last-success").apply() }

internal data class HealthAccess24(
    val db:GymDb,val provider:HealthProvider24,val available:HealthAvailability24,val grants:Set<String>,
    val rows:List<HealthStatus24>,val day:LocalDate,val zone:ZoneId,val refresh:()->Unit,
)
internal val LocalHealthAccess24=compositionLocalOf<HealthAccess24?> { null }

@Composable
internal fun ProvideHealthAccess24(ready:Boolean,today:LocalDate,zone:ZoneId,content:@Composable ()->Unit) {
    if(!ready){content();return}
    val ctx=LocalContext.current.applicationContext
    val db=remember(ctx){GymDb.get(ctx)}
    val native=remember(ctx){NativeHealthProvider24(ctx)}
    val dao=remember(db){db.healthImport24()}
    val rows by remember(dao){dao.status24()}.collectAsState(initial=emptyList())
    val host=LocalLifecycleOwner.current
    var generation by remember{mutableIntStateOf(0)}
    DisposableEffect(host) {
        val x=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_RESUME)generation++}
        host.lifecycle.addObserver(x)
        onDispose {host.lifecycle.removeObserver(x)}
    }
    val available=remember(native,generation){native.availability()}
    val grants=remember(native,generation){native.grants()}
    val sleep=rows.any{it.kind==HealthKind24.SLEEP.name && it.enabled}
    val sleepGranted=available==HealthAvailability24.AVAILABLE && HealthKind24.SLEEP.readPermission in grants
    LaunchedEffect(rows,grants,available) {
        if(available!=HealthAvailability24.AVAILABLE)return@LaunchedEffect
        for(r in rows.filter { it.enabled }){
            val k=HealthKind24.entries.firstOrNull{it.name==r.kind} ?: continue
            if(k.readPermission !in grants){
                try { dao.setLinked24(k,false) }
                catch(c:CancellationException){throw c}
                catch(_:Exception){android.util.Log.w("RankedGym","Could not clear disconnected health cache")}
                if(k==HealthKind24.SLEEP)disableHealthSleep24(ctx)
            }
        }
        if(HealthKind24.EXERCISE.writePermission !in grants && healthControl24(ctx).getBoolean(HEALTH_EXPORT24,false))disableHealthExport24(ctx)
    }
    CompositionLocalProvider(LocalHealthAccess24 provides HealthAccess24(db,native,available,grants,rows,today,zone){generation++}) {
        ProvideHealthSleep24(dao,sleep,sleep,sleepGranted,today,zone,content)
    }
}

@Composable
private fun healthTitle24(k:HealthKind24):String=when(k){
    HealthKind24.SLEEP->tr("Сон","Sleep")
    HealthKind24.HEART_RATE->tr("Пульс","Heart rate")
    HealthKind24.HRV->tr("Вариабельность пульса","Heart rate variability")
    HealthKind24.STEPS->tr("Шаги","Steps")
    HealthKind24.WEIGHT->tr("Вес","Weight")
    HealthKind24.BODY_FAT->tr("Доля жира","Body fat percentage")
    HealthKind24.LEAN_BODY_MASS->tr("Безжировая масса","Lean body mass")
    HealthKind24.EXERCISE->tr("Экспорт тренировок","Exercise export")
}

@Composable
private fun healthValue24(k:HealthKind24,v:Double?):String {
    val formatter=java.text.NumberFormat.getNumberInstance(if(LocalEnglish.current) java.util.Locale.ENGLISH else java.util.Locale.forLanguageTag("ru"))
    formatter.maximumFractionDigits=2
    val unit=when(k){
        HealthKind24.SLEEP->tr("мин","min"); HealthKind24.HRV->tr("мс","ms")
        HealthKind24.HEART_RATE->tr("уд/мин","bpm"); HealthKind24.STEPS->tr("шагов","steps")
        HealthKind24.WEIGHT, HealthKind24.LEAN_BODY_MASS->tr("кг","kg"); HealthKind24.BODY_FAT->"%"; else->""
    }
    return v?.let{formatter.format(it)+" "+unit} ?: tr("Нет числа в источнике","No value supplied")
}

@Composable
internal fun HealthSettings24(close:()->Unit) {
    val access=LocalHealthAccess24.current
    val ctx=LocalContext.current
    BackHandler(onBack=close)
    if(access==null) {Page(tr("Health Connect","Health Connect")){Primary(tr("Назад","Back"),action=close)};return}
    val ctrl=remember(ctx.applicationContext){healthControl24(ctx)}
    val dao=remember(access.db){access.db.healthImport24()}
    val scope=rememberCoroutineScope()
    val importer=remember(access.provider,dao){HealthImport24(access.provider,dao)}
    var pending by rememberSaveable{mutableStateOf<String?>(null)}
    var view by rememberSaveable{mutableStateOf<String?>(null)}
    var confirmDisconnect by rememberSaveable{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf<String?>(null)}
    var exportOpt by remember(ctrl){mutableStateOf(ctrl.getBoolean(HEALTH_EXPORT24,false))}
    var lastExport by remember(ctrl){mutableLongStateOf(ctrl.getLong("exercise-last-success",0))}
    val genericError=tr("Обмен не завершён. Проверь разрешения и повтори.","Could not finish. Check permissions and retry.")
    val denied=tr("Разрешение не выдано. Ручной дневник работает.","Permission not granted. Manual diary still works.")
    val completed=tr("Обмен завершён.", "Sync finished.")
    val kind=HealthKind24.entries.firstOrNull{it.name==view}
    fun operation(block:suspend ()->Unit) {
        if(busy)return
        busy=true;message=null
        scope.launch {
            try {block()} catch(c:CancellationException){throw c} catch(_:Exception){message=genericError}
            finally {busy=false;access.refresh()}
        }
    }
    val choose=rememberHealthPermissionRequest24 { grants->
        val selected=HealthKind24.entries.firstOrNull {it.name==pending}
        pending=null
        access.refresh()
        if(selected!=null) {
            val p=selected.readPermission ?: selected.writePermission
            if(p !in grants)message=denied
            else operation{
                if(selected==HealthKind24.EXERCISE){ctrl.edit().putBoolean(HEALTH_EXPORT24,true).apply();exportOpt=true}
                else dao.setLinked24(selected,true)
            }
        }
    }
    Page("Health Connect"){
        WrapActions {
            Pill(tr("Назад","Back"),action=close)
            Pill(tr("Разрешения Android","Android permissions")){ if(!healthPermissionSettings24(ctx))message=genericError }
        }
        Txt(tr("Обмен добровольный и запускается вручную. Включи только нужные типы. Ручные записи остаются отдельными и имеют приоритет для восстановления.","Sync is optional and manual. Enable only the types you need. Manual entries stay separate and take precedence for recovery."),14,Muted)
        if(access.available!=HealthAvailability24.AVAILABLE) {
            Txt(tr("Health Connect недоступен в этом профиле или на устройстве. Все ручные функции работают.","Health Connect is unavailable on this device or in this profile. Manual features still work."),16,bold=true)
        }
        for(k in HealthKind24.entries){
            val permission=k.readPermission ?: k.writePermission
            val row=access.rows.firstOrNull{it.kind==k.name}
            val linked=if(k==HealthKind24.EXERCISE)exportOpt else row?.enabled==true
            val allowed=access.available==HealthAvailability24.AVAILABLE && permission in access.grants
            val active=linked && allowed
            Panel {
                PairLine(healthTitle24(k),if(active)tr("Подключено","Connected") else tr("Выключено","Off"))
                if(k==HealthKind24.EXERCISE) Txt(tr("Передаются время начала и окончания завершённой тренировки. Без заметок, маршрута и подходов.","Sends start and end times of completed workouts, without notes, routes, or sets."),13,Muted)
                val last=if(k==HealthKind24.EXERCISE)lastExport.takeIf{it>0} else row?.lastSuccessMs
                if(last!=null)PairLine(tr("Последний успешный обмен","Last successful sync"),localHealthStamp24(last,access.zone))
                if(row?.status in setOf("PERMISSION","TRANSIENT","INVALID","TOKEN_EXPIRED","UNAVAILABLE","UNSUPPORTED"))
                    Txt(tr("Последний обмен не завершился.","Last sync did not finish."),13,Muted)
                WrapActions {
                    if(!active && !busy && pending==null && access.available==HealthAvailability24.AVAILABLE)
                        Pill(tr("Разрешить этот тип","Allow this type")){pending=k.name;choose(setOf(k))}
                    if(linked && !busy) Pill(tr("Отключить","Turn off")){
                        operation{
                            if(k==HealthKind24.EXERCISE){disableHealthExport24(ctx);exportOpt=false;lastExport=0}
                            else dao.setLinked24(k,false)
                            if(k==HealthKind24.SLEEP)disableHealthSleep24(ctx)
                            if(view==k.name)view=null
                        }
                    }
                    if(active && k.readPermission!=null)Pill(tr("Показать факты","View facts"),kind==k){view=if(kind==k)null else k.name}
                }
                if(active && kind==k) HealthReadFacts24(dao,k,access.day,access.zone)
                if(active && k==HealthKind24.SLEEP)HealthSleepSettings24()
            }
        }
        val maySync=access.available==HealthAvailability24.AVAILABLE && (access.rows.any{r->r.enabled && HealthKind24.entries.firstOrNull {it.name==r.kind}?.readPermission in access.grants} ||
            exportOpt && HealthKind24.EXERCISE.writePermission in access.grants)
        Primary(tr("Синхронизировать","Sync now"),maySync && !busy && pending==null) {
            operation {
                var failure=false
                for(k in HealthKind24.entries.filter { it.readPermission in access.grants && access.rows.any { r->r.enabled && r.kind==it.name } }){
                    val result=importer.sync(k); if(result.status!="OK")failure=true
                    else if(k==HealthKind24.SLEEP || k==HealthKind24.STEPS)importer.refreshDay(k,access.day,access.zone)
                }
                if(ctrl.getBoolean(HEALTH_EXPORT24,false) && HealthKind24.EXERCISE.writePermission in access.grants){
                    val result=syncExerciseExport24(ctx,access.db.healthExports24()){ctrl.getBoolean(HEALTH_EXPORT24,false)}
                    if(result.state==ExerciseAccess24.READY){lastExport=System.currentTimeMillis();ctrl.edit().putLong("exercise-last-success",lastExport).apply()}
                    else failure=true
                }
                message=if(failure)genericError else completed
            }
        }
        if(busy)Txt(tr("Обмен выполняется…","Syncing…"),14,Muted)
        message?.let{Txt(it,14,Muted)}
        if(!busy)Pill(tr("Отключить всё и удалить локальный кэш","Disconnect and clear local cache")){confirmDisconnect=true}
        Txt(tr("Экспорт резервной копии и отчёты по умолчанию не содержат импортированные записи Health Connect. Разрешения можно отозвать в Android.","Backups and default reports exclude imported Health Connect records. Permissions can be revoked in Android."),13,Muted)
    }
    if(confirmDisconnect)Sheet(tr("Отключить Health Connect?","Disconnect Health Connect?"),{confirmDisconnect=false}) {
        Txt(tr("Удалятся только импортированные копии на этом устройстве. Ручной дневник и записи в Health Connect не изменятся.","Only imported copies on this device are removed. Manual diary and Health Connect records are untouched."),14,Muted)
        Primary(tr("Отключить и удалить кэш","Disconnect and clear cache")) {
            confirmDisconnect=false
            operation {disableHealthExport24(ctx);disableHealthSleep24(ctx);dao.forgetAll24();exportOpt=false;lastExport=0;view=null}
        }
        Pill(tr("Отмена","Cancel")){confirmDisconnect=false}
    }
}

private fun localHealthStamp24(ms:Long,zone:ZoneId):String=
    Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

@Composable
private fun HealthReadFacts24(dao:HealthImportDao24,k:HealthKind24,day:LocalDate,zone:ZoneId) {
    if(k==HealthKind24.STEPS || k==HealthKind24.SLEEP) {
        val aggregate by remember(dao,k,day,zone){dao.observeDay24(k.name,day.toString(),zone.id)}.collectAsState(initial=null)
        val a=aggregate
        PairLine(tr("Итог за сегодня","Today's total"),healthValue24(k,a?.value))
        if(a!=null && a.origins.isNotBlank())PairLine(tr("Источник","Source"),a.origins)
        Txt(tr("Несколько источников не суммируются дважды.","Overlapping sources are not simply added together."),13,Muted)
    }
    val points by remember(dao,k){dao.recentFacts24(k.name,5)}.collectAsState(initial=emptyList())
    if(points.isEmpty())Txt(tr("Нет подтверждённых фактов для показа.","No confirmed facts to display."),13,Muted)
    for(p in points) {
        val z=p.startOff?.let{runCatching{java.time.ZoneOffset.ofTotalSeconds(it)}.getOrNull()} ?: zone
        val shown=p.startMs.let{localHealthStamp24(it,z)}
        PairLine(shown,healthValue24(k,p.value))
        Txt(p.origin+(if(p.historicalUnverified)tr(" · старая запись не перепроверена"," · older unverified record") else ""),12,Muted)
    }
}
