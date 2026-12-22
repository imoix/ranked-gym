package dev.rankedgym

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class BodyTimelineInput22(
    val work:List<Work>,val policy:RankPolicy13,val measurements:List<BodyMeasurement14>,
    val choices:List<LocalDate>,
)
private data class BodyTimelinePreviewKey22(
    val pair:BodyTimelinePair22?,val camera:BodyCamera18,val selected:Muscle?,val english:Boolean,
)

/** Timeline presents dated, non-clinical rank colours; no guesses at a user's physique. */
@Composable
internal fun BodyTimeline22(s:State,today:LocalDate,onClose:()->Unit) {
    val context=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val en=LocalEnglish.current
    val inputs by key(s,today) {
        produceState<BodyTimelineInput22?>(null) {
            value=withContext(Dispatchers.Default) {
                val work=s.rankWork()
                BodyTimelineInput22(work,s.rankPolicy13(),s.bodyMeasurements,
                    bodyTimelineChoices22(today,work,s.bodyMeasurements))
            }
        }
    }
    var aPick by rememberSaveable { mutableStateOf<Long?>(null) }
    var bPick by rememberSaveable { mutableStateOf<Long?>(null) }
    var camera by rememberSaveable(stateSaver=BodyCameraSaver18) { mutableStateOf(BodyCamera18()) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected=Muscle.entries.firstOrNull { it.name==selectedId }
    var dateSide by rememberSaveable { mutableStateOf<Int?>(null) }
    var expandRanks by rememberSaveable { mutableStateOf(false) }
    var measuredExport by rememberSaveable { mutableStateOf(false) }
    var saveKey by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var statusA by remember { mutableStateOf(BodyModelStatus18.LOADING) }
    var statusB by remember { mutableStateOf(BodyModelStatus18.LOADING) }
    var viewA by remember { mutableStateOf<BodyView?>(null) }
    var viewB by remember { mutableStateOf<BodyView?>(null) }
    var preview by remember { mutableStateOf<BodyTimelineImage22?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val input=inputs
    val choices=input?.choices.orEmpty()
    val b=bPick?.let(LocalDate::ofEpochDay)?.coerceAtMost(today) ?: choices.firstOrNull() ?: today
    val a=aPick?.let(LocalDate::ofEpochDay)?.coerceAtMost(today) ?: choices.getOrNull(1) ?: b
    val pair by key(input,a,b) {
        produceState<BodyTimelinePair22?>(null) {
            if(input!=null) value=withContext(Dispatchers.Default) {
                buildBodyTimeline22(a,b,input.work,input.policy,input.measurements)
            }
        }
    }
    // Keep the same two GLES contexts while exact-date replay recomputes. Old dates remain labelled
    // and export disabled until the new result arrives; no earlier values are presented as new ones.
    var lastComparison by remember { mutableStateOf<BodyTimelinePair22?>(null) }
    SideEffect { if(pair!=null && lastComparison!==pair) lastComparison=pair }
    val currentPreviewKey by rememberUpdatedState(BodyTimelinePreviewKey22(pair,camera,selected,en))
    val saveSuccess=tr("Сравнение сохранено.","Comparison saved.")
    val saveError=tr("Не удалось сохранить PNG.","Could not save the PNG.")
    val previewError=tr("Не удалось подготовить предпросмотр.","Could not prepare the preview.")
    val changedError=tr("Данные или ракурс изменились. Открой предпросмотр ещё раз.",
        "The data or camera changed. Open the preview again.")
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val key=saveKey
        if(key!=null) {
            scope.launch {
                saving=true
                try {
                    finishBodyTimeline22(context,key,uri)
                    if(uri!=null) message=saveSuccess
                } catch(cancel:CancellationException) { throw cancel }
                catch(_:Exception) { message=saveError }
                finally { saveKey=null; saving=false }
            }
        }
    }
    fun pending()=saving || saveKey!=null
    fun close() { if(!pending()) onClose() }
    fun changeCamera(next:BodyCamera18) { camera=next.checked() }
    fun chooseDay(index:Int,day:LocalDate) {
        if(index==0) aPick=day.toEpochDay() else bPick=day.toEpochDay()
        dateSide=null
    }
    fun export(pair22:BodyTimelinePair22) {
        if(exporting || pending()) return
        val key=currentPreviewKey
        val useModels=statusA in setOf(BodyModelStatus18.READY,BodyModelStatus18.STATIC_FALLBACK) &&
            statusB in setOf(BodyModelStatus18.READY,BodyModelStatus18.STATIC_FALLBACK)
        val left=viewA.takeIf { useModels }
        val right=viewB.takeIf { useModels }
        exporting=true
        message=null
        scope.launch {
            try {
                val image=buildBodyTimelinePreview22(pair22,en,measuredExport,left,right)
                if(currentPreviewKey==key) preview=image
                else { image.bitmap.recycle(); message=changedError }
            } catch(cancel:CancellationException) { throw cancel }
            catch(_:Exception) { message=previewError }
            finally { exporting=false }
        }
    }
    fun save(bitmap:Bitmap,dateA:LocalDate,dateB:LocalDate) {
        if(pending()) return
        val token=UUID.randomUUID().toString()
        saving=true
        saveKey=token
        scope.launch {
            try {
                stageBodyTimelineImage22(context,token,bitmap)
                launcher.launch("ranked-gym-body-${dateA}_${dateB}.png")
            } catch(cancel:CancellationException) { throw cancel }
            catch(_:Exception) {
                runCatching { finishBodyTimeline22(context,token,null) }
                saveKey=null
                message=saveError
            } finally { saving=false }
        }
    }

    Dialog(onDismissRequest=::close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding().imePadding()) {
            Page(tr("Сравнение тела","Body timeline")) {
                WrapActions {
                    Pill(tr("Закрыть сравнение","Close comparison"),action=::close)
                    Pill("A · "+timelineDate22(a,en)) { if(input!=null && !exporting) dateSide=0 }
                    Pill("B · "+timelineDate22(b,en)) { if(input!=null && !exporting) dateSide=1 }
                }
                val comparison=pair ?: lastComparison
                if(comparison==null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    return@Page
                }
                if(pair==null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Txt(tr("Обновление. Пока показаны ","Updating. Still showing ")+
                        timelineDate22(comparison.a.date,en)+" / "+timelineDate22(comparison.b.date,en),14,Muted)
                }
                Txt(tr("Цвет показывает игровой RP, а не форму тела. Замеры показаны отдельно и только на выбранную дату.",
                    "Colour shows game rank, not the shape of your body. The readings below are only from the selected dates."),14,Muted)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val height=if(maxWidth>=440.dp) 295.dp else 215.dp
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        Column(Modifier.weight(1f)) {
                            Txt("A · RP v${comparison.a.formulaVersion}",14,bold=true)
                            TimelineViewport22(comparison.a,selected,camera,::changeCamera,{selectedId=it.name},
                                Modifier.fillMaxWidth().height(height).testTag("bodyTimeline22-model-A"),
                                {statusA=it},{viewA=it})
                        }
                        Column(Modifier.weight(1f)) {
                            Txt("B · RP v${comparison.b.formulaVersion}",14,bold=true)
                            TimelineViewport22(comparison.b,selected,camera,::changeCamera,{selectedId=it.name},
                                Modifier.fillMaxWidth().height(height).testTag("bodyTimeline22-model-B"),
                                {statusB=it},{viewB=it})
                        }
                    }
                }
                if(statusA==BodyModelStatus18.LOADING || statusB==BodyModelStatus18.LOADING)
                    Txt(tr("Загрузка моделей…","Loading models…"),14,Muted)
                if(statusA==BodyModelStatus18.UNAVAILABLE || statusB==BodyModelStatus18.UNAVAILABLE) {
                    Txt(tr("3D недоступно. Таблица и статичный PNG работают.",
                        "3D is unavailable. The table and static PNG still work."),14,Muted)
                }
                WrapActions {
                    Pill(tr("Повернуть влево","Turn left")) { changeCamera(camera.copy(azimuth=camera.azimuth-.4f)) }
                    Pill(tr("Повернуть вправо","Turn right")) { changeCamera(camera.copy(azimuth=camera.azimuth+.4f)) }
                    Pill(tr("Приблизить","Zoom in")) { changeCamera(camera.copy(zoom=camera.zoom*1.24f)) }
                    Pill(tr("Отдалить","Zoom out")) { changeCamera(camera.copy(zoom=camera.zoom/1.24f)) }
                    Pill(tr("Сбросить обе модели","Reset both models")) { changeCamera(BodyCamera18()); selectedId=null }
                }
                selected?.let { group ->
                    comparison.rank.firstOrNull { it.muscle==group }?.let { rank ->
                        PairLine(group.label(),timelineRp22(rank.before)+" → "+timelineRp22(rank.after))
                    }
                }
                Panel {
                    if(comparison.a.date==comparison.b.date) Txt(tr("Выбрана одна и та же дата.",
                        "The same date is selected twice."),15,bold=true)
                    else if(comparison.hasComparableValues && !comparison.measurableChange) {
                        Txt(tr("В сопоставимых записях различий нет.","No differences in the comparable records."),14,Muted)
                    }
                    if(!comparison.hasComparableValues) Txt(tr("Недостаточно данных для числовой разницы.",
                        "Not enough data to calculate a difference."),14,Muted)
                    if(!comparison.sameRankVersion) Txt(tr("Версии ранга различаются: разницы RP не рассчитаны.",
                        "Rank formula versions differ: RP deltas are omitted."),14,Muted)
                    val overall=comparison.rank.first()
                    PairLine(timelineRankLabel22(null,en),timelineRp22(overall.before)+" → "+timelineRp22(overall.after))
                    PairLine(tr("Разница B − A","Difference B − A"),timelineDeltaRp22(overall.delta))
                    Pill(tr("По группам мышц","Muscle groups"),expandRanks){expandRanks=!expandRanks}
                    if(expandRanks) comparison.rank.drop(1).forEach { row ->
                        PairLine(timelineRankLabel22(row.muscle,en),timelineRp22(row.before)+" → "+timelineRp22(row.after))
                        row.delta?.let { PairLine(tr("Разница","Difference"),timelineDeltaRp22(it)) }
                    }
                }
                Panel {
                    Txt(tr("Замеры по датам","Dated readings"),19,bold=true)
                    if(comparison.measurements.isEmpty()) Txt(tr("На выбранные даты замеров нет.",
                        "No readings on the selected dates."),14,Muted)
                    comparison.measurements.forEach { row ->
                        val kind=row.key.kind
                        Txt(timelineKey22(row.key,en),15,bold=true)
                        PairLine("A",timelineReading22(row.a,kind,en))
                        row.a?.let { Txt("A · "+timelineMethod22(it,en),13,Muted) }
                        PairLine("B",timelineReading22(row.b,kind,en))
                        row.b?.let { Txt("B · "+timelineMethod22(it,en),13,Muted) }
                        PairLine(tr("Разница B − A","Difference B − A"),timelineDifference22(row.delta,kind,en))
                        if(row.incompatible) Txt(tr("Разные методы или версии","Different methods or versions"),13,Muted)
                    }
                }
                Panel {
                    Txt(tr("Экспорт сравнения","Export comparison"),19,bold=true)
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(checked=measuredExport,onCheckedChange={ measuredExport=it },
                            enabled=!exporting && !pending())
                        Txt(tr("Включить личные замеры в PNG","Include personal readings in the PNG"),14)
                    }
                    Primary(if(exporting) tr("Подготовка PNG…","Preparing PNG…")
                        else tr("Предпросмотр PNG","Preview PNG"),pair!=null && !exporting && !pending()) { pair?.let(::export) }
                    message?.let { Txt(it,14,Accent) }
                }
            }
        }
        dateSide?.let { index ->
            Sheet(if(index==0) tr("Дата A","Date A") else tr("Дата B","Date B"),{ dateSide=null }) {
                var text by rememberSaveable(index){ mutableStateOf((if(index==0) a else b).toString()) }
                val candidate=parseBodyDate14(text)?.takeIf { it<=today }
                Field(tr("Дата ГГГГ-ММ-ДД","Date YYYY-MM-DD"),text){text=it.take(10)}
                Primary(tr("Выбрать дату","Select date"),candidate!=null) {
                    candidate?.let { chooseDay(index,it) }
                }
                Pill(tr("Сегодня","Today")) { chooseDay(index,today) }
                if(choices.isNotEmpty()) Txt(tr("Недавние даты с записями","Recent dates with entries"),14,Muted)
                choices.take(15).forEach { date -> Pill(timelineDate22(date,en)) { chooseDay(index,date) } }
            }
        }
        preview?.let { image ->
            Sheet(tr("Предпросмотр PNG","PNG preview"),{if(!pending()){preview=null}}) {
                Txt(if(image.includesMeasurements) tr("Включены личные замеры.","Personal readings are included.")
                    else tr("Личные замеры скрыты.","Personal readings are hidden."),14,Muted)
                if(!image.withModels) Txt(tr("В этот PNG вошла статичная таблица без кадров 3D.",
                    "This PNG contains the static table without 3D frames."),14,Muted)
                // The same bitmap displayed here is written verbatim, not re-rendered after selection.
                Image(image.bitmap.asImageBitmap(),tr("Предпросмотр сравнения тела","Body comparison preview"),
                    Modifier.fillMaxWidth().testTag("bodyTimeline22-png-preview"))
                Primary(tr("Сохранить PNG","Save PNG"),!pending()) { save(image.bitmap,image.dateA,image.dateB) }
                message?.let { Txt(it,14,Accent) }
                Pill(tr("Закрыть предпросмотр","Close preview")) { if(!pending()) preview=null }
            }
        }
    }
}

@Composable
private fun TimelineViewport22(
    snapshot:BodyTimelineSnapshot22,active:Muscle?,camera:BodyCamera18,onCamera:(BodyCamera18)->Unit,
    onMuscle:(Muscle)->Unit,modifier:Modifier,status:(BodyModelStatus18)->Unit,view:(BodyView?)->Unit,
) {
    val label=tr("Модель на ","Model on ")+timelineDate22(snapshot.date,LocalEnglish.current)
    Box(modifier.semantics { contentDescription=label }) {
        BodyPreview18(PaintState(mode=0,active=active,scores=snapshot.scores.groups),camera,onCamera,
            onMuscle,Modifier.fillMaxSize(),pose=RigPose18.NEUTRAL,amount=0f,onStatus=status,onView=view)
    }
}