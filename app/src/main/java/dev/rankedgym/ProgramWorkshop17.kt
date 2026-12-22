package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class EditorDraft17(val programId:String,val revision:Long?,val name:String,val days:List<ProgramDayDraft17>)
private fun ProgramSnapshot17.editor17()=EditorDraft17(programId,revision,name,days.map { ProgramDayDraft17(it.id,it.title,it.slots) })
private fun ProgramDayDraft17.duplicate17():ProgramDayDraft17 {
    val links=slots.mapNotNull { it.linkId }.distinct().associateWith { "link:"+uid() }
    return copy(id="day:"+uid(),slots=slots.map { slot -> slot.copy(id="slot:"+uid(),
        steps=slot.steps.map { it.copy(id="step:"+uid()) },linkId=slot.linkId?.let { links[it] }) })
}
private fun EditorDraft17.complete17():ProgramSnapshot17? = completeTemplate17(programId,name.trim(),days.map { it.copy(title=it.title.trim()) })

/** Can be opened from the plan shelf. Workshops never touch Session/Effort. An optional legacy
 * mirror only runs for an explicit active-program selection, not any preview or library save. */
@Composable
fun ProgramWorkshop17(today:LocalDate,activeWorkout:Boolean=false,mirrorLegacyPlan:Boolean=false,
    busyDates:Set<LocalDate> = emptySet(),calendarInitially:Boolean=false,close:()->Unit) {
    val previousName=tr("Прежний план","Previous plan")
    val customName=tr("Своя программа","Custom")
    val newDayName=tr("Новый день","New day")
    val copySuffix=tr(" (копия)"," (copy)")
    val prefs=LocalContext.current.prefs()
    val book=LocalBook.current
    val scope=rememberCoroutineScope()
    var load by remember(prefs) { mutableStateOf(runCatching { prefs.readProgramWorkspace17() }) }
    val persisted=load.getOrNull()
    val workspace=persisted ?: ProgramWorkspace17()
    var pendingLegacy by remember { mutableStateOf<ProgramWorkspace17?>(null) }
    var editor by remember { mutableStateOf<EditorDraft17?>(null) }
    var targetProgram by rememberSaveable { mutableStateOf<String?>(null) }
    var showTemplates by rememberSaveable { mutableStateOf(false) }
    var showCalendar by rememberSaveable { mutableStateOf(calendarInitially) }
    var previewRestore by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<ProgramSaveStatus17?>(null) }
    var legacyFailed by remember { mutableStateOf(false) }
    fun save(draft:ProgramWorkspace17,mirror:Boolean=false,onDone:()->Unit={}) {
        if(busy || load.isFailure) return
        busy=true
        message=null
        val expected=persisted?.generation
        scope.launch {
            val result=withContext(Dispatchers.IO) {
                prefs.saveProgramWorkspace17(expected,draft,mirrorLegacyPlan && mirror,book)
            }
            busy=false
            message=result.status
            if(result.saved!=null) { load=Result.success(result.saved); onDone() }
            else if(result.status==ProgramSaveStatus17.STALE)
                load=runCatching { prefs.readProgramWorkspace17() }
        }
    }

    Sheet(tr("Программы","Programs"),{ if(!busy) close() }) {
        if(load.isFailure) {
            Txt(tr("Библиотека не открылась. Сохранённые данные не тронуты.",
                "The program library could not be opened. Saved data is untouched."),15,Accent)
        } else {
            if(activeWorkout)
                Txt(tr("Активная тренировка сохранит свои цели. Сменить программу можно после завершения.",
                    "The current workout keeps its targets. Switch programs after finishing it."),14,Muted)
            if(workspace.ledgers.isEmpty() && (prefs.contains("plan") || prefs.contains("block")) && !busy)
                Primary(tr("Предпросмотр переноса прежнего плана","Review migration of previous plan")) {
                    val old=runCatching { migrateProgramWorkspace17(prefs,book,"program:"+uid(),previousName) }
                    pendingLegacy=old.getOrNull()
                    legacyFailed=old.isFailure
                }
            if(legacyFailed) Txt(tr("Прежний план не перенесён. Исходник не изменён.",
                "The previous plan was not migrated. Nothing has been changed."),14,Accent)
            pendingLegacy?.let { import ->
                Panel {
                    Txt(tr("Проверка переноса","Migration preview"),18,bold=true)
                    import.active?.let { p -> p.days.forEach { d -> PairLine(d.title,d.slots.size.toString()) } }
                    PairLine(tr("Блоков","Blocks"),import.blocks.size.toString())
                    PairLine(tr("Правил календаря","Calendar rules"),import.calendars.values.sumOf { it.sequence.baseVersions.size }.toString())
                    Primary(tr("Сохранить копию","Save migrated copy"),!busy) { save(import) { pendingLegacy=null } }
                    Pill(tr("Отмена","Cancel")) { pendingLegacy=null }
                }
            }
            WrapActions {
                if(workspace.ledgers.size<40) Pill(tr("Шаблоны","Templates")) { showTemplates=true }
                if(workspace.ledgers.size<40) Pill(tr("Новая программа","New program")) {
                    val id="program:"+uid()
                    editor=EditorDraft17(id,null,customName,listOf(
                        ProgramDayDraft17("day:"+uid(),newDayName,emptyList())))
                }
                workspace.active?.let { Pill(tr("Блоки и календарь","Blocks and calendar")) { showCalendar=true } }
            }
            workspace.ledgers.values.sortedBy { it.current.name }.forEach { ledger ->
                val p=ledger.current
                Panel {
                    Txt(p.name,18,bold=true)
                    PairLine(tr("Версия","Version"),p.revision.toString())
                    PairLine(tr("Дней","Days"),p.days.size.toString())
                    WrapActions {
                        Pill(tr("Редактировать","Edit")) { editor=p.editor17() }
                        Pill(tr("Версии","Versions")) { targetProgram=p.programId }
                        if(workspace.ledgers.size<40) Pill(tr("Копировать","Copy")) {
                            val id="program:"+uid()
                            editor=EditorDraft17(id,null,p.name.take(31)+copySuffix,
                                p.editor17().days.map { it.duplicate17() })
                        }
                        if(!busy && !activeWorkout && p.programId!=workspace.activeId)
                            Pill(tr("Сделать активной","Set active")) {
                                save(workspace.copy(activeId=p.programId),mirror=true)
                            }
                    }
                    if(p.programId==workspace.activeId) Txt(tr("Активная","Active"),13,Accent)
                }
            }
        }
        if(busy) Txt(tr("Сохраняется…","Saving…"),14,Muted)
        if(message!=null && message!=ProgramSaveStatus17.SAVED) Txt(
            if(message==ProgramSaveStatus17.STALE) tr("План уже изменился. Проверь заново.","The plan changed. Review again.")
            else tr("Не удалось сохранить. Подтверждения записи нет.","Could not save. The write was not confirmed."),14,Accent)
    }
    if(showTemplates) Sheet(tr("Шаблоны","Templates"),{ showTemplates=false }) {
        val english=LocalEnglish.current
        val hidden=book.hidden
        Txt(tr("Редактируемые примеры без заданной нагрузки.","Editable examples without prescribed weights."),14,Muted)
        ProgramTemplates17.all.forEach { t ->
            Pill(if(english)t.en else t.ru) {
                val id="program:"+uid()
                val byId=book.all.associateBy { it.id }
                val d=ProgramTemplates17.open(t.id,id,english,hidden) { byId[it]?.name }
                editor=EditorDraft17(id,null,if(english)t.en else t.ru,d.editableDays)
                showTemplates=false
            }
        }
    }
    editor?.let { d ->
        ProgramEditorSheet17(d,busy || (activeWorkout && d.programId==workspace.activeId),{ if(!busy) editor=null }) { accepted ->
            val prior=workspace.ledgers[d.programId]
            // Expected revision is from entering the editor, not from a concurrent shelf refresh.
            val ledger=if(prior==null && d.revision==null) ProgramLedger17(listOf(accepted))
            else prior?.append(d.revision ?: 0,accepted)
            if(ledger==null) { message=ProgramSaveStatus17.STALE; return@ProgramEditorSheet17 }
            val next=workspace.copy(ledgers=workspace.ledgers+(d.programId to ledger))
            save(next,mirror=!activeWorkout && d.programId==workspace.activeId) { editor=null }
        }
    }
    targetProgram?.let { id ->
        val ledger=workspace.ledgers[id]
        if(ledger!=null) Sheet(tr("Версии программы","Program versions"),{ targetProgram=null; previewRestore=null }) {
            Txt(ledger.current.name,20,bold=true)
            ledger.versions.asReversed().forEach { v ->
                Pill("#${v.revision} · ${v.name}",v.revision==ledger.current.revision) { previewRestore=v.revision }
            }
            previewRestore?.let { rev ->
                val previous=ledger.versions.find { it.revision==rev }
                val diff=ledger.previewRestore(rev)
                if(previous!=null && diff!=null) {
                    Txt(tr("Текущая #${ledger.current.revision} → выбранная #$rev",
                        "Current #${ledger.current.revision} → selected #$rev"),15,bold=true)
                    PairLine(tr("Дней добавится","Days added"),diff.addedDays.size.toString())
                    PairLine(tr("Дней уберётся","Days removed"),diff.removedDays.size.toString())
                    PairLine(tr("Дней изменится","Days changed"),diff.changedDays.size.toString())
                    previous.days.forEach { d-> PairLine(d.title,d.slots.size.toString()) }
                    Primary(tr("Восстановить как новую версию","Restore as a new version"),
                        !busy && rev!=ledger.current.revision && (!activeWorkout || workspace.activeId!=id)) {
                        val restored=ledger.restore(ledger.current.revision,rev)
                        if(restored!=null) save(workspace.copy(ledgers=workspace.ledgers+(id to restored)),mirror=workspace.activeId==id) {
                            previewRestore=null
                        }
                    }
                }
            }
        }
    }
    if(showCalendar) workspace.active?.let { active ->
        ProgramCalendarWorkshop17(workspace,active,today,activeWorkout,busy,{ showCalendar=false },busyDates) { draft ->
            save(draft)
        }
    }
}

