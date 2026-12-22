package dev.rankedgym

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val LocalAppLock26=staticCompositionLocalOf<AppLockHost26?>{null}

/** App (including all dialogs, screen readers, file previews and queued route effects) is
 * absent from composition while locked. Save only the app's existing ordinary navigation state. */
@Composable
fun AppLockGate26(host:AppLockHost26,content:@Composable ()->Unit){
    val ctx=LocalContext.current
    val holder=rememberSaveableStateHolder()
    CompositionLocalProvider(LocalAppLock26 provides host) {
        if(host.locked) {
            val en=remember(ctx){runCatching { ctx.prefs().getBoolean("en",false) }.getOrDefault(false)}
            CompositionLocalProvider(LocalEnglish provides en,LocalGlassEffects provides false) {
                MaterialTheme(colorScheme=darkColorScheme(primary=Accent,background=Ink,surface=CardBg)){
                    Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding().imePadding()){
                        LockedScreen26(host)
                    }
                }
            }
        }else holder.SaveableStateProvider("rankedgym-unlocked"){content()}
    }
}

/** Activity-owned picker registry accepts callbacks while an external provider is visible,
 * but only an unlocked (recomposed) consumer may retrieve the selected URI. */
@Composable
fun rememberProtectedOpenDocument26(route:String,onResult:(Uri?)->Unit):(Array<String>)->Unit {
    val host=LocalAppLock26.current
    val current by rememberUpdatedState(onResult)
    if(host==null){
        val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ current(it) }
        return remember(launcher){ { types->launcher.launch(types) } }
    }
    val pending=host.pendingDocuments[route]
    LaunchedEffect(host,route,pending,host.foreground,host.locked) {
        if(pending!=null && host.foreground && !host.locked)
            host.takeDocument26(route,pending)?.let { current(it.uri) }
    }
    return remember(host,route){ { types->host.openDocument26(route,types) } }
}

@Composable
fun rememberProtectedCreateArchive26(onResult:(Uri?)->Unit):(String)->Unit {
    val host=LocalAppLock26.current
    val current by rememberUpdatedState(onResult)
    if(host==null){
        val launcher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){current(it)}
        return remember(launcher){{ name->launcher.launch(name) }}
    }
    val route="backup-create"
    val pending=host.pendingDocuments[route]
    LaunchedEffect(host,pending,host.foreground,host.locked) {
        if(pending!=null && host.foreground && !host.locked)
            host.takeDocument26(route,pending)?.let { current(it.uri) }
    }
    return remember(host){{ name->host.createArchive26(name) }}
}

@Composable
fun rememberProtectedArchiveFolder26(onResult:(Uri?)->Unit):()->Unit {
    val host=LocalAppLock26.current
    val current by rememberUpdatedState(onResult)
    if(host==null){
        val launcher=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){current(it)}
        return remember(launcher){{launcher.launch(null)}}
    }
    val route="backup-tree"
    val pending=host.pendingDocuments[route]
    LaunchedEffect(host,pending,host.foreground,host.locked) {
        if(pending!=null && host.foreground && !host.locked)
            host.takeDocument26(route,pending)?.let { current(it.uri) }
    }
    return remember(host){{host.chooseArchiveFolder26()}}
}

@Composable
private fun PinField26(label:String,pin:String,enabled:Boolean,onChange:(String)->Unit) {
    OutlinedTextField(pin,{ if(it.length<=MAX_PIN26 && it.all { c->c in '0'..'9' })onChange(it) },
        modifier=Modifier.fillMaxWidth(),singleLine=true,enabled=enabled,label={ Text(label) },
        visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(
            keyboardType=KeyboardType.NumberPassword,autoCorrectEnabled=false))
}

