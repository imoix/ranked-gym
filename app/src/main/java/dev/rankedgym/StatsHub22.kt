package dev.rankedgym

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal fun customHubSpan22(a:String,b:String):StatsSpan22? {
    val start=exactStatsDay22(a) ?: return null
    val end=exactStatsDay22(b) ?: return null
    return if(start<=end) StatsSpan22.custom(start,end) else null
}

internal fun hubExtras22(rows:List<SupplementEvent21>)=StatsExtras22(
    supplementEnergy=rows.asSequence().filter { it.kind=="TAKEN" && it.undoneAtMs==null }
        .distinctBy { it.id }.mapNotNull { e ->
            val day=exactStatsDay22(e.day) ?: return@mapNotNull null
            val source=StatsSource22(StatsSourceKind22.SUPPLEMENT,e.id,day,e.labelSnapshot,e.labelSnapshot)
            StatsAmount22(source,e.energyKcal?.takeIf { it.isFinite() && it>=0 })
        }.toList()
)

internal fun goalTrackKeyHub22(id:String):String = if(id.length<=300 && id.none(Char::isISOControl)) id
    else "track:"+UUID.nameUUIDFromBytes(id.toByteArray(Charsets.UTF_8))

internal fun observationHub22(track:StatsTrack22?,asOf:LocalDate):GoalObservation22? {
    track ?: return null
    val unit=GoalUnit22.valueOf(track.unit.name)
    val p=track.points.lastOrNull { it.day<=asOf } ?: return null
    val value=p.value?.takeIf { it.isFinite() && it in 0.0..unit.max } ?: return null
    val id=if(p.sources.size==1) p.sources.single().id else "series:"+UUID.nameUUIDFromBytes(
        (track.id+"|"+p.id+"|"+p.day).toByteArray(Charsets.UTF_8))
    return GoalObservation22(id,GoalReading22(value,p.day,unit),p.partial)
}

private data class SourceRowHub22(val title:String,val detail:String,val workout:String?=null)
private fun sourceRowHub22(s:State,meals:List<Meal20>,events:List<SupplementEvent21>,k:StatsSourceKind22,id:String,en:Boolean):SourceRowHub22? {
    fun t(ru:String,eng:String)=if(en) eng else ru
    fun row(label:String,fields:List<String?>,workout:String?=null)=SourceRowHub22(label,fields.filterNotNull().joinToString("\n"),workout)
    return when(k) {
        StatsSourceKind22.WORKOUT_EFFORT -> s.sets.firstOrNull { it.id==id }?.let { e->
            val parent=s.history.firstOrNull { it.id==e.session } ?: return null
            row(e.name,listOf(parent.title,e.kind.name,e.note?.takeIf { it.isNotBlank() }),parent.id)
        }
        StatsSourceKind22.WORKOUT_SESSION -> s.history.firstOrNull { it.id==id }?.let {
            row(it.title,listOf(it.note?.takeIf(String::isNotBlank)),it.id)
        }
        StatsSourceKind22.BODY_MEASUREMENT -> s.bodyMeasurements.firstOrNull { it.id==id && it.deletedAtMs==null }?.let {
            row(t("Запись замера","Measurement entry"),listOf(it.day,it.metric+" · "+(it.side ?: t("вместе","combined")),it.value.toString()+" "+it.unit,it.method+" v"+it.methodVersion))
        }
        StatsSourceKind22.MEAL_PORTION -> meals.asSequence().filter { it.deletedAtMs==null }.mapNotNull { meal->
            meal.portions.firstOrNull { meal.id+":"+it.id==id }?.let { p->
                row(p.name,listOf(meal.day+" · "+meal.category,p.amount?.let { it.toString()+" "+(p.unit?.name ?: "") },
                    p.sourceRelease ?: p.source,p.preparation,p.macros.energyKcal?.let { it.toString()+t(" ккал"," kcal") }))
            }
        }.firstOrNull()
        StatsSourceKind22.LEGACY_NUTRITION,StatsSourceKind22.WATER -> s.entries.firstOrNull { it.id==id }?.let {
            if(k==StatsSourceKind22.WATER) row(t("Вода","Water"),listOf(it.day,it.water.toString()+t(" мл"," mL")))
            else row(it.name.ifBlank { t("Ручная запись","Manual entry") },listOf(it.day,it.kcal.toString()+t(" ккал"," kcal"),
                t("Белки / жиры / углеводы: ","Protein / fat / carbs: ")+listOf(it.protein,it.fat,it.carbs).joinToString(" / ")+t(" г"," g")))
        }
        StatsSourceKind22.SUPPLEMENT -> events.firstOrNull { it.id==id && it.kind=="TAKEN" && it.undoneAtMs==null }?.let {
            row(it.labelSnapshot,listOf(it.day,it.units?.let { u-> u.toString()+" "+it.unitSnapshot },
                it.energyKcal?.let { v->v.toString()+t(" ккал"," kcal") } ?: t("Энергия не указана","Energy not recorded")))
        }
        StatsSourceKind22.RECOVERY_OBSERVATION -> s.observations.firstOrNull { it.id==id }?.let {
            row(t("Наблюдение восстановления","Recovery observation"),listOf(it.day,it.groupId,
                it.trainingMonths?.let { v->t("Стаж, мес.: ","Training months: ")+v },
                it.selfRating?.let { v->t("Самооценка: ","Self-rating: ")+v },
                it.sleepMinutes?.let { v->t("Сон, мин.: ","Sleep minutes: ")+v }))
        }
    }
}

