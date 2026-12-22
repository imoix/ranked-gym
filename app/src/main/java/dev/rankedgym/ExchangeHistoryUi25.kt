package dev.rankedgym

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.room.withTransaction
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class UndoStatus25 { RESTORED, RESTORED_LOG_FAILED, LOCKED, STALE, NO_CAPACITY, FAILED }

/** Lock out a concurrently started session. The preference store additionally checks its own
 * generation under its write gate. The plan commit and Room receipt are distinct stores. */
internal suspend fun performUndo25(c:Context,dao:ExchangeHistoryDao25,rowId:String):UndoStatus25=withContext(Dispatchers.IO) {
    val db=GymDb.get(c)
    val prefs=c.prefs()
    var committed=false
    try {
        db.withTransaction {
            if(db.journal().openCount()>0) return@withTransaction UndoStatus25.LOCKED
            val row=dao.byId(rowId) ?: return@withTransaction UndoStatus25.STALE
            val current=prefs.readProgramWorkspace17() ?: return@withTransaction UndoStatus25.STALE
            val ledger=row.priorId?.let { current.ledgers[it] }
            if(ledger!=null && (ledger.versions.size>=250 || ledger.current.revision==Long.MAX_VALUE)) return@withTransaction UndoStatus25.NO_CAPACITY
            val draft=programUndoDraft25(current,row,false) ?: return@withTransaction UndoStatus25.STALE
            val result=prefs.saveProgramWorkspace17(current.generation,draft,true,prefs.book())
            val saved=result.saved ?: return@withTransaction if(result.status==ProgramSaveStatus17.STALE) UndoStatus25.STALE else UndoStatus25.FAILED
            committed=true
            dao.append(undoReceipt25(current,saved))
            UndoStatus25.RESTORED
        }
    } catch(e:CancellationException) { throw e } catch(_:Exception) {
        if(committed) UndoStatus25.RESTORED_LOG_FAILED else UndoStatus25.FAILED
    }
}

internal data class ChangedLine25(val number:Int,val old:String?,val new:String?)
internal data class TextDifference25(val oldLines:Int,val newLines:Int,val changes:List<ChangedLine25>) {
    val line get()=changes.firstOrNull()?.number
    val before get()=changes.firstOrNull()?.old
    val after get()=changes.firstOrNull()?.new
}
internal fun textDifference25(before:String,after:String):TextDifference25 {
    val a=before.split('\n');val b=after.split('\n')
    val changes=buildList {
        for(i in 0 until maxOf(a.size,b.size)) {
            val old=a.getOrNull(i);val new=b.getOrNull(i)
            if(old!=new) add(ChangedLine25(i+1,old?.take(500),new?.take(500)))
        }
    }
    return TextDifference25(a.size,b.size,changes)
}
internal fun planCompareLines25(p:ProgramSnapshot17):List<String> = buildList {
    add(p.name)
    p.days.forEach { day ->
        add(day.title)
        day.slots.forEach { slot ->
            add("  "+slot.recordedName+" · "+slot.steps.joinToString(" / ") { (if(it.goal.warm) "↗ " else "")+it.goal.reps+(it.goal.kg?.let { kg -> " × "+kg+" kg" } ?: "") })
        }
    }
}

