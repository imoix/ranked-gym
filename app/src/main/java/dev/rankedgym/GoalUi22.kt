package dev.rankedgym

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

data class GoalMetricOption22(val key:String,val titleRu:String,val titleEn:String,val unit:GoalUnit22)

data class GoalObservation22(val sourceRecordId:String,val reading:GoalReading22,val partial:Boolean=false) {
    fun usable(unit:GoalUnit22,asOf:LocalDate):GoalReading22? =
        reading.takeIf { !partial && it.unit==unit && it.date<=asOf &&
            sourceRecordId.isNotBlank() && sourceRecordId.length<=256 &&
            sourceRecordId.none(Char::isISOControl) }

    fun recordedBaseline(unit:GoalUnit22,asOf:LocalDate):GoalBaseline22? =
        usable(unit,asOf)?.let {
            GoalBaseline22(it.value,it.date.toString(),it.unit,GoalEvidence22.RECORDED,sourceRecordId)
        }
}

private fun parsedGoalDay22(raw:String):LocalDate? =
    runCatching { LocalDate.parse(raw.trim()) }.getOrNull()?.takeIf { it.year in 1..9999 }

@Composable
private fun goalUnitLabel22(unit:GoalUnit22):String = when(unit) {
    GoalUnit22.KG -> tr("кг","kg")
    GoalUnit22.CM -> tr("см","cm")
    GoalUnit22.PERCENT -> "%"
    GoalUnit22.RP -> "RP"
    GoalUnit22.REPS -> tr("повт.","reps")
    GoalUnit22.COUNT -> tr("шт.","count")
    GoalUnit22.WEIGHTED_SETS -> tr("взвеш. подходы","weighted sets")
    GoalUnit22.KCAL -> tr("ккал","kcal")
    GoalUnit22.G -> tr("г","g")
    GoalUnit22.ML -> tr("мл","ml")
    GoalUnit22.SECONDS -> tr("с","s")
    GoalUnit22.METRES -> tr("м","m")
}