@Composable
internal fun StatsHub22(s:State,today:LocalDate,onDiary:(String)->Unit,legacy:@Composable ()->Unit) {
    val context=LocalContext.current
    val en=LocalEnglish.current
    val zone=ZoneId.systemDefault()
    val db=remember(context.applicationContext){GymDb.get(context.applicationContext)}
    val meals by remember(db){ db.foodJournal20().meals20() }.collectAsState(initial=emptyList())
    val events by remember(db){ db.supplements21().supplementEvents21() }.collectAsState(initial=emptyList())
    val goals=remember(db){db.goals22()}
    val versions by remember(goals){goals.goals22()}.collectAsState(initial=emptyList())
    val extras=remember(events){hubExtras22(events)}
    var page by rememberSaveable { mutableStateOf("home") }
    var preset by rememberSaveable { mutableStateOf("LAST_30") }
    var start by rememberSaveable {mutableStateOf(today.minusDays(6).toString())}
    var end by rememberSaveable {mutableStateOf(today.toString())}
    var sourceKind by rememberSaveable {mutableStateOf<String?>(null)}
    var sourceId by rememberSaveable {mutableStateOf<String?>(null)}
    val span=if(preset=="CUSTOM") customHubSpan22(start,end) else StatsPreset22.valueOf(preset).span22(today)
    val scope=rememberCoroutineScope()
    var exportToken by rememberSaveable {mutableStateOf<String?>(null)}
    val exportDir=remember(context.cacheDir){File(context.cacheDir,"stats22-report")}
    val failure=tr("Не удалось сохранить отчёт. Открой предпросмотр и повтори.","Could not save the report. Open the preview and try again.")
    val saved=tr("Отчёт сохранён.","Report saved.")
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri->
        val token=exportToken
        exportToken=null
        if(token!=null && runCatching { UUID.fromString(token).toString()==token }.getOrDefault(false)) {
            val pending=File(exportDir,token)
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        try { if(uri!=null) {
                            require(pending.isFile)
                            checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { out-> pending.inputStream().use { it.copyTo(out) } }
                        } } finally { pending.delete() }
                    }
                    if(uri!=null) Toast.makeText(context,saved,Toast.LENGTH_SHORT).show()
                } catch(c:CancellationException){throw c}
                catch(_:Exception){Toast.makeText(context,failure,Toast.LENGTH_LONG).show()}
            }
        } else if(uri!=null) Toast.makeText(context,failure,Toast.LENGTH_LONG).show()
    }
    BackHandler(enabled=page!="home" && sourceKind==null) { page="home" }
    if(page=="legacy") { legacy(); return }
    val showCharts=page=="home"
    val wantTracks=showCharts || page=="goals"
    val chartSpan=if(page=="goals") StatsSpan22(null,today) else span
    val tracks by key(s,meals,extras,zone,chartSpan,wantTracks) {
        produceState<List<StatsTrack22>?>(null) {
            if(wantTracks && chartSpan!=null) value=withContext(Dispatchers.Default){buildStatsCharts22(s,meals,chartSpan,zone,extras)}
        }
    }
    val close={page="home"}
    Page(tr("Статистика","Statistics")) {
        WrapActions {
            Pill(tr("Период и графики","Charts"),showCharts){page="home"}
            Pill(tr("Цели","Goals")){page="goals"}
            Pill(tr("Баланс групп и сторон","Body balance")){page="balance"}
            Pill(tr("Сравнение тела","Body timeline")){page="timeline"}
            Pill(tr("Отчёты","Reports")){page="reports"}
            Pill(tr("Подробности ранга и журнала","Rank and journal details")){page="legacy"}
        }
        if(showCharts || page=="balance"){
            Txt(tr("Период","Period"),18,bold=true)
            WrapActions {
                listOf("LAST_7" to tr("7 дней","7 days"),"LAST_30" to tr("30 дней","30 days"),
                    "LAST_90" to tr("90 дней","90 days"),"LAST_YEAR" to tr("Год","Year"),
                    "ALL" to tr("Всё время","All time"),"CUSTOM" to tr("Свой","Custom")).forEach { (key,label)->
                    Pill(label,preset==key){preset=key}
                }
            }
            if(preset=="CUSTOM"){
                Field(tr("С даты (ГГГГ-ММ-ДД)","From (YYYY-MM-DD)"),start){start=it.take(10)}
                Field(tr("По дату включительно","Through (inclusive)"),end){end=it.take(10)}
            }
            if(span==null) Txt(tr("Проверь даты и порядок диапазона.","Check the dates and their order."),14,Muted)
            else if(showCharts){
                val rows=tracks
                if(rows==null) Txt(tr("Читаю журнал…","Reading journal…"),14,Muted)
                else StatsCharts22(rows,span,onSource={ src->sourceKind=src.kind.name;sourceId=src.id })
            } else {
                val balance by key(s,span,today) { produceState<BodyBalance22?>(null) {
                    value=withContext(Dispatchers.Default){
                        val work=s.rankWork()
                        val through=(span.through ?: today).coerceAtMost(today)
                        val from=span.from ?: work.minOfOrNull { it.date } ?: through
                        val exposure=if(from<=through)accumulateMuscleImpact15(work,from,through) else null
                        bodyBalance22(Ranks.calculate(work,through,s.rankPolicy13()),exposure)
                    }
                } }
                val b=balance
                if(b!=null) BodyBalance22Panel(b){page="timeline"} else Txt(tr("Расчёт…","Calculating…"),14,Muted)
            }
        }
    }
    when(page){
        "goals"-> {
            val rows=tracks
            if(rows!=null){
                val byId=remember(rows){rows.associateBy { goalTrackKeyHub22(it.id) }}
                val opts=remember(rows){rows.map { GoalMetricOption22(goalTrackKeyHub22(it.id),it.titleRu,it.titleEn,GoalUnit22.valueOf(it.unit.name)) } }
                GoalUi22(versions,opts,today,{key,date->observationHub22(byId[key],date)},goals::saveGoal22,close)
            }
        }
        "timeline"->BodyTimeline22(s,today,close)
        "reports"->StatsReportScreen22(s,meals,today,zone,extras,close){ file->
            if(exportToken==null){
                val token=UUID.randomUUID().toString()
                exportToken=token
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            check(exportDir.isDirectory || exportDir.mkdirs())
                            // This app-private directory contains only disposable report previews.
                            exportDir.listFiles()?.filter { it.isFile && it.lastModified()<System.currentTimeMillis()-86_400_000L }?.forEach { it.delete() }
                            File(exportDir,token).writeBytes(file.bytes)
                        }
                        launcher.launch(file.filename)
                    } catch(c:CancellationException){throw c}
                    catch(_:Exception){ exportToken=null;withContext(Dispatchers.IO){File(exportDir,token).delete()};Toast.makeText(context,failure,Toast.LENGTH_LONG).show() }
                }
            }
        }
    }
    val k=sourceKind?.let {runCatching { StatsSourceKind22.valueOf(it) }.getOrNull()}
    if(k!=null && sourceId!=null) {
        val r=sourceRowHub22(s,meals,events,k,sourceId!!,en)
        val reference=tracks?.asSequence()?.flatMap { it.points.asSequence() }?.flatMap { it.sources.asSequence() }?.firstOrNull { it.kind==k && it.id==sourceId }
        Sheet(tr("Исходная запись","Source record"),{sourceKind=null;sourceId=null}) {
            if(r==null) Txt(tr("Запись больше недоступна.","The entry is no longer available."),14,Muted)
            else {
                Txt(r.title,18,bold=true)
                reference?.let { ref -> Txt(ref.day.toString(),14,Muted); (if(en) ref.detailEn else ref.detailRu)?.let { Txt(it,14) } }
                if(r.detail.isNotBlank())Txt(r.detail,15,lines=Int.MAX_VALUE)
                r.workout?.let { id->Pill(tr("Открыть тренировку","Open workout")){sourceKind=null;sourceId=null;onDiary(id)} }
            }
            Pill(tr("Закрыть","Close")){sourceKind=null;sourceId=null}
        }
    }
}