@Composable
fun ExchangeHistory25(dao:ExchangeHistoryDao25,activeWorkout:Boolean,onClose:()->Unit,onProgramChanged:()->Unit={}) {
    val c=LocalContext.current
    val en=LocalEnglish.current
    fun t(ru:String,eng:String)=if(en) eng else ru
    var status by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val rows by remember(dao) { dao.observe().catch { failed=true; emit(emptyList()) } }.collectAsState(initial=emptyList())
    var selected by remember { mutableStateOf<String?>(null) }
    var peer by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var undoConfirm by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var epoch by remember { mutableStateOf(0) }
    var workspace by remember { mutableStateOf<ProgramWorkspace17?>(null) }
    val entry=rows.firstOrNull { it.id==selected }
    val scope=rememberCoroutineScope()
    LaunchedEffect(entry?.id,epoch) {
        workspace=null
        if(entry?.resultId!=null) workspace=withContext(Dispatchers.IO) {
            try { c.prefs().readProgramWorkspace17() } catch(_:Exception) { null }
        }
    }
    fun label(action:String)=when(action) {
        "COPIED"->t("Скопировано","Copied")
        "FILE_SAVED"->t("Файл записан","File written")
        "CHOOSER_OPENED"->t("Открыт выбор приложения (отправка неизвестна)","Chooser opened (delivery unknown)")
        "SAVED_PREVIEW"->t("Локальная копия текста","Local text copy")
        "PLAN_APPLIED"->t("Программа применена","Program applied")
        "PLAN_REVERTED"->t("Предыдущая программа восстановлена","Previous program restored")
        else->t("Локальная запись","Local record")
    }
    fun launch(action:suspend ()->Unit) {
        if(busy)return
        busy=true
        scope.launch {
            try { action() } catch(e:CancellationException) {throw e} catch(_:Exception) {status=t("Не удалось выполнить действие.","Action failed.")}
            finally {busy=false}
        }
    }
    Sheet(t("История обмена","Exchange history"),{if(!busy)onClose()}) {
        Txt(t("Здесь хранятся последние 24 отметки. Удаление истории не удаляет тренировки, планы, файлы или чужие копии.",
            "The most recent 24 receipts are kept. Deleting history does not delete workouts, programs, files or external copies."),14)
        if(status.isNotBlank()) Txt(status,14)
        if(failed) Txt(t("История недоступна.","History is unavailable."))
        else if(rows.isEmpty()) Txt(t("Пока нет записей.","No receipts yet."))
        if(rows.isNotEmpty()) {
            Primary(t("Очистить историю…","Clear history…"),!busy){clearConfirm=true;deleteTarget=null;undoConfirm=null}
            if(clearConfirm) {
                Txt(t("Удалить все отметки, сохранённые тексты и ссылки для отката?","Delete all receipts, retained texts and undo links?"))
                Primary(t("Да, очистить историю","Yes, clear history"),!busy) {
                    launch { val n=dao.clear(); clearConfirm=false;selected=null;peer=null;status=t("Удалено записей: ","Deleted receipts: ")+n }
                }
                Pill(t("Отмена","Cancel")){clearConfirm=false}
            }
        }
        rows.forEach { r ->
            val stamp=remember(r.atMs){Instant.ofEpochMilli(r.atMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}
            Pill(stamp+" · "+label(r.action),selected==r.id) {
                if(!busy) { selected=if(selected==r.id)null else r.id;peer=null;deleteTarget=null;clearConfirm=false;undoConfirm=null }
            }
            if(r.id==selected) {
                Panel {
                    PairLine(t("Сценарий","Scenario"),r.scenario)
                    if(r.byteCount>0) PairLine(t("Размер","Size"),r.byteCount.toString()+" B")
                    val retained=r.retainedText
                    if(retained==null && r.byteCount>0) Txt(t("Текст не сохранялся.","No text was kept."),13)
                    if(retained!=null) {
                        androidx.compose.foundation.text.selection.SelectionContainer { androidx.compose.material3.Text(retained,color=White) }
                        val other=rows.filter { it.id!=r.id && it.retainedText!=null }
                        if(other.isNotEmpty()) Txt(t("Сравнить с сохранённым текстом:","Compare with a retained text:"))
                        other.forEachIndexed { i, x -> Pill("#"+(i+1)+" · "+x.scenario+" · "+Instant.ofEpochMilli(x.atMs).toString(),peer==x.id) {peer=if(peer==x.id)null else x.id} }
                        other.find { it.id==peer }?.retainedText?.let { old ->
                            val diff=remember(old,retained){textDifference25(old,retained)}
                            ShowDifference25(diff,en)
                        }
                    }
                    if(r.resultId!=null) {
                        val a=snapshotFor25(workspace,r.priorId,r.priorRevision)
                        val b=snapshotFor25(workspace,r.resultId,r.resultRevision)
                        if(a!=null && b!=null) {
                            PairLine(t("До","Before"),a.name+" · v"+a.revision)
                            PairLine(t("После","After"),b.name+" · v"+b.revision)
                            val diff=remember(a,b){textDifference25(planCompareLines25(a).joinToString("\n"),planCompareLines25(b).joinToString("\n"))}
                            ShowDifference25(diff,en)
                        } else if(r.priorId==null) Txt(t("Предыдущей программы нет.","No previous program."),13)
                        else Txt(t("Снимки для сравнения недоступны.","Comparison snapshots unavailable."),13)
                        if(r.action=="PLAN_APPLIED" && a!=null) {
                            val ok=workspace?.let { canUndo25(it,r,activeWorkout) } ?:false
                            if(!ok) Txt(if(activeWorkout)t("Сначала заверши тренировку.","Finish the active workout first.")
                                else t("Откат недоступен: программа изменилась или достигнут лимит версий.","Cannot undo: the program changed or the version limit was reached."),13)
                            Primary(t("Вернуть предыдущую программу…","Restore previous program…"),!busy && ok){undoConfirm=r.id;deleteTarget=null}
                            if(undoConfirm==r.id) {
                                Txt(t("Предыдущий план снова станет активным как новая версия. Импорт и прежние тренировки сохранятся.",
                                    "The previous plan becomes active as a new revision. The import and recorded workouts are kept."))
                                Primary(t("Подтвердить откат","Confirm restore"),!busy && ok) { launch {
                                    val result=performUndo25(c,dao,r.id)
                                    status=when(result) {
                                        UndoStatus25.RESTORED->t("Предыдущий план восстановлен новой версией.","Previous plan restored as a new revision.")
                                        UndoStatus25.RESTORED_LOG_FAILED->t("План восстановлен, отметка истории не записана.","Plan restored, but its receipt was not saved.")
                                        UndoStatus25.LOCKED->t("Тренировка уже началась. План не изменён.","A workout started. Plan not changed.")
                                        UndoStatus25.STALE->t("Исходное состояние изменилось. План не изменён.","State changed. Plan not changed.")
                                        UndoStatus25.NO_CAPACITY->t("Достигнут лимит версий. План не изменён.","Version limit reached. Plan not changed.")
                                        UndoStatus25.FAILED->t("Не удалось восстановить план.","Could not restore the plan.")
                                    }
                                    undoConfirm=null;epoch++
                                    if(result==UndoStatus25.RESTORED || result==UndoStatus25.RESTORED_LOG_FAILED) onProgramChanged()
                                } }
                                Pill(t("Отмена","Cancel")){undoConfirm=null}
                            }
                        }
                    }
                    Pill(t("Удалить отметку…","Delete receipt…")) {deleteTarget=r.id;clearConfirm=false;undoConfirm=null}
                    if(deleteTarget==r.id) {
                        Txt(t("Удалить эту отметку и её сохранённый текст или ссылку для отката?","Delete this receipt, including any retained text or undo link?"))
                        Primary(t("Да, удалить","Yes, delete"),!busy){ launch {
                            val n=dao.delete(r.id);status=if(n==1)t("Отметка удалена.","Receipt deleted.") else t("Отметка уже удалена.","Receipt was already deleted.")
                            selected=null;peer=null;deleteTarget=null
                        } }
                        Pill(t("Отмена","Cancel")){deleteTarget=null}
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowDifference25(d:TextDifference25,en:Boolean) {
    fun t(a:String,b:String)=if(en)b else a
    PairLine(t("Строк до / после","Lines before / after"),"${d.oldLines} / ${d.newLines}")
    var page by remember(d){mutableStateOf(0)}
    if(d.changes.isEmpty()) Txt(t("Текст совпадает.","Texts match."),13)
    else {
        PairLine(t("Строк с различиями","Differing lines"),d.changes.size.toString())
        Txt(t("Слева в паре старая строка (−), за ней новая (+). До 500 символов на строку.","Old line (−), then new (+). Up to 500 characters per line."),13)
        d.changes.drop(page*8).take(8).forEach { ch ->
            Txt(t("Строка ","Line ")+ch.number,13)
            Txt("− "+(ch.old?:t("(строки нет)","(no line)")),13,lines=50)
            Txt("+ "+(ch.new?:t("(строки нет)","(no line)")),13,lines=50)
        }
        if(page>0) Pill(t("Предыдущие различия","Previous differences")){page--}
        if((page+1)*8<d.changes.size) Pill(t("Следующие различия","Next differences")){page++}
    }
}