@Composable
private fun ProgramEditorSheet17(initial:EditorDraft17,busy:Boolean,close:()->Unit,save:(ProgramSnapshot17)->Unit) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var selected by remember { mutableStateOf<String?>(null) }
    val book=LocalBook.current
    val newDayName=tr("Новый день","New day")
    fun saveDay(next:ProgramDayDraft17) { draft=draft.copy(days=draft.days.map { if(it.id==next.id) next else it }) }
    val chosen=draft.days.find { it.id==selected }
    Sheet(tr("Редактор программы","Program editor"),close) {
        Field(tr("Название","Name"),draft.name) { draft=draft.copy(name=it.take(40)) }
        draft.days.forEachIndexed { i,d ->
            Panel {
                Txt(d.title.ifBlank { tr("Без названия","Untitled") },16,bold=true)
                PairLine(tr("Движения","Movements"),d.slots.size.toString())
                WrapActions {
                    Pill(tr("Открыть","Open")) { selected=d.id }
                    if(i>0) Pill("↑") { draft=draft.copy(days=draft.days.moved(i,i-1)) }
                    if(i<draft.days.lastIndex) Pill("↓") { draft=draft.copy(days=draft.days.moved(i,i+1)) }
                    if(draft.days.size<31) Pill(tr("Копия","Duplicate")) {
                        draft=draft.copy(days=draft.days+d.duplicate17())
                    }
                    Pill(tr("Удалить из черновика","Remove from draft")) { draft=draft.copy(days=draft.days.filterNot { it.id==d.id }) }
                }
            }
        }
        if(draft.days.size<31) Pill(tr("Добавить день","Add day")) {
            val id="day:"+uid()
            draft=draft.copy(days=draft.days+ProgramDayDraft17(id,newDayName,emptyList()))
            selected=id
        }
        val plan=draft.complete17()
        val visible=plan?.days?.all { d->d.slots.all { p->book.visible().any { it.id==p.movementId } } }==true
        if(plan==null || !visible)
            Txt(tr("Введите названия и упражнения для всех дней. Исключённые движения нужно заменить.",
                "Name every day and add movements. Replace excluded or missing movements."),13,Muted)
        Primary(tr("Сохранить версию","Save version"),!busy && plan!=null && visible) { plan?.let(save) }
    }
    if(chosen!=null) ProgramDayEditor17(chosen,{ selected=null },::saveDay)
}