@Composable
fun GoalUi22(
    versions:List<GoalRevision22>,
    options:List<GoalMetricOption22>,
    today:LocalDate,
    latest:(metricKey:String,asOf:LocalDate)->GoalObservation22?,
    save:suspend (GoalRevision22,Int)->GoalRevision22?,
    close:()->Unit,
) {
    val scope=rememberCoroutineScope()
    var asOfText by rememberSaveable { mutableStateOf(today.toString()) }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val asOf=parsedGoalDay22(asOfText)?.takeIf { it<=today }
    val latestGoals=remember(versions,today) { goalsAt22(versions,today) }
    val goals=remember(asOf,versions){asOf?.let { goalsAt22(versions,it) }.orEmpty()}
    val outdated=tr("Цель уже изменилась. Открой текущую версию.","The goal has changed. Open the current revision.")
    val error=tr("Не удалось сохранить цель.","Could not save the goal.")
    fun write(value:GoalRevision22,expected:Int,done:()->Unit) {
        if(busy)return
        busy=true;status=null
        scope.launch {
            try { if(save(value,expected)==null)status=outdated else done() }
            catch(e:CancellationException){throw e}
            catch(_:Exception){status=error}
            finally { busy=false }
        }
    }
    Sheet(tr("Цели","Goals"),{ if(!busy)close() }) {
        Field(tr("Состояние на дату","Status as of"),asOfText){asOfText=it.take(10)}
        if(asOf==null)Txt(tr("Укажи сегодняшнюю или прошлую дату в формате ГГГГ-ММ-ДД.",
            "Enter today or an earlier date as YYYY-MM-DD."),13,Muted)
        if(asOf!=today)Pill(tr("Сегодня","Today")){asOfText=today.toString()}
        if(asOf!=null && goals.isEmpty())Txt(tr("На эту дату нет активных целей.","No active goals on this date."),14,Muted)
        if(asOf==today)Primary(tr("Новая цель","New goal"),options.isNotEmpty() && !busy){editorId=""}
        if(asOf==today && options.isEmpty()) Txt(tr("Добавь подходящий замер или результат, чтобы выбрать показатель.",
            "Record a matching measurement or result to select a metric."),14,Muted)
        goals.forEach { goal ->
            val current=asOf?.let { latest(goal.metricKey,it)?.usable(goal.baseline.unit,it) }
            val progress=goal.arithmetic22().progressAt(current,requireNotNull(asOf))
            val unit=goalUnitLabel22(goal.baseline.unit)
            Panel {
                Txt(goal.label,17,bold=true)
                PairLine(tr("Исходное значение","Baseline"),goal.baseline.value.fmt()+" "+unit)
                PairLine(tr("Дата исходного значения","Baseline date"),goal.baseline.day)
                PairLine(tr("Источник исходного значения","Baseline source"),
                    if(goal.baseline.provenance==GoalEvidence22.MANUAL)tr("Введено вручную","Entered manually")
                    else tr("Снимок записи","Recorded snapshot"))
                PairLine(tr("Цель","Target"),goal.target.fmt()+" "+unit)
                PairLine(tr("Версия записана","Revision saved"),goal.recordedDay)
                PairLine(tr("Срок","Due date"),goal.deadline ?: tr("Без срока","No deadline"))
                val statusText=when(progress.status) {
                    GoalProgressStatus22.UNKNOWN -> tr("Нет сопоставимых данных","No comparable data")
                    GoalProgressStatus22.IN_PROGRESS -> tr("В процессе","In progress")
                    GoalProgressStatus22.REACHED -> tr("Достигнута","Reached")
                    GoalProgressStatus22.OVERDUE -> tr("Срок прошёл, цель не достигнута","Due date passed; not reached")
                }
                val resultPercent=progress.rawFraction?.let { ratio -> (ratio*100).takeIf { it.isFinite() } }
                PairLine(tr("Прогресс","Progress"),resultPercent?.let { it.fmt()+"% · "+statusText } ?: statusText)
                progress.barFraction?.let { fraction -> LinearProgressIndicator(progress={fraction.toFloat()}) }
                if(asOf==today && latestGoals.any { it.goalId==goal.goalId && it.revision==goal.revision })
                    WrapActions {
                        Pill(tr("Изменить цель","Edit goal")){if(!busy)editorId=goal.goalId}
                        Pill(tr("В архив","Archive")) { write(goal.copy(archived=true,recordedDay=today.toString(),
                            createdAtMs=now()),goal.revision) {} }
                    }
            }
        }
        status?.let { Txt(it,14,Muted) }
    }
    val editorBase=latestGoals.firstOrNull { it.goalId==editorId }
    if(editorId!=null && (editorId=="" || editorBase!=null)) GoalEditSheet22(
        editorBase,options,today,latest,busy,{if(!busy)editorId=null},
    ) { draft -> write(draft,editorBase?.revision ?: 0){editorId=null} }
}

