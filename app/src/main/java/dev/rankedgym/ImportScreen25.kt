package dev.rankedgym

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** onConfirm is the only effectful plan/recipe operation. The host rechecks expectedGeneration
 * on save, stores the plan and its exchange sidecar together, and never rewrites workout rows. */
@Composable
fun ExchangeImportScreen25(
    book:ExerciseBook,
    workspace:ProgramWorkspace17,
    expectedGeneration:Long?,
    onConfirm:suspend (PreparedImport25)->Boolean,
    onClose:()->Unit,
) {
    val ctx=LocalContext.current
    val en=LocalEnglish.current
    val readScope=rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var fromFile by remember { mutableStateOf(false) }
    var doc by remember(book,expectedGeneration,workspace.activeId) { mutableStateOf<Pair<ExchangeDoc25,Map<String,String>>?>(null) }

    var mapping by remember(doc) { mutableStateOf(mapOf<String,String>()) }
    var preview by remember(doc,book,expectedGeneration,workspace.activeId) { mutableStateOf<ImportPreview25?>(null) }
    var page by remember(preview) { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val changeInput={value:String,file:Boolean ->
        doc=null;mapping=emptyMap();preview=null;status=""
        text=value;fromFile=file
    }
    val invalid=tr("Файл не принят. Проверь версию, поля, диапазоны и ссылки в JSON. Ничего не изменено.",
        "Not accepted. Check the JSON version, fields, ranges and references. Nothing changed.")
    val tooLarge=tr("Не принято: нужно не более 256 000 байт корректного UTF-8.",
        "Not accepted: valid UTF-8 up to 256,000 bytes is required.")
    val notSaved=tr("Не сохранено. Закрой импорт и открой снова, чтобы получить актуальное состояние.",
        "Not saved. Close and reopen import to refresh local state.")
    val prepareFailed=tr("Такой результат нельзя сохранить. Проверь повторения упражнений, сопоставления и ограничения плана.",
        "This result cannot be saved. Check duplicate exercises, mappings and local plan limits.")
    val picker=rememberProtectedOpenDocument26("exchange") { uri:Uri? ->
        if(uri!=null && !working && !saving){
            changeInput("",false);working=true
            readScope.launch {
                try {
                    val raw=withContext(Dispatchers.IO){
                        require(uri.scheme=="content")
                        requireNotNull(ctx.contentResolver.openInputStream(uri)).use { readExchangeInput25(it) }
                    }
                    changeInput(raw,true)
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status=if(e is IllegalArgumentException || e is java.nio.charset.CharacterCodingException) tooLarge else invalid}
                finally {working=false}
            }
        }
    }
    Sheet(tr("Импорт программы или рецепта","Import a program or recipe"),{if(!saving)onClose()}) {
        if(preview==null){
            Txt(tr("Вставь JSON или выбери файл. До подтверждения ничего не сохранится.",
                "Paste JSON or select a file. Nothing is saved until you confirm."))
            if(!fromFile) OutlinedTextField(
                value=text,onValueChange={ value->
                    if(fitsExchangeInput25(value)) changeInput(value,false)
                    else {changeInput("",false);status=tooLarge}
                },modifier=Modifier.fillMaxWidth(),enabled=!working && !saving,minLines=3,maxLines=7,
                label={Text(tr("JSON v1 или v2","v1 or v2 JSON"))},
            ) else {
                Txt(tr("Файл прочитан: ${text.encodeToByteArray().size} байт.","File read: ${text.encodeToByteArray().size} bytes."))
                if(!working)Pill(tr("Ввести текст вместо файла","Paste text instead")){changeInput("",false)}
            }
            if(!working && !saving)Pill(tr("Выбрать файл…","Choose file…")){
                picker(arrayOf("application/json","text/plain","application/octet-stream"))
            }
            if(doc==null){
                Primary(tr("Проверить JSON","Validate JSON"),!working && text.isNotBlank()){
                    if(!working){
                        working=true;status=""
                        readScope.launch {
                            try {
                                val result=withContext(Dispatchers.Default) {
                                    require(fitsExchangeInput25(text))
                                    ExchangeCodec25.decode(text).let { it to unresolvedImports25(it,book) }
                                }
                                doc=result;mapping=emptyMap()
                            }catch(e:CancellationException){throw e}
                            catch(_:Exception){status=invalid}
                            finally {working=false}
                        }
                    }
                }
            }
            val decoded=doc
            if(decoded!=null){
                val parsed=decoded.first
                // Derived from the actual document; snapshot changes never retain prior mappings.
                val unknown=decoded.second
                val pending=unknown.keys.firstOrNull { it !in mapping }
                val catalog=remember(book){book.visible()}
                if(unknown.isNotEmpty()) {
                    Txt(tr("Сопоставлено: ${mapping.size} из ${unknown.size}.","Mapped: ${mapping.size} of ${unknown.size}."))
                    if(!working && mapping.isNotEmpty())Pill(tr("Сбросить сопоставления","Reset mappings")){mapping=emptyMap()}
                }
                if(pending!=null){
                    Txt(tr("Неизвестно: ${unknown[pending]} [$pending]. Выбери упражнение из местного каталога.",
                        "Unknown: ${unknown[pending]} [$pending]. Choose a movement from the local catalog."))
                    var search by remember(pending){mutableStateOf("")}
                    var offset by remember(pending,search){mutableIntStateOf(0)}
                    Field(tr("Найти по названию или ID","Find by name or ID"),search){search=it}
                    val hits=remember(pending,search,catalog){catalog.filter { book.matches(it,search) }}
                    WrapActions {
                        hits.drop(offset).take(8).forEach { move->
                            Pill((if(en) move.en else move.name)+" [${move.id}]"){mapping=mapping+(pending to move.id)}
                        }
                    }
                    WrapActions{
                        if(offset>0)Pill(tr("Назад","Previous")){offset=(offset-8).coerceAtLeast(0)}
                        if(offset+8<hits.size)Pill(tr("Ещё упражнения","More exercises")){offset+=8}
                    }
                    if(hits.isEmpty())Txt(tr("Ничего не найдено.","No matches."))
                } else {
                    Primary(tr("Показать изменения","Preview changes"),!working){
                        if(!working){
                            val chosen=mapping.toMap();working=true;status=""
                            readScope.launch {
                                try {preview=withContext(Dispatchers.Default){
                                    prepareExchangeImport25(parsed,book,chosen,workspace,expectedGeneration)
                                }}catch(e:CancellationException){throw e}
                                catch(_:Exception){status=prepareFailed}
                                finally {working=false}
                            }
                        }
                    }
                }
            }
        } else {
            val inspected=preview!!
            Txt(tr("Что изменится","What will change"),20,bold=true)
            if(inspected.action is PreparedImport25.Program){
                Txt(tr("Новая копия станет активной. Ниже различия с прежним планом: + добавлено, − больше не в активном плане, ↔ заменено. Старые версии и завершённые тренировки не удаляются. Недели импортируются как шаблон без даты запуска.",
                    "A new copy will become active. Compared with the previous plan: + added, − no longer active, ↔ replaced. Previous programs and completed workouts are kept. Weeks are imported as a template without a start date."))
            }else Txt(tr("Добавится новый рецепт. Удалений и замен нет; дневник питания не меняется. Знак ? означает, что значение не указано.",
                "A new recipe will be added. No deletions or replacements; your food diary stays unchanged. A ? means the value was not provided."))
            val rows=inspected.changes
            val visible=12
            rows.drop(page*visible).take(visible).forEach { row->Txt("${row.op} "+if(en)row.en else row.ru,lines=40) }
            if(rows.size>visible) {
                Txt(tr("Страница","Page")+" ${page+1} / ${(rows.size+visible-1)/visible}")
                if(!saving)WrapActions{
                    if(page>0)Pill(tr("Назад","Previous")){page--}
                    if((page+1)*visible<rows.size)Pill(tr("Дальше","Next")){page++}
                }
            }
            Primary(tr("Подтвердить импорт","Confirm import"),!saving) {
                if(!saving){
                    saving=true;status=""
                    readScope.launch {
                        try {
                            if(onConfirm(inspected.action)) onClose()
                            else {preview=null;doc=null;status=notSaved}
                        }catch(e:CancellationException){throw e}
                        catch(_:Exception){preview=null;doc=null;status=notSaved}
                        finally {saving=false}
                    }
                }
            }
            if(!saving)Pill(tr("Изменить ввод","Edit input")){preview=null;status=""}
        }
        if(working || saving)Txt(tr("Подожди…","Working…"))
        if(status.isNotBlank())Txt(status)
        if(!saving)Pill(tr("Отменить импорт","Cancel import")){onClose()}
    }
}
