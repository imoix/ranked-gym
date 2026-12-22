package dev.rankedgym

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PendingSupplement21(val card:SupplementCard21,val kind:String,val slot:Int?=null)

/** Bind from the application owner, not a background network service. The repository stays local. */
@Composable
fun SupplementReminderBinding21(dao:SupplementDao21) {
    val c=LocalContext.current.applicationContext
    LaunchedEffect(dao,c) {
        combine(dao.supplementCards21(),dao.supplementEvents21()) { cards,events -> cards to events }.collect { (cards,events) ->
            withContext(Dispatchers.Default) { SupplementReminders21.sync(c,cards,events) }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { SupplementReminders21.reschedule(c,force=true) }
}

@Composable
fun SupplementsScreen21(dao:SupplementDao21,today:LocalDate,close:()->Unit) {
    val c=LocalContext.current
    val scope=rememberCoroutineScope()
    val cards by remember(dao){dao.supplementCards21()}.collectAsState(emptyList())
    val events by remember(dao){dao.supplementEvents21()}.collectAsState(emptyList())
    var dayRaw by rememberSaveable { mutableStateOf(today.toString()) }
    val day=parseSupplementDay21(dayRaw) ?: today
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var action by remember {mutableStateOf<PendingSupplement21?>(null)}
    var undoId by rememberSaveable {mutableStateOf<String?>(null)}
    var showArchived by rememberSaveable {mutableStateOf(false)}
    var notice by remember {mutableStateOf<SupplementResult21?>(null)}
    var saveError by remember {mutableStateOf(false)}
    var busy by remember {mutableStateOf(false)}
    var settings by rememberSaveable {mutableStateOf(false)}
    var enabled by remember {mutableStateOf(SupplementReminders21.enabled(c))}
    var allowed by remember {mutableStateOf(c.canNotify())}
    fun enableHere() {
        scope.launch {
            try {
                withContext(Dispatchers.Default) {
                    SupplementReminders21.sync(c,cards,events)
                    SupplementReminders21.setEnabled(c,true)
                }
                enabled=true
            } catch(e:CancellationException){throw e}
            catch(_:Exception){saveError=true}
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed=c.canNotify()
        if(allowed)enableHere()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {allowed=c.canNotify()}
    fun launch(call:suspend ()->SupplementResult21?,done:Boolean=true) {
        if(busy)return
        busy=true;saveError=false;notice=null
        scope.launch {
            try {
                val result=call()
                if(result==SupplementResult21.RECORDED || result==SupplementResult21.UNDONE) refreshWidgets(c)
                notice=result?.takeUnless { it in setOf(SupplementResult21.RECORDED,SupplementResult21.UNDONE) }
                if(result==null || result in setOf(SupplementResult21.RECORDED,SupplementResult21.UNDONE,
                        SupplementResult21.ALREADY_RECORDED,SupplementResult21.ALREADY_UNDONE,SupplementResult21.SLOT_RESOLVED)) {
                    if(done){ editorId=null;action=null;undoId=null }
                }
            } catch(e:CancellationException) {throw e}
            catch(_:Exception){saveError=true}
            finally{busy=false}
        }
    }
    val todayRows=events.filter {it.day==day.toString()}
    val active=cards.filterNot {it.archived}
    val energy=supplementEnergy21(events,day.toString())
    Sheet(tr("Добавки","Supplements"),{if(!busy)close()}) {
        Txt(tr("Только личные записи. Приложение не подбирает количество и не назначает приём.",
            "Personal records only. The app does not recommend amounts or when to take anything."),14,Muted)
        WrapActions {
            Pill("←"){dayRaw=day.minusDays(1).toString()}
            Txt(supplementDate21(day),16,bold=true)
            if(day<today)Pill("→"){dayRaw=day.plusDays(1).toString()}
            if(day!=today)Pill(tr("Сегодня","Today")){dayRaw=today.toString()}
        }
        val amount=energy.known.fmt()+tr(" ккал"," kcal")
        PairLine(tr("Записанная энергия","Logged energy"),if(energy.complete)amount
            else tr("Известно: ","Known: ")+amount+" · "+energy.unknownCount+tr(" без данных"," unknown"))
        WrapActions {
            Pill(tr("Новая карточка","New card"),true){editorId="new"}
            Pill(tr("Напоминания","Reminders"),enabled){settings=true}
            if(cards.any{it.archived})Pill(tr("Архив карточек","Archived cards"),showArchived){showArchived=!showArchived}
        }
        notice?.let {
            Txt(when(it){
                SupplementResult21.INVENTORY -> tr("Недостаточно учтённого остатка или отмена сделает его отрицательным.",
                    "Recorded stock is insufficient, or undo would make it negative.")
                SupplementResult21.SLOT_RESOLVED,SupplementResult21.ALREADY_RECORDED -> tr("Эта отметка уже учтена.","This entry is already recorded.")
                SupplementResult21.ALREADY_UNDONE -> tr("Эта запись уже отменена.","This entry was already undone.")
                SupplementResult21.INVALID_SLOT -> tr("Расписание изменилось. Открой карточку снова.","The schedule changed. Reopen the card.")
                SupplementResult21.ARCHIVED,SupplementResult21.NOT_FOUND,SupplementResult21.CONFLICT ->
                    tr("Запись изменилась или карточка недоступна.","The entry changed or the card is unavailable.")
                else -> ""
            },14,Accent)
        }
        if(saveError)Txt(tr("Не удалось сохранить запись.","Could not save the entry."),14,Accent)
        if(active.isEmpty())Txt(tr("Активных карточек пока нет.","No active cards yet."),14,Muted)
        (if(showArchived)cards else active).forEach { card ->
            Panel {
                Txt(card.label,18,bold=true)
                PairLine(tr("Учтённый остаток","Recorded stock"),
                    supplementRemaining21(card,events).fmt()+" "+card.unitLabel)
                if(card.archived)Pill(tr("Вернуть карточку","Restore card")){
                    launch({dao.saveSupplementCard21(card.copy(archived=false));null})
                } else {
                    if(day<=today)supplementSlots21(card,day).forEach { slot ->
                        val logged=todayRows.firstOrNull{it.cardId==card.id && it.slotMinute==slot && it.undoneAtMs==null}
                        WrapActions {
                            Txt(supplementMinute21(slot),15,bold=true)
                            if(logged==null) {
                                Pill(tr("Записать факт","Log taken")){action=PendingSupplement21(card,"TAKEN",slot)}
                                Pill(tr("Пропустить","Skip")){action=PendingSupplement21(card,"SKIPPED",slot)}
                            } else Txt(supplementEventLabel21(logged),13,Muted)
                        }
                    }
                    WrapActions {
                        if(day<=today)Pill(tr("Вне расписания","Log outside schedule")){action=PendingSupplement21(card,"TAKEN")}
                        Pill(tr("Изменить остаток","Adjust stock")){action=PendingSupplement21(card,"STOCK")}
                        Pill(tr("Редактировать","Edit")){editorId=card.id}
                        Pill(tr("В архив","Archive")){
                            launch({dao.saveSupplementCard21(card.copy(archived=true));null})
                        }
                    }
                }
            }
        }
        Txt(tr("Журнал","History"),18,bold=true)
        if(todayRows.isEmpty())Txt(tr("На эту дату записей нет.","No entries for this date."),14,Muted)
        todayRows.forEach { row ->
            Panel {
                Txt(row.labelSnapshot,16,bold=true)
                Txt(supplementEventLabel21(row),14,Muted)
                row.energyKcal?.let{PairLine(tr("Энергия из записи","Logged energy"),it.fmt()+tr(" ккал"," kcal"))}
                if(row.undoneAtMs==null)Pill(tr("Отменить запись","Undo entry")){undoId=row.id}
                else Txt(tr("Отменено","Undone"),13,Muted)
            }
        }
    }
    val id=editorId
    if(id!=null) {
        val old=cards.firstOrNull {it.id==id}
        if(id=="new" || old!=null) EditSupplementCard21(old,busy,{if(!busy)editorId=null}) {
            launch({dao.saveSupplementCard21(it);null})
        }
    }
    action?.let { chosen ->
        RecordSupplement21(chosen,if(chosen.kind=="STOCK")today else day,busy,{ if(!busy)action=null }) { request ->
            launch({dao.writeSupplement21(request)})
        }
    }
    val undo=events.firstOrNull{it.id==undoId}
    if(undo!=null) Sheet(tr("Отменить фактическую запись?","Undo the logged entry?"),{if(!busy)undoId=null}) {
        Txt(undo.labelSnapshot+" · "+supplementEventLabel21(undo))
        Txt(tr("Отмена исключит запись из остатка и итога калорий. История сохранится.",
            "Undo reverses this entry’s contribution to stock and energy. The history entry is retained."),13,Muted)
        Primary(tr("Подтвердить отмену","Confirm undo"),!busy){launch({dao.undoSupplement21(undo.id)})}
    }
    if(settings) Sheet(tr("Личные напоминания","Personal reminders"),{settings=false}) {
        Txt(tr("Напоминание не содержит названия и количества. Android может задерживать фоновые уведомления.",
            "The alert contains no name or amount. Android may delay background notifications."),14,Muted)
        Pill(tr("Напоминания на этом устройстве","Reminders on this device"),enabled){
            if(enabled) {
                if(runCatching { SupplementReminders21.setEnabled(c,false) }.isSuccess) enabled=false
                else saveError=true
            } else if(allowed)enableHere()
            else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if(!allowed)Txt(tr("Без разрешения Android журнал и расписание работают без уведомлений.",
            "Without Android permission, the journal and schedule work without notifications."),13,Muted)
        val prior=remember{SupplementReminders21.quiet(c)}
        var start by rememberSaveable {mutableStateOf(prior.first?.let(::supplementMinute21).orEmpty())}
        var end by rememberSaveable {mutableStateOf(prior.second?.let(::supplementMinute21).orEmpty())}
        Field(tr("Тихо с (ЧЧ:ММ)","Quiet from (HH:MM)"),start){start=it.take(5)}
        Field(tr("Тихо до (ЧЧ:ММ)","Quiet until (HH:MM)"),end){end=it.take(5)}
        val a=parseSupplementMinute21(start)
        val b=parseSupplementMinute21(end)
        Primary(tr("Сохранить тихие часы","Save quiet hours"),
            start.isBlank()&&end.isBlank() || a!=null&&b!=null&&a!=b){
            SupplementReminders21.setQuiet(c,a,b)
            Motivation23.clearVisible(c)
            Motivation23.refresh(c)
        }
    }
}

@Composable
private fun EditSupplementCard21(
    old:SupplementCard21?,busy:Boolean,close:()->Unit,apply:(SupplementCard21)->Unit,
) {
    val id=rememberSaveable(old?.id) {old?.id ?: uid()}
    val created=rememberSaveable(old?.id) {old?.createdAtMs ?: now()}
    var label by rememberSaveable(id){mutableStateOf(old?.label.orEmpty())}
    var unit by rememberSaveable(id){mutableStateOf(old?.unitLabel.orEmpty())}
    var stock by rememberSaveable(id){mutableStateOf(old?.openingUnits?.inputText().orEmpty())}
    var energy by rememberSaveable(id){mutableStateOf(old?.energyPerUnitKcal?.inputText().orEmpty())}
    var raw by rememberSaveable(id){mutableStateOf(old?.scheduleRaw.orEmpty())}
    var minuteRaw by rememberSaveable(id){mutableStateOf("")}
    var mask by rememberSaveable(id){mutableIntStateOf(0)}
    var remind by rememberSaveable(id){mutableStateOf(old?.remind ?: false)}
    val rows=remember(raw){decodeSupplementSchedule21(raw)}
    val minute=parseSupplementMinute21(minuteRaw)
    val candidate=stock.num()?.let { initial ->
        val value=energy.num()
        if(energy.isNotBlank() && value==null) null else SupplementCard21(id,label.trim(),unit.trim(),initial,
            value,raw,remind&&rows.isNotEmpty(),old?.archived ?: false,created)
            .takeIf {runCatching {it.validate()}.isSuccess}
    }
    Sheet(if(old==null)tr("Новая карточка","New card") else tr("Редактировать карточку","Edit card"),close) {
        Field(tr("Название","Name"),label){label=it.take(120)}
        if(old==null) {
            Field(tr("Своя единица учёта","Your unit of record"),unit){unit=it.take(40)}
            Field(tr("Начальный остаток, свои единицы","Opening stock, your units"),stock,number=true){stock=it}
        } else PairLine(tr("Единица учёта","Recorded unit"),unit)
        Field(tr("Ккал на твою единицу (необязательно)","Kcal per your unit (optional)"),energy,number=true){energy=it}
        Txt(tr("Оставь пустым, если на этикетке нет данных для твоей единицы. Ноль вводится только явно.",
            "Leave blank if the label does not give energy for your unit. Enter zero only explicitly."),13,Muted)
        Txt(tr("Твоё расписание","Your schedule"),17,bold=true)
        rows.forEach { slot ->
            PairLine(supplementMinute21(slot.minute),DayOfWeek.entries.filter {
                (slot.daysMask and (1 shl (it.value-1)))!=0
            }.map { supplementWeekday21(it) }.joinToString(" · "))
            Pill(tr("Убрать время","Remove time")){raw=encodeSupplementSchedule21(rows.filterNot{it.minute==slot.minute})}
        }
        WrapActions {DayOfWeek.entries.forEach { day ->
            val bit=1 shl (day.value-1)
            Pill(supplementWeekday21(day),(mask and bit)!=0){mask=mask xor bit}
        }}
        Field(tr("ЧЧ:ММ","HH:MM"),minuteRaw){minuteRaw=it.take(5)}
        Pill(tr("Добавить время","Add time"),mask>0&&minute!=null){
            if(mask>0 && minute!=null && (rows.size<28 || rows.any{it.minute==minute})) {
                val trimmed=if(rows.any{it.minute==minute})rows.filterNot{it.minute==minute} else rows
                val prior=rows.firstOrNull{it.minute==minute}?.daysMask ?: 0
                raw=encodeSupplementSchedule21(trimmed+SupplementSlot21(mask or prior,minute))
                mask=0;minuteRaw=""
            }
        }
        if(rows.isNotEmpty())Pill(tr("Напоминать об этом расписании","Reminder for this schedule"),remind){remind=!remind}
        Primary(tr("Сохранить карточку","Save card"),candidate!=null&&!busy){candidate?.let(apply)}
    }
}

@Composable
private fun RecordSupplement21(
    selected:PendingSupplement21,day:LocalDate,busy:Boolean,close:()->Unit,apply:(SupplementRequest21)->Unit,
) {
    val id=rememberSaveable(selected.card.id,selected.kind,selected.slot,day.toString()){uid()}
    val time=rememberSaveable(id){now()}
    var units by rememberSaveable(id){mutableStateOf("")}
    var subtract by rememberSaveable(id){mutableStateOf(false)}
    val amount=units.num()?.takeIf{it.isFinite()&&it>0 && it<=1_000_000}
    val skip=selected.kind=="SKIPPED"
    val stock=selected.kind=="STOCK"
    val title=when {
        skip->tr("Отметить пропуск","Mark skipped")
        stock->tr("Изменить учтённый остаток","Adjust recorded stock")
        else->tr("Записать фактическое количество","Log actual amount")
    }
    Sheet(title,close) {
        Txt(selected.card.label,18,bold=true)
        PairLine(tr("Дата","Date"),supplementDate21(day))
        selected.slot?.let{PairLine(tr("Время расписания","Scheduled time"),supplementMinute21(it))}
        if(skip)Txt(tr("Пропуск не меняет остаток или калории.","A skip does not change stock or energy."),13,Muted)
        else {
            if(stock) WrapActions {
                Pill(tr("Прибавить","Add to stock"),!subtract){subtract=false}
                Pill(tr("Вычесть","Subtract from stock"),subtract){subtract=true}
            }
            Field(tr("Количество: ","Amount: ")+selected.card.unitLabel,units,number=true){units=it}
            if(!stock)Txt(tr("Введи уже принятое количество, а не предложенную дозу.",
                "Enter the amount already taken. No dose is suggested."),13,Muted)
        }
        Primary(tr("Подтвердить запись","Confirm entry"),!busy&&(skip||amount!=null)){
            if(skip||amount!=null)apply(SupplementRequest21(id,selected.card.id,day.toString(),selected.kind,
                if(skip)null else amount?.let{if(stock&&subtract)-it else it},selected.slot,time))
        }
    }
}

internal fun parseSupplementMinute21(value:String):Int? {
    val parsed=Regex("""([0-2][0-9]):([0-5][0-9])""").matchEntire(value.trim()) ?: return null
    val hour=parsed.groupValues[1].toInt().takeIf {it<24} ?: return null
    return hour*60+parsed.groupValues[2].toInt()
}
private fun supplementMinute21(value:Int):String=String.format(Locale.ROOT,"%02d:%02d",value/60,value%60)

@Composable private fun supplementWeekday21(day:DayOfWeek):String=when(day) {
    DayOfWeek.MONDAY->tr("Пн","Mon")
    DayOfWeek.TUESDAY->tr("Вт","Tue")
    DayOfWeek.WEDNESDAY->tr("Ср","Wed")
    DayOfWeek.THURSDAY->tr("Чт","Thu")
    DayOfWeek.FRIDAY->tr("Пт","Fri")
    DayOfWeek.SATURDAY->tr("Сб","Sat")
    DayOfWeek.SUNDAY->tr("Вс","Sun")
}

@Composable private fun supplementDate21(day:LocalDate):String=day.format(
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(if(LocalEnglish.current)Locale.ENGLISH else Locale.forLanguageTag("ru")),
)

@Composable private fun supplementEventLabel21(row:SupplementEvent21):String = when(row.kind) {
    "SKIPPED"->tr("Пропуск","Skipped")
    "STOCK"->tr("Остаток: ","Stock: ")+(if((row.units ?: 0.0)>0) "+" else "")+
        (row.units?.fmt() ?: "—")+" "+row.unitSnapshot
    else -> tr("Записано: ","Taken: ")+(row.units?.fmt() ?: "—")+" "+row.unitSnapshot
}