@Composable
private fun RetryTime26(host:AppLockHost26):Long {
    val wait=host.waitMs
    var left by remember(wait,host.retryEpoch){mutableLongStateOf(wait)}
    LaunchedEffect(wait,host.retryEpoch){
        val end=android.os.SystemClock.elapsedRealtime()+wait
        while(left>0){
            delay(minOf(1000L,left))
            left=(end-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }
    }
    return left
}

@Composable
private fun CheckMessage26(value:AppLockCheck26?):String?=when(value){
    AppLockCheck26.WRONG -> tr("PIN не подошёл.","Incorrect PIN.")
    AppLockCheck26.WAIT -> tr("Слишком много попыток. Подожди перед повтором.","Too many attempts. Wait before retrying.")
    AppLockCheck26.ERROR -> tr("Не удалось выполнить защищённую операцию.","Could not complete the protected operation.")
    else -> null
}

@Composable
private fun LockedScreen26(host:AppLockHost26) {
    BackHandler { host.back26() }
    val scope=rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<AppLockCheck26?>(null) }
    var checking by remember { mutableStateOf(false) }
    val left=RetryTime26(host)
    val busy=checking || host.authenticating
    val title=tr("Разблокировать Ranked-gym","Unlock Ranked-gym")
    val usePin=tr("Использовать PIN","Use PIN")
    Page(title){
        if(host.options.damaged){
            Txt(tr("Не удалось прочитать защиту на этом устройстве. Дневник закрыт; данные не удалены.",
                "This device’s protection settings could not be read. Your diary stays locked; nothing was deleted."))
        }else{
            Txt(tr("Дневник закрыт, пока приложение не разблокировано.","Your diary stays private until you unlock the app."))
            PinField26(tr("PIN приложения","App PIN"),pin,!busy && left==0L){pin=it;result=null;host.clearMessage26()}
            Primary(tr("Разблокировать","Unlock"),!busy && left==0L && validAppPin26(pin)){
                if(!busy && validAppPin26(pin)){
                    val submitted=pin;pin="";checking=true;host.clearMessage26()
                    scope.launch { try { result=host.checkPin26(submitted) }finally {checking=false} }
                }
            }
            if(host.options.biometrics && !busy)Pill(tr("Системная биометрия","System biometrics")){
                pin="";result=null;host.verifyBiometric26(title,usePin)
            }
            CheckMessage26(result)?.let { Txt(it) }
            if(left>0L)Txt(tr("Повтори через ${(left+999)/1000} сек.","Try again in ${(left+999)/1000} sec."))
            when(host.biometricStatus){
                AppLockHost26.BiometricStatus.CANCELLED->Txt(tr("Биометрия отменена. Приложение закрыто.","Biometrics cancelled. The app remains locked."))
                AppLockHost26.BiometricStatus.USE_PIN->Txt(tr("Биометрия недоступна. Войди по PIN и проверь настройки биометрии в приложении.",
                    "Biometrics are unavailable. Unlock with your PIN, then review biometrics in app settings."))
                null->Unit
            }
        }
        if(!checking)Pill(tr("Выйти","Leave")){host.back26()}
    }
}