@Composable
private fun GoalEditSheet22(
    base:GoalRevision22?,options:List<GoalMetricOption22>,today:LocalDate,
    latest:(String,LocalDate)->GoalObservation22?,busy:Boolean,close:()->Unit,save:(GoalRevision22)->Unit,
) {
    val english=LocalEnglish.current
    val id=rememberSaveable(base?.goalId){base?.goalId ?: goalId22()}
    var metric by rememberSaveable(base?.goalId){mutableStateOf(base?.metricKey ?: options.firstOrNull()?.key)}
    var query by rememberSaveable {mutableStateOf("")}
    var title by rememberSaveable(base?.goalId){mutableStateOf(base?.label.orEmpty())}
    var directionName by rememberSaveable(base?.goalId) { mutableStateOf((base?.direction ?: GoalDirection22.INCREASE).name) }
    var target by rememberSaveable(base?.goalId){mutableStateOf(base?.target?.inputText().orEmpty())}
    var deadline by rememberSaveable(base?.goalId){mutableStateOf(base?.deadline.orEmpty())}
    var manual by rememberSaveable { mutableStateOf(false) }
    var baselineValue by rememberSaveable { mutableStateOf("") }
    var baselineDay by rememberSaveable { mutableStateOf(today.toString()) }
    val chosen=options.firstOrNull { it.key==metric }
    val titleFallback=chosen?.let { if(english)it.titleEn else it.titleRu }.orEmpty()
    val baseline=if(base!=null)base.baseline else chosen?.let { selected ->
        if(manual) {
            val value=baselineValue.num()
            val date=parsedGoalDay22(baselineDay)
            if(value==null || date==null || date>today)null
            else GoalBaseline22(value,date.toString(),selected.unit,GoalEvidence22.MANUAL)
        } else latest(selected.key,today)?.recordedBaseline(selected.unit,today)
    }
    val due=parsedGoalDay22(deadline)
    val draft=runCatching {
        require(deadline.isBlank() || due!=null)
        GoalRevision22(id,base?.revision ?: 0,requireNotNull(metric),title.trim().ifBlank { titleFallback },
            requireNotNull(baseline),GoalDirection22.valueOf(directionName),requireNotNull(target.num()),
            due?.toString(),today.toString(),now()).validate()
    }.getOrNull()
    Sheet(if(base==null)tr("Новая цель","New goal") else tr("Изменить цель","Edit goal"),close) {
        if(base==null) {
            Field(tr("Поиск показателя","Search metrics"),query){query=it.take(60)}
            val matches=options.filter { query.isBlank() || it.titleRu.contains(query,true) || it.titleEn.contains(query,true) }
            val current=chosen?.let { if(english)it.titleEn else it.titleRu }
            if(current!=null)PairLine(tr("Выбран показатель","Selected metric"),current)
            WrapActions {
                matches.take(25).forEach { option ->
                    Pill(if(english)option.titleEn else option.titleRu,chosen==option){
                        if(metric!=option.key){metric=option.key;baselineValue="";target=""}
                    }
                }
            }
            if(matches.size>25)Txt(tr("Уточни поиск, чтобы показать другие показатели.",
                "Narrow the search to show other metrics."),13,Muted)
            WrapActions {
                Pill(tr("Из записи","From record"),!manual){manual=false}
                Pill(tr("Вручную","Manual"),manual){manual=true}
            }
            if(manual && chosen!=null) {
                Field(tr("Исходное значение","Baseline")+" ("+goalUnitLabel22(chosen.unit)+")",
                    baselineValue,number=true){baselineValue=it.take(18)}
                Field(tr("Дата исходного значения","Baseline date"),baselineDay){baselineDay=it.take(10)}
            } else if(!manual && baseline==null)
                Txt(tr("Нет полного значения по выбранному показателю.",
                    "No complete value for the selected metric."),13,Muted)
        }
        if(baseline!=null) {
            PairLine(tr("Исходное значение","Baseline"),baseline.value.fmt()+" "+goalUnitLabel22(baseline.unit))
            PairLine(tr("Дата исходного значения","Baseline date"),baseline.day)
            PairLine(tr("Источник","Source"),
                if(baseline.provenance==GoalEvidence22.MANUAL)tr("Вручную","Manual")
                else tr("Снимок записи","Recorded snapshot"))
        }
        Field(tr("Название цели","Goal name"),title){title=it.take(120)}
        WrapActions {
            Pill(tr("Увеличить","Increase"),directionName==GoalDirection22.INCREASE.name){
                directionName=GoalDirection22.INCREASE.name
            }
            Pill(tr("Уменьшить","Decrease"),directionName==GoalDirection22.DECREASE.name){
                directionName=GoalDirection22.DECREASE.name
            }
        }
        Field(tr("Целевое значение","Target"),target,number=true){target=it.take(18)}
        Field(tr("Срок, необязательно","Due date, optional"),deadline){deadline=it.take(10)}
        PairLine(tr("Дата записи версии","Revision saved date"),today.toString())
        if(draft==null && target.isNotBlank())Txt(tr("Проверь направление, исходное значение и срок.",
            "Check the direction, baseline and due date."),13,Muted)
        if(base!=null)Txt(tr("Исходная запись и сам замер не изменятся.",
            "The baseline snapshot and original measurement will not change."),13,Muted)
        Primary(tr("Сохранить цель","Save goal"),draft!=null && !busy){draft?.let(save)}
    }
}