@Composable
internal fun ProgramDayEditor17(day:ProgramDayDraft17,close:()->Unit,save:(ProgramDayDraft17)->Unit) {
    val book=LocalBook.current
    var value by remember(day.id) { mutableStateOf(day) }
    var editing by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun slot(s:ProgramSlot17) { value=value.copy(slots=value.slots.map { if(it.id==s.id) s else it }) }
    Sheet(tr("День программы","Program day"),close) {
        Field(tr("Название дня","Day title"),value.title) { value=value.copy(title=it.take(40)) }
        value.slots.forEachIndexed { i,s ->
            Panel {
                Txt(book.all.find { it.id==s.movementId }?.label() ?: s.recordedName,16,bold=true,lines=Int.MAX_VALUE)
                PairLine(tr("Рабочих","Work sets"),s.steps.count { !it.goal.warm }.toString())
                WrapActions {
                    Pill(tr("Подходы","Sets")) { editing=s.id }
                    Pill(tr("Заменить","Replace")) { editing=s.id; picking=true; query="" }
                    if(i>0) Pill("↑") { value=value.copy(slots=value.slots.moved(i,i-1)) }
                    if(i<value.slots.lastIndex) Pill("↓") { value=value.copy(slots=value.slots.moved(i,i+1)) }
                    val link=s.linkId
                    if(link!=null) Pill(tr("Разъединить","Unlink")) {
                        value=value.copy(slots=value.slots.map { if(it.linkId==link) it.copy(linkId=null) else it })
                    }
                    if(link==null && i<value.slots.lastIndex && value.slots[i+1].linkId==null)
                        Pill(tr("Связать со следующим","Link with next")) {
                            val id="link:"+uid()
                            value=value.copy(slots=value.slots.mapIndexed { j,next -> if(j==i || j==i+1) next.copy(linkId=id) else next })
                        }
                    Pill(tr("Убрать","Remove")) {
                        val kept=value.slots.filterNot { it.id==s.id }
                        value=value.copy(slots=if(link==null || kept.count { it.linkId==link }>=2) kept
                            else kept.map { if(it.linkId==link) it.copy(linkId=null) else it })
                    }
                }
            }
        }
        if(value.slots.size<30) Pill(tr("Добавить движение","Add movement")) { editing=null; picking=true; query="" }
        val valid=runCatching { ProgramDay17(value.id,value.title.trim(),value.slots) }.isSuccess
        Primary(tr("Готово","Done"),valid) { save(value.copy(title=value.title.trim())); close() }
    }
    val current=value.slots.find { it.id==editing }
    if(picking) Sheet(tr("Упражнения","Movements"),{ picking=false; editing=null }) {
        Field(tr("Поиск","Search"),query) { query=it }
        val available=book.visible().filter { m -> m.matches(query) && value.slots.none { it.movementId==m.id && it.id!=editing } }
        if(available.size>25) Txt(tr("Уточните поиск","Narrow the search"),13,Muted)
        available.take(25).forEach { m ->
            Pill(m.label()) {
                if(current!=null) slot(current.replaceMovement(m.id,m.name))
                else {
                    val id="slot:"+uid()
                    value=value.copy(slots=value.slots+ProgramSlot17(id,m.id,m.name,
                        List(3) { ProgramStep17("step:"+uid(),SetGoal(10)) }))
                }
                picking=false; editing=null
            }
        }
    } else if(current!=null) ProgramStepsEditor17(current,{ editing=null }) { slot(it); editing=null }
}

