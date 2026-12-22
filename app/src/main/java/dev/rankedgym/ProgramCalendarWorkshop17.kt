package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
private fun shortDay17(day:Int)=DayOfWeek.of(day).getDisplayName(TextStyle.SHORT,
    if(LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru"))

@Composable
fun ProgramCalendarWorkshop17(
    workspace:ProgramWorkspace17,program:ProgramSnapshot17,today:LocalDate,activeWorkout:Boolean,
    busy:Boolean,close:()->Unit,busyDates:Set<LocalDate> = emptySet(),save:(ProgramWorkspace17)->Unit,
) {
    val cal=workspace.calendar(program.programId)
    val occupied=busyDates + if(activeWorkout) setOf(today) else emptySet()
    var fixed by rememberSaveable { mutableStateOf(false) }
    var newBlock by rememberSaveable { mutableStateOf(false) }
    var placeBlock by remember { mutableStateOf<NamedProgramBlock17?>(null) }
    var choice by remember { mutableStateOf<ProgramAppointment17?>(null) }
    var swapping by remember { mutableStateOf<ProgramAppointment17?>(null) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var pauseEditor by remember { mutableStateOf(false) }
    fun put(calendar:ProgramCalendar17,skip:ProgramSkipChoice17=workspace.skipChoice) {
        save(workspace.copy(calendars=workspace.calendars+(program.programId to calendar),skipChoice=skip))
    }

    Sheet(tr("Блоки и календарь","Blocks and calendar"),close) {
        val weekStart=today.plusDays(offset.toLong())
        Panel {
            Txt(program.name,18,bold=true)
            val period=cal.sequence.at(program,today)
            if(period.incompatible) Txt(tr("План изменился: несовместимое расписание не применяется.",
                "The plan changed: an incompatible schedule is inactive."),13,Accent)
            PairLine(tr("Текущая неделя","Current week"),period.week?.let { w ->
                (period.block?.weeks?.indexOfFirst { it.id==w.id }?.plus(1) ?: 0).toString()
            } ?: tr("Основной план","Base plan"))
            if(period.paused) Txt(tr("Расписание на паузе","Schedule paused"),14,Accent)
            PairLine(tr("Рабочие подходы в этих 7 днях","Planned work sets in these 7 days"),
                plannedProgramSets17(program,cal,weekStart,weekStart.plusDays(6),workspace.swaps).toString())
            WrapActions {
                Pill(tr("Дни недели","Weekdays")) { fixed=true }
                Pill(tr("Пауза","Pause")) { pauseEditor=true }
                if(workspace.blocks.size<120) Pill(tr("Новый блок","New block")) { newBlock=true }
            }
        }
        workspace.blocks.filter { it.block.programId==program.programId }.forEach { named ->
            Panel {
                Txt(named.title,16,bold=true)
                PairLine(tr("Недель","Weeks"),named.block.weeks.size.toString())
                named.block.weeks.forEachIndexed { i,w ->
                    PairLine(tr("Неделя","Week")+" ${i+1}",if(w.deload) tr("Разгрузка","Deload") else
                        if(w.fixed?.isEmpty()==true) tr("Отдых","Rest") else if(w.days.isNotEmpty()) tr("Свои цели","Custom targets")
                        else tr("Основные цели","Base targets"))
                }
                Pill(tr("Запланировать блок","Schedule block")) { placeBlock=named }
            }
        }
        if(cal.sequence.segments.isNotEmpty()) {
            Txt(tr("Последовательность блоков","Block sequence"),17,bold=true)
            cal.sequence.segments.forEach { seg ->
                val block=workspace.blocks.find { it.block.id==seg.block.id && it.block.revision==seg.block.revision }
                PairLine(seg.start.toString(),(block?.title ?: seg.block.id)+" · "+
                    (seg.repeats?.toString() ?: tr("повтор до нового блока","repeat until replaced")))
            }
        }
        Panel {
            WrapActions {
                if(offset>-350) Pill("← 7") { offset-=7 }
                Pill(tr("Сегодня","Today")) { offset=0 }
                if(offset<350) Pill("7 →") { offset+=7 }
            }
            for(n in 0L..6L) {
                val date=weekStart.plusDays(n)
                val row=cal.appointment(program,date)
                val status=if(date in occupied) tr("Записано/начато","Logged/started") else
                    row?.let { program.day(it.dayId)?.title } ?: tr("Нет занятия","No appointment")
                PairLine(date.toString(),status)
                if(row!=null && date !in occupied) {
                    WrapActions {
                        Pill(tr("Пропуск / перенос","Skip / move")) { choice=row }
                        if(row.source>=today || row.date>=today)
                            Pill(tr("Замена движения","Swap movement")) { swapping=row }
                    }
                }
            }
        }
        if(cal.changes.isNotEmpty()) {
            Txt(tr("Изменения и отмена","Changes and undo"),17,bold=true)
            cal.changes.toSortedMap(compareByDescending { it }).entries.take(20).forEach { (source,target) ->
                PairLine(source.toString(),target?.toString() ?: tr("Пропуск","Skipped"))
                if(!busy && source !in occupied && (target==null || target !in occupied))
                    Pill(tr("Отменить изменение","Undo change")) {
                        cal.restore(program,source,occupied).updated?.let { put(it) }
                    }
            }
        }
    }
    if(fixed) {
        val existing=cal.sequence.at(program,today).fixed.orEmpty()
        ProgramWeekSchedule17(program,existing,{ fixed=false }) { map ->
            val effective=if(activeWorkout) today.plusDays(1) else today
            // Future historical rules are kept unless explicitly edited. Existing exceptions
            // and workouts retain their source days; collisions remain visible as inactive.
            val revised=cal.sequence.copy(baseVersions=cal.sequence.baseVersions+(effective to map))
            put(cal.copy(sequence=revised)); fixed=false
        }
    }
    if(newBlock) ProgramBlockEditor17(program,{ newBlock=false }) { record ->
        save(workspace.copy(blocks=workspace.blocks+record)); newBlock=false
    }
    placeBlock?.let { named ->
        var from by rememberSaveable(named.block.id) { mutableStateOf((if(activeWorkout) today.plusDays(1) else today).toString()) }
        var count by rememberSaveable(named.block.id) { mutableStateOf("1") }
        val date=parseDateInput17(from)
        val repeat=count.trim().toIntOrNull()
        val valid=date!=null && date>=today && (!activeWorkout || date>today) &&
            (count.isBlank() || repeat!=null && repeat in 1..100) && cal.sequence.segments.none { it.start==date } &&
            cal.sequence.segments.size<120 && named.block.compatible(program)
        Sheet(tr("Запланировать блок","Schedule block"),{ placeBlock=null }) {
            Txt(named.title,19,bold=true)
            Field(tr("Дата начала · ГГГГ-ММ-ДД","Start date · YYYY-MM-DD"),from) { from=it }
            Field(tr("Число повторов","Repeats"),count,number=true) { count=it }
            Txt(tr("Пустое число повторов означает повтор до начала другого блока.",
                "Leave the repeat count blank to repeat until a later block starts."),13,Muted)
            if(!valid) Txt(tr("Проверь дату, программу и совпадение с другим блоком.",
                "Check the date, program compatibility, and overlapping starts."),13,Muted)
            Primary(tr("Подтвердить блок","Confirm block"),!busy && valid) {
                if(date!=null) put(cal.copy(sequence=cal.sequence.copy(
                    segments=(cal.sequence.segments+ProgramSegment17(date,named.block,repeat)).sortedBy { it.start })))
                placeBlock=null
            }
        }
    }
    if(pauseEditor) {
        var from by rememberSaveable { mutableStateOf(today.plusDays(1).toString()) }
        var to by rememberSaveable { mutableStateOf("") }
        val a=parseDateInput17(from)
        val b=parseDateInput17(to)
        Sheet(tr("Пауза расписания","Schedule pause"),{ pauseEditor=false }) {
            Field(tr("С · ГГГГ-ММ-ДД","From · YYYY-MM-DD"),from) { from=it }
            Field(tr("По · необязательно","Through · optional"),to) { to=it }
            Txt(tr("Пауза скрывает плановые дни, но не историю. Недели блока продолжают идти по датам.",
                "A pause suppresses planned days, not history. Block weeks still follow the calendar."),14,Muted)
            Primary(tr("Добавить паузу","Add pause"),!busy && a!=null && a>=today && (!activeWorkout || a>today) &&
                (to.isBlank() || b!=null && b>=a!!)) {
                if(a!=null && cal.sequence.pauses.size<1000) put(cal.copy(sequence=cal.sequence.copy(pauses=cal.sequence.pauses+ProgramPause17(a,b))))
                pauseEditor=false
            }
            cal.sequence.pauses.forEach { pause ->
                PairLine(pause.from.toString(),pause.through?.toString() ?: tr("Без конца","Open ended"))
                if(!busy) Pill(tr("Убрать паузу","Remove pause")) {
                    put(cal.copy(sequence=cal.sequence.copy(pauses=cal.sequence.pauses-pause))); pauseEditor=false
                }
            }
        }
    }
    choice?.let { hit ->
        ProgramMoveEditor17(program,cal,hit,today,occupied,workspace.skipChoice,busy,{ choice=null }) { candidate,remembered ->
            put(candidate,remembered); choice=null
        }
    }
    swapping?.let { hit ->
        ProgramSwapEditor17(workspace,program,cal,hit,busy,{ swapping=null }) { new ->
            save(workspace.copy(swaps=workspace.swaps+new)); swapping=null
        }
    }
}

private fun parseDateInput17(raw:String):LocalDate? =
    runCatching { LocalDate.parse(raw.trim()).takeIf { it.year in 1970..9999 } }.getOrNull()

@Composable
private fun ProgramWeekSchedule17(program:ProgramSnapshot17,initial:Map<Int,String>,close:()->Unit,save:(Map<Int,String>)->Unit) {
    var selected by remember { mutableIntStateOf(1) }
    var week by remember(initial) { mutableStateOf(initial) }
    Sheet(tr("Неделя программы","Program week"),close) {
        Txt(tr("Один слот в день. Повторы одного дня программы разрешены.","One slot per weekday. A program day can repeat."),14,Muted)
        WrapActions {
            (1..7).forEach { n->Pill(shortDay17(n),selected==n){ selected=n } }
        }
        PairLine(shortDay17(selected),week[selected]?.let { program.day(it)?.title } ?: tr("Нет занятия","No appointment"))
        WrapActions {
            Pill(tr("Отдых","Rest")) { week=week-selected }
            program.days.forEach { day->Pill(day.title,week[selected]==day.id) { week=week+(selected to day.id) } }
        }
        Primary(tr("Подтвердить правило недели","Confirm week rule")) { save(week) }
    }
}

@Composable
private fun ProgramBlockEditor17(program:ProgramSnapshot17,close:()->Unit,save:(NamedProgramBlock17)->Unit) {
    val default=tr("Блок","Block")
    var title by rememberSaveable { mutableStateOf(default) }
    var weeks by remember { mutableStateOf(listOf(ProgramWeek17("week:"+uid()))) }
    var weekIndex by remember { mutableIntStateOf(0) }
    var choosingDay by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableStateOf<ProgramDay17?>(null) }
    var schedule by remember { mutableStateOf(false) }
    val w=weeks[weekIndex]
    fun replace(next:ProgramWeek17) { weeks=weeks.mapIndexed { i,x -> if(i==weekIndex) next else x } }
    Sheet(tr("Редактор блока","Block editor"),close) {
        Field(tr("Название","Name"),title) { title=it.take(40) }
        WrapActions {
            weeks.forEachIndexed { i,_->Pill((i+1).toString(),i==weekIndex){ weekIndex=i } }
            if(weeks.size<12) Pill("+") { weeks=weeks+ProgramWeek17("week:"+uid());weekIndex=weeks.lastIndex }
        }
        WrapActions {
            Pill(tr("Разгрузка","Deload"),w.deload) { replace(w.copy(deload=!w.deload)) }
            Pill(tr("Неделя отдыха","Rest week"),w.fixed?.isEmpty()==true) { replace(w.copy(fixed=if(w.fixed?.isEmpty()==true) null else emptyMap())) }
            Pill(tr("Дни недели","Weekdays")) { schedule=true }
            Pill(tr("Изменить цели дня","Edit day targets")) { choosingDay=true }
            if(weeks.size>1) Pill(tr("Удалить неделю","Remove week")) {
                weeks=weeks.filterIndexed { i,_->i!=weekIndex };weekIndex=weekIndex.coerceAtMost(weeks.lastIndex)
            }
            if(weeks.size<12) Pill(tr("Копия недели","Duplicate week")) {
                weeks=weeks+w.copy(id="week:"+uid());weekIndex=weeks.lastIndex
            }
        }
        Txt(tr("По умолчанию разгрузка оставляет разминку и примерно половину рабочих подходов. Свои цели дня сохраняются без изменений.",
            "Deload defaults to preserving warm-ups and roughly half the work sets. Custom day targets stay as entered."),13,Muted)
        Primary(tr("Сохранить в библиотеку","Save to library"),title.isNotBlank() && title.none { it.isISOControl() }) {
            save(NamedProgramBlock17(title.trim(),ProgramBlock17("block:"+uid(),1,program.programId,weeks)))
        }
    }
    if(schedule) ProgramWeekSchedule17(program,w.fixed.orEmpty(),{ schedule=false }) {
        replace(w.copy(fixed=it));schedule=false
    }
    if(choosingDay) Sheet(tr("Выбрать день","Choose day"),{ choosingDay=false }) {
        program.days.forEach { day ->
            Pill(day.title) {
                val snapshot=w.days[day.id] ?: if(w.deload) deloadProgramDay17(day) else day
                selectedDay=snapshot;choosingDay=false
            }
        }
    }
    selectedDay?.let { d ->
        ProgramDayEditor17(ProgramDayDraft17(d.id,d.title,d.slots),{ selectedDay=null }) {
            replace(w.copy(days=w.days+(d.id to ProgramDay17(d.id,it.title,it.slots))));selectedDay=null
        }
    }
}

@Composable
private fun ProgramMoveEditor17(
    program:ProgramSnapshot17,calendar:ProgramCalendar17,hit:ProgramAppointment17,today:LocalDate,
    busyDates:Set<LocalDate>,default:ProgramSkipChoice17,busy:Boolean,close:()->Unit,
    save:(ProgramCalendar17,ProgramSkipChoice17)->Unit,
) {
    var action by remember { mutableStateOf(default) }
    var rememberMode by remember { mutableStateOf(false) }
    val first=calendar.nextOpen(program,maxOf(today,hit.date.plusDays(1)),busy=busyDates)
    var destination by rememberSaveable { mutableStateOf(first?.toString().orEmpty()) }
    val chosen=parseDateInput17(destination)
    Sheet(tr("Пропуск или перенос","Skip or move"),close) {
        PairLine(tr("Исходный день","Original day"),hit.source.toString())
        PairLine(tr("Сейчас","Current date"),hit.date.toString())
        WrapActions {
            Pill(tr("Пропустить","Skip"),action==ProgramSkipChoice17.SKIP) { action=ProgramSkipChoice17.SKIP }
            Pill(tr("Перенести","Move"),action==ProgramSkipChoice17.MOVE) { action=ProgramSkipChoice17.MOVE }
            Pill(tr("Календарь","Calendar"),action==ProgramSkipChoice17.CALENDAR) { action=ProgramSkipChoice17.CALENDAR }
            Pill(tr("Запомнить выбор","Remember choice"),rememberMode) { rememberMode=!rememberMode }
        }
        if(action==ProgramSkipChoice17.MOVE)
            Field(tr("На дату · ГГГГ-ММ-ДД","New date · YYYY-MM-DD"),destination) { destination=it }
        if(action==ProgramSkipChoice17.CALENDAR) {
            Primary(tr("Вернуться в календарь","Back to calendar"),!busy) {
                if(rememberMode) save(calendar,action) else close()
            }
        } else {
            val proposal=when(action) {
                ProgramSkipChoice17.SKIP -> calendar.change(program,hit.source,hit.date,null,today,busyDates)
                ProgramSkipChoice17.MOVE -> chosen?.let { calendar.change(program,hit.source,hit.date,it,today,busyDates) }
                else -> null
            }
            if(proposal?.conflict!=null) Txt(tr("День недоступен. Занятые или начатые занятия не перезаписываются.",
                "That date is unavailable. Occupied or started appointments are not overwritten."),14,Accent)
            Primary(tr("Подтвердить календарь","Confirm change"),!busy && proposal?.updated!=null) {
                proposal?.updated?.let { save(it,if(rememberMode) action else default) }
            }
        }
    }
}

@Composable
private fun ProgramSwapEditor17(
    workspace:ProgramWorkspace17,program:ProgramSnapshot17,calendar:ProgramCalendar17,hit:ProgramAppointment17,
    busy:Boolean,close:()->Unit,save:(ProgramSwap17)->Unit,
) {
    val book=LocalBook.current
    val day=resolveProgramDay17(program,calendar.sequence,hit.dayId,hit.source,workspace.swaps) ?: return
    var slotId by rememberSaveable { mutableStateOf<String?>(null) }
    var nextId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var scope by remember { mutableStateOf(ProgramSwapScope17.OCCURRENCE) }
    val previous=day.day.slots.find { it.id==slotId }
    val next=book.visible().find { it.id==nextId }
    Sheet(tr("Предпросмотр замены","Swap preview"),close) {
        PairLine(tr("Исходный день","Original day"),hit.source.toString())
        WrapActions {
            day.day.slots.forEach { slot->Pill(slot.recordedName,slot.id==slotId) { slotId=slot.id;nextId=null;query="" } }
        }
        if(previous!=null) {
            Field(tr("Новое движение","New movement"),query) { query=it }
            book.visible().filter { move->move.matches(query) && day.day.slots.none { it.movementId==move.id } }
                .take(12).forEach { m->Pill(m.label(),m.id==nextId) { nextId=m.id } }
            WrapActions {
                Pill(tr("Только это занятие","This appointment"),scope==ProgramSwapScope17.OCCURRENCE) { scope=ProgramSwapScope17.OCCURRENCE }
                Pill(tr("Эта неделя","This week"),scope==ProgramSwapScope17.WEEK) { scope=ProgramSwapScope17.WEEK }
                Pill(tr("Будущие повторы","Future occurrences"),scope==ProgramSwapScope17.FUTURE) { scope=ProgramSwapScope17.FUTURE }
            }
            if(next!=null) PairLine(previous.recordedName,next.label())
            Txt(tr("Повторы сохранятся, вес будет пустым. Начатое занятие не меняется.",
                "Reps remain; the new weight is blank. Started workouts are unchanged."),13,Muted)
            Primary(tr("Подтвердить замену","Confirm swap"),!busy && next!=null && workspace.swaps.size<1000) {
                next?.let {
                    save(ProgramSwap17("swap:"+uid(),program.programId,hit.dayId,previous.id,it.id,it.name,hit.source,scope))
                }
            }
        }
    }
}