@Composable
fun AppLockSettings26() {
    val host=LocalAppLock26.current ?: return
    val state=host.options
    val scope=rememberCoroutineScope()
    var operation by remember { mutableStateOf<AppLockChange26?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<AppLockCheck26?>(null) }
    val schedule=(operation)
    val left=RetryTime26(host)
    Panel {
        Txt(tr("Блокировка приложения","App lock"),20,bold=true)
        Txt(tr("PIN привязан к этому устройству и не входит в резервную копию. После выхода из приложения или перезапуска потребуется разблокировка.",
            "The PIN stays on this device and is not backed up. Leaving or restarting the app requires unlocking."))
        if(!state.pin) {
            Primary(tr("Настроить PIN","Set app PIN"),!busy){message=null;operation=AppLockChange26.SET_PIN}
        }else{
            WrapActions {
                if(!busy) {
                    Pill(tr("Изменить PIN","Change PIN")){message=null;operation=AppLockChange26.SET_PIN}
                    Pill(tr("Отключить PIN","Turn off PIN")){message=null;operation=AppLockChange26.REMOVE_PIN}
                    if(host.biometricsAvailable26())Pill(if(state.biometrics)tr("Переподключить биометрию","Set up biometrics again")
                        else tr("Включить биометрию","Turn on biometrics")){message=null;operation=AppLockChange26.ENABLE_BIO}
                    if(state.biometrics)Pill(tr("Отключить биометрию","Turn off biometrics")){message=null;operation=AppLockChange26.DISABLE_BIO}
                }
            }
            Txt(if(state.biometrics)tr("Системная биометрия включена. PIN остаётся запасным способом входа.",
                "System biometrics are on. Your app PIN remains available as a fallback.")
            else tr("Системная биометрия выключена. Для неё нужен PIN и подходящая биометрия на устройстве.",
                "System biometrics are off. Setup needs an app PIN and supported device biometrics."))
        }
        if(!busy)Pill(tr("Скрывать окно в недавних","Hide window in Recents"),state.hideRecents){
            if(!busy) {
                busy=true;message=null
                scope.launch { try {
                    message=if(host.changeRecents26(!state.hideRecents))null else AppLockCheck26.ERROR
                } finally {busy=false} }
            }
        }
        Txt(tr("Эта настройка не скрывает виджеты и уведомления Android. Если нужен приватный экран вне приложения, убери виджеты и проверь настройки уведомлений.",
            "This does not hide Android widgets or notifications. For privacy outside the app, remove widgets and review notification settings."),13,Muted)
        if(operation==null)CheckMessage26(message)?.let{Txt(it)}
    }

    if(schedule!=null) {
        var old by remember(schedule){mutableStateOf("")}
        var pin by remember(schedule){mutableStateOf("")}
        var again by remember(schedule){mutableStateOf("")}
        val set=schedule==AppLockChange26.SET_PIN
        val title=when(schedule){
            AppLockChange26.SET_PIN->if(state.pin)tr("Изменить PIN","Change PIN")else tr("Настроить PIN","Set app PIN")
            AppLockChange26.REMOVE_PIN->tr("Отключить PIN и биометрию","Turn off PIN and biometrics")
            AppLockChange26.ENABLE_BIO->tr("Настроить системную биометрию","Set up system biometrics")
            AppLockChange26.DISABLE_BIO->tr("Отключить биометрию","Turn off biometrics")
        }
        Sheet(title,{if(!busy){operation=null;message=null}}){
            if(state.pin)PinField26(tr("Текущий PIN","Current PIN"),old,!busy){old=it;message=null}
            if(set){
                Txt(tr("От 6 до 12 цифр. Сохрани PIN: приложение не может восстановить его.",
                    "Use 6 to 12 digits. Keep your PIN safe; the app cannot recover it."))
                PinField26(tr("Новый PIN","New PIN"),pin,!busy){pin=it;message=null}
                PinField26(tr("Повтори новый PIN","Repeat new PIN"),again,!busy){again=it;message=null}
                if(again.isNotEmpty() && pin!=again)Txt(tr("PIN не совпадают.","PINs do not match."))
            }
            val ready=!busy && left==0L && (!state.pin || validAppPin26(old)) && (!set || validAppPin26(pin) && pin==again)
            Primary(tr("Подтвердить","Confirm"),ready){
                if(ready){
                    val previous=old;val next=pin;old="";pin="";again="";busy=true;message=null
                    scope.launch {try {
                        val outcome=host.update26(schedule,previous,next)
                        if(outcome==AppLockCheck26.OK)operation=null else message=outcome
                    }finally {busy=false}}
                }
            }
            if(left>0L)Txt(tr("Повтори через ${(left+999)/1000} сек.","Try again in ${(left+999)/1000} sec."))
            CheckMessage26(message)?.let { Txt(it) }
            if(!busy)Pill(tr("Отмена","Cancel")){operation=null;message=null}
        }
    }
}
