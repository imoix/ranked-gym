package dev.rankedgym

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private val waterJson21=Json
private fun Water21Undo.frozen21()=waterJson21.encodeToString(this)

internal fun formatWaterMl21(amount:Long,english:Boolean):String =
    NumberFormat.getIntegerInstance(if(english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .format(amount)+(if(english) " ml" else " мл")

internal fun localWaterDate21(day:LocalDate,english:Boolean):String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(if(english) Locale.ENGLISH else Locale.forLanguageTag("ru")).format(day)

@Composable
internal fun Water21Panel(
    entries:List<Entry>,settings:ProfileSettings14,day:LocalDate,followToday:Boolean,
    selectDay:(LocalDate)->Unit,
) {
    val context=LocalContext.current.applicationContext
    val commands=remember(context) { Water21Commands(GymDb.get(context)) }
    val profile=remember(context) { context.profileStore14() }
    val scope=rememberCoroutineScope()
    val english=LocalEnglish.current
    val formatter=remember(english) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(if(english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
    }
    val value=remember(day,entries) { waterProjection21(day,entries) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var encodedExpected by rememberSaveable { mutableStateOf<String?>(null) }
    val expected=remember(encodedExpected) {
        encodedExpected?.let { runCatching { waterJson21.decodeFromString<Entry>(it) }.getOrNull() }
    }
    var rawAmount by rememberSaveable { mutableStateOf("") }
    var rawGoal by rememberSaveable { mutableStateOf("") }
    var rawGlass by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var undoText by rememberSaveable { mutableStateOf<String?>(null) }
    val undo=remember(undoText) {
        undoText?.let { runCatching { waterJson21.decodeFromString<Water21Undo>(it) }.getOrNull() }
    }
    var error by remember { mutableStateOf<String?>(null) }
    val saveError=tr("Не удалось сохранить воду. Попробуй снова.","Could not save water. Try again.")
    val staleError=tr("Запись уже изменилась. Открой её снова.","This entry has changed. Open it again.")
    fun dismiss() {
        if(!busy) { sheet=null; encodedExpected=null; error=null }
    }
    fun run(action:suspend ()->Unit) {
        if(busy) return
        busy=true
        error=null
        scope.launch {
            try { action() }
            catch(e:CancellationException) { throw e }
            catch(_:Exception) { error=saveError }
            finally { busy=false }
        }
    }
    fun apply(change:Water21Undo?) {
        if(change==null) error=staleError else {
            undoText=change.frozen21()
            sheet=null
            encodedExpected=null
            refreshWidgets(context)
        }
    }
    fun add(ml:Int) = run { apply(commands.add(ml,day.takeUnless { followToday })) }
    fun openEntry(row:Entry) {
        if(busy) return
        encodedExpected=waterJson21.encodeToString(row)
        rawAmount=row.water.toString()
        error=null
        sheet="edit"
    }
    Panel {
        Txt(tr("Вода","Water"),19,bold=true)
        val amount=formatWaterMl21(value.amountMl,english)
        val goal=settings.waterGoalMl
        if(goal>0) {
            PairLine(tr("За день","Daily total"),"$amount / ${formatWaterMl21(goal.toLong(),english)}",true)
            LinearProgressIndicator(progress={value.progress(goal).toFloat()/goal},modifier=Modifier.fillMaxWidth())
        } else PairLine(tr("За день","Daily total"),amount,true)
        Primary(tr("Стакан +","Glass +")+formatWaterMl21(settings.glassMl.toLong(),english),!busy) {
            run { apply(commands.add(profile.read().settings.glassMl,day.takeUnless { followToday })) }
        }
        WrapActions {
            listOf(100,500).filter { it!=settings.glassMl }.forEach { ml ->
                Pill("+"+formatWaterMl21(ml.toLong(),english)) { add(ml) }
            }
            Pill(tr("Своя порция","Custom amount")) {
                if(!busy) { rawAmount=""; error=null; sheet="add" }
            }
            Pill(tr("Цель и стакан","Goal and glass")) {
                if(!busy) {
                    rawGoal=settings.waterGoalMl.takeIf { it>0 }?.toString().orEmpty()
                    rawGlass=settings.glassMl.toString()
                    error=null
                    sheet="settings"
                }
            }
            Pill(tr("История воды","Water history")) {
                if(!busy) { error=null; sheet="history" }
            }
        }
        undo?.takeIf { it.day==day.toString() }?.let { previous ->
            Pill(tr("Отменить изменение воды","Undo water change")) {
                run {
                    if(commands.undo(previous)) {
                        undoText=null
                        refreshWidgets(context)
                    } else {
                        undoText=null
                        error=staleError
                    }
                }
            }
        }
        if(sheet==null) error?.let { Txt(it,14,Accent) }
        if(value.portions.isEmpty()) Txt(tr("Вода за эту дату ещё не записана.","No water logged for this date."),14,Muted)
        value.portions.forEachIndexed { index,row ->
            PairLine(
                tr("Порция ","Portion ")+(value.portions.size-index),
                formatWaterMl21(row.water.toLong(),english),
            )
            Pill(tr("Исправить порцию ","Edit portion ")+(value.portions.size-index)) { openEntry(row) }
        }
    }
    if(sheet=="history") Sheet(tr("История воды","Water history"),::dismiss) {
        val totals=remember(entries) {
            entries.asSequence().filter { it.water>0 && validDay20(it.day) }.groupBy { it.day }
                .toSortedMap(reverseOrder()).entries.take(31)
                .map { (d,rows)-> waterProjection21(LocalDate.parse(d),rows) }
        }
        Txt(tr("Последние 31 день с записями. Для более ранних дней используй выбор даты в дневнике.",
            "Latest 31 dates with water. Use the diary date picker to open earlier dates."),14,Muted)
        if(totals.isEmpty()) Txt(tr("Пока нет записей.","No entries yet."),14,Muted)
        totals.forEach { item ->
            Pill(item.day.format(formatter)+" · "+formatWaterMl21(item.amountMl,english),
                chosen=item.day==day) { selectDay(item.day); dismiss() }
        }
    }
    if(sheet=="settings") Sheet(tr("Цель и стакан","Goal and glass"),::dismiss) {
        val goalValue=if(rawGoal.isBlank()) 0 else waterAmount21(rawGoal,0,MAX_WATER_PORTION_ML21)
        val glassValue=waterAmount21(rawGlass,1,MAX_WATER_GLASS_ML21)
        Txt(tr("Цель можно не задавать. Новый объём стакана действует только на будущие записи.",
            "You can leave the goal unset. A new glass size applies only to future entries."),14,Muted)
        Field(tr("Дневная цель, мл","Daily goal, ml"),rawGoal,number=true) { rawGoal=it }
        Field(tr("Объём стакана, мл","Glass size, ml"),rawGlass,number=true) { rawGlass=it }
        if(goalValue==null || glassValue==null) Txt(tr("Цель: 0–50 000 мл; стакан: 1–2000 мл. Целые числа.",
            "Goal: 0–50,000 ml; glass: 1–2,000 ml. Use whole numbers."),14,Accent)
        error?.let { Txt(it,14,Accent) }
        Primary(tr("Сохранить","Save"),!busy && goalValue!=null && glassValue!=null) {
            if(goalValue!=null && glassValue!=null) run {
                profile.update { state ->
                    state.copy(settings=state.settings.copy(waterGoalMl=goalValue,glassMl=glassValue))
                }
                sheet=null
                refreshWidgets(context)
            }
        }
    }
    val editing=expected?.takeIf { sheet=="edit" }
    if(sheet=="add" || editing!=null) Sheet(
        if(editing!=null) tr("Исправить порцию","Edit portion") else tr("Своя порция","Custom amount"),
        ::dismiss,
    ) {
        val entryDay=editing?.let { LocalDate.parse(it.day) } ?: day
        PairLine(tr("Дата","Date"),entryDay.format(formatter))
        val amount=waterAmount21(rawAmount,1,MAX_WATER_PORTION_ML21)
        Field(tr("Объём порции, мл","Portion volume, ml"),rawAmount,number=true){ rawAmount=it }
        if(rawAmount.isNotBlank() && amount==null) Txt(tr("Укажи целое число от 1 до 50 000 мл.",
            "Enter a whole number from 1 to 50,000 ml."),14,Accent)
        error?.let { Txt(it,14,Accent) }
        Primary(tr("Сохранить","Save"),!busy && amount!=null && (editing==null || amount!=editing.water)) {
            if(amount!=null) {
                if(editing!=null) run { apply(commands.correct(editing,amount)) }
                else add(amount)
            }
        }
        if(editing!=null) Pill(tr("Убрать воду из записи","Remove water from entry")) {
            run { apply(commands.correct(editing,0)) }
        }
    }
}