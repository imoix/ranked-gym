package dev.rankedgym

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** No database, permissions, Health Connect, widget or analytics dependency. */
@Composable internal fun AccessTools26(){
    AccessibilitySettings26()
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val haptics=LocalAccess26.current.haptics
    val motion=LocalReduced26.current
    val glass=LocalGlassEffects.current
    var preview by remember{mutableStateOf<String?>(null)}
    var authorised by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var result by remember{mutableStateOf<Boolean?>(null)}
    val save=rememberLauncherForActivityResult(CreateDocument("text/plain")){uri->
        val exact=authorised
        authorised=null
        if(uri!=null && exact!=null){
            busy=true
            scope.launch {
                try{
                    withContext(Dispatchers.IO){
                        requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{
                            it.write(exact.toByteArray(Charsets.UTF_8))
                        }
                    }
                    preview=null;result=true
                }catch(c:CancellationException){throw c}
                catch(_:Exception){result=false}
                finally{busy=false}
            }
        }
    }
    Panel {
        Primary(tr("Диагностика","Diagnostics")){
            result=null
            preview=diagnosticText26(DiagnosticFacts26(BuildConfig.VERSION_CODE,androidBand26(Build.VERSION.SDK_INT),
                if(glass)DiagnosticTheme26.GLASS_SURFACES else DiagnosticTheme26.SOLID_SURFACES,motion,haptics))
        }
        result?.let{
            Txt(if(it)tr("Диагностика сохранена.","Diagnostics saved.") else tr("Не удалось сохранить отчёт.","Could not save the report."),
                mod=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        }
    }
    val frozen=preview
    fun cancel(){if(!busy && authorised==null){preview=null;result=null}}
    if(frozen!=null)Sheet(tr("Точный текст диагностики","Exact diagnostic preview"),::cancel){
        Txt(tr("Только версия приложения, поколение Android и параметры интерфейса. Нет дневника, имени, данных устройства или журналов ошибок.",
            "Only app version, Android generation and display preferences. No diary, name, device details or error logs."),14,Muted,lines=Int.MAX_VALUE)
        Panel{Txt(frozen,14,lines=Int.MAX_VALUE)}
        if(result==false)Txt(tr("Запись не подтверждена. Проверь файл или попробуй ещё раз.",
            "The save did not complete. Check the file or try again."),mod=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        Primary(tr("Сохранить именно этот текст…","Save this exact text…"),!busy && authorised==null){
            if(authorised==null && !busy){
                authorised=frozen
                try{save.launch("ranked-gym-diagnostics.txt")}
                catch(_:Exception){authorised=null;result=false}
            }
        }
        Pill(tr("Отмена","Cancel")){cancel()}
    }
}