private data class StepDraft17(val id:String,val reps:String,val kg:String,val warm:Boolean) {
    fun validated():ProgramStep17? {
        val n=reps.toIntOrNull()?.takeIf { it in 1..200 } ?: return null
        val load=if(kg.isBlank()) null else kg.num()?.takeIf { it in 0.0..2000.0 } ?: return null
        return ProgramStep17(id,SetGoal(n,load,warm))
    }
}

@Composable
private fun ProgramStepsEditor17(slot:ProgramSlot17,close:()->Unit,save:(ProgramSlot17)->Unit) {
    var rows by remember(slot.id) { mutableStateOf(slot.steps.map { StepDraft17(it.id,it.goal.reps.toString(),it.goal.kg?.inputText().orEmpty(),it.goal.warm) }) }
    Sheet(slot.recordedName,close) {
        rows.forEachIndexed { i,d ->
            key(d.id) {
                Panel {
                    Txt((i+1).toString()+" · "+if(d.warm) tr("Разминка","Warm-up") else tr("Рабочий","Work"),13,bold=true)
                    Field(tr("Повторы или секунды","Reps or seconds"),d.reps,number=true) { v ->
                        rows=rows.map { if(it.id==d.id) it.copy(reps=v) else it }
                    }
                    Field(tr("Вес, кг","Weight, kg"),d.kg,number=true) { v ->
                        rows=rows.map { if(it.id==d.id) it.copy(kg=v) else it }
                    }
                    WrapActions {
                        if(i>0 && rows[i-1].warm==d.warm) Pill("↑") { rows=rows.moved(i,i-1) }
                        if(i<rows.lastIndex && rows[i+1].warm==d.warm) Pill("↓") { rows=rows.moved(i,i+1) }
                        if(d.warm || rows.count { !it.warm }>1) Pill(tr("Убрать","Remove")) { rows=rows.filterNot { it.id==d.id } }
                    }
                }
            }
        }
        WrapActions {
            if(rows.count { it.warm }<8) Pill(tr("Разминка","Warm-up")) { rows=listOf(StepDraft17("step:"+uid(),"5","",true))+rows }
            if(rows.count { !it.warm }<20) Pill(tr("Рабочий подход","Work set")) { rows=rows+StepDraft17("step:"+uid(),"8","",false) }
        }
        val steps=rows.mapNotNull { it.validated() }
        Primary(tr("Готово","Done"),steps.size==rows.size) { save(slot.copy(steps=steps)) }
    }
}
