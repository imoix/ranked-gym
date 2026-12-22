package dev.rankedgym

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class FileOutcome25 { CANCELLED, EXPIRED, WRITTEN }
internal fun writePicked25(target:Boolean,pending:String?,open:()->OutputStream?):FileOutcome25 {
    if(!target) return FileOutcome25.CANCELLED
    if(pending==null) return FileOutcome25.EXPIRED
    val bytes=pending.toByteArray(Charsets.UTF_8)
    require(bytes.size in 1..MAX_EXPORT_BYTES25)
    val stream=open() ?: throw IOException("Cannot open selected destination")
    stream.use { it.write(bytes); it.flush() }
    return FileOutcome25.WRITTEN
}

@Composable
fun ExchangePreview25(category:String,text:String,dao:ExchangeHistoryDao25,onClose:()->Unit) {
    val c=LocalContext.current
    val en=LocalEnglish.current
    fun t(ru:String,eng:String)=if(en) eng else ru
    val scope=rememberCoroutineScope()
    val bytes=remember(text) { text.toByteArray(Charsets.UTF_8).size }
    var status by remember(category,text) { mutableStateOf("") }
    var retain by remember(category,text) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // Never rememberSaveable: a pending prompt must disappear on process/configuration loss.
    var pending by remember { mutableStateOf<Pair<String,String>?>(null) }

    suspend fun log(which:Transfer25,scenario:String,exact:String,keep:Boolean=false):String {
        return try {
            withContext(Dispatchers.IO) { dao.append(previewReceipt25(scenario,exact,which,keep)) }
            if(keep) t(" Полный текст сохранён в истории."," Full text saved in history.")
            else t(" В истории только отметка, без текста."," History contains a receipt, not the text.")
        } catch(e:CancellationException) { throw e } catch(_:Exception) {
            t(" Отметку в историю записать не удалось."," Could not save the history receipt.")
        }
    }

    val choose=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val frozen=pending
        pending=null
        scope.launch {
            busy=true
            try {
                val result=withContext(Dispatchers.IO) {
                    writePicked25(uri!=null,frozen?.second) { c.contentResolver.openOutputStream(requireNotNull(uri),"wt") }
                }
                status=when(result) {
                    FileOutcome25.CANCELLED -> t("Отменено. Приложение ничего не записало.","Cancelled. The app wrote nothing.")
                    FileOutcome25.EXPIRED -> t("Предпросмотр закрыт. Текст не записан.","Preview expired. No text was written.")
                    FileOutcome25.WRITTEN -> t("Текст записан в выбранный файл.","Text written to the selected file.")+
                        log(Transfer25.FILE_SAVED,requireNotNull(frozen).first,frozen.second)
                }
            } catch(e:CancellationException) { throw e } catch(_:Exception) {
                status=t("Не удалось закончить запись. Проверь выбранный файл.","Write did not finish. Check the selected file.")
            } finally { busy=false }
        }
    }
    Sheet(t("Предпросмотр обмена","Exchange preview"),{if(!busy && pending==null) onClose()}) {
        Txt(t("Ничего ещё не отправлено. Проверь весь текст перед действием.","Nothing has been sent. Review the entire text before acting."),14)
        PairLine(t("Размер UTF-8","UTF-8 size"),"$bytes B")
        SelectionContainer { androidx.compose.material3.Text(text,color=White) }
        val ready=!busy && pending==null && bytes in 1..MAX_EXPORT_BYTES25
        Primary(t("Скопировать","Copy"), ready && bytes<=TRANSFER_BYTES25) {
            busy=true
            scope.launch {
                try {
                    val cp=c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clip=ClipData.newPlainText("Ranked Gym",text)
                    clip.description.extras=PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true) }
                    cp.setPrimaryClip(clip)
                    status=t("Скопировано в системный буфер.","Copied to the system clipboard.")+log(Transfer25.COPIED,category,text)
                } catch(e:CancellationException) { throw e } catch(_:Exception) { status=t("Не удалось скопировать.","Could not copy.") }
                finally { busy=false }
            }
        }
        Primary(t("Сохранить файл…","Save file…"),ready) {
            pending=category to text
            try { choose.launch("ranked-gym-prompt.txt") } catch(_:Exception) {
                pending=null; status=t("Не удалось открыть выбор файла.","Could not open the file picker.")
            }
        }
        Primary(t("Поделиться…","Share…"),ready && bytes<=TRANSFER_BYTES25) {
            busy=true
            scope.launch {
                try {
                    c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT,text),t("Куда передать текст?","Share text with…")))
                    status=t("Открыт выбор приложения. Факт отправки неизвестен.","App chooser opened. Delivery is not known.")+
                        log(Transfer25.CHOOSER_OPENED,category,text)
                } catch(e:CancellationException) { throw e } catch(_:Exception) {
                    status=t("Не удалось открыть выбор приложения.","Could not open the chooser.")
                } finally { busy=false }
            }
        }
        if(bytes>TRANSFER_BYTES25) Txt(t("Для большого текста доступен только файл.","Use a file for larger texts."),13)
        if(bytes<=RETAIN_BYTES25) {
            Txt(t("Копирование, файл и обмен не сохраняют текст в истории. Для сравнения версий можно отдельно оставить локальную копию, включая все выбранные поля.",
                "Copy, file and share do not keep text in history. To compare versions, you can separately keep an on-device copy including all selected fields."),13)
            Pill(t("Разрешаю хранить этот текст","Allow storing this text"),retain){ if(!busy) retain=!retain }
            Primary(t("Сохранить текст в истории","Keep text in history"),ready && retain) {
                busy=true
                scope.launch {
                    try { status=log(Transfer25.SAVED_PREVIEW,category,text,true).trim(); retain=false } finally { busy=false }
                }
            }
        }
        if(status.isNotEmpty()) Txt(status,14)
    }
}
