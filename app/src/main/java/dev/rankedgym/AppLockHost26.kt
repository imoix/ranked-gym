package dev.rankedgym

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AppLockHost26(private val activity:ComponentActivity) {
    private val storage=AppLockStorage26(activity)
    var options by mutableStateOf(storage.options())
        private set
    private val session=AppLockSession26(options.pin)
    var locked by mutableStateOf(session.locked)
        private set
    var waitMs by mutableStateOf(if(options.pin)storage.waitFor() else 0L)
        private set
    var retryEpoch by mutableIntStateOf(0)
        private set
    var authenticating by mutableStateOf(false)
        private set
    var biometricStatus by mutableStateOf<BiometricStatus?>(null)
        private set
    private var biometric:CancellationSignal?=null

    private var active=false
    private var paused=true
    internal var foreground by mutableStateOf(false)
        private set

    enum class BiometricStatus { CANCELLED, USE_PIN }

    internal class Document26(val uri:Uri?)
    internal val pendingDocuments=mutableStateMapOf<String,Document26>()
    private val documentLaunchers=setOf("backup","exchange").associateWith { route->
        activity.activityResultRegistry.register(
            "rankedgym-protected-open-$route",activity,ActivityResultContracts.OpenDocument(),
        ){ uri->pendingDocuments[route]=Document26(uri) }
    }

    private val archiveCreate=activity.activityResultRegistry.register(
        "rankedgym-protected-create-archive",activity,ActivityResultContracts.CreateDocument("application/octet-stream"),
    ){ uri->pendingDocuments["backup-create"]=Document26(uri) }

    private val archiveTree=activity.activityResultRegistry.register(
        "rankedgym-protected-auto-archive-folder",activity,ActivityResultContracts.OpenDocumentTree(),
    ){ uri->pendingDocuments["backup-tree"]=Document26(uri) }

    internal fun chooseArchiveFolder26() {
        if(active && !locked && !paused) archiveTree.launch(null)
    }

    internal fun createArchive26(name:String) {
        if(active && !locked && !paused) archiveCreate.launch(name)
    }

    internal fun openDocument26(route:String,mimeTypes:Array<String>) {
        if(active && !locked && !paused) requireNotNull(documentLaunchers[route]).launch(mimeTypes)
    }

    internal fun takeDocument26(route:String,pending:Document26):Document26? =
        if(active && !locked && pendingDocuments[route]===pending) pendingDocuments.remove(route) else null

    init { protectWindow() }

    private fun protectWindow(){
        val secure=locked || (paused && (options.pin || options.hideRecents))
        if(secure)activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        activity.setRecentsScreenshotEnabled(!options.hideRecents && !locked)
    }

    fun start26() {
        active=true
        options=storage.options()
        session.start(options.pin);locked=session.locked
        if(locked){waitMs=storage.waitFor();retryEpoch++}
        protectWindow()
        foreground=true
    }

    fun resume26() { paused=false;protectWindow() }
    fun pause26() { paused=true;protectWindow() }

    fun stop26() {
        foreground=false;active=false;paused=true
        session.stop();locked=session.locked
        protectWindow()
        val prompt=biometric
        biometric=null;authenticating=false;biometricStatus=null
        prompt?.cancel()
    }

    fun back26() {
        if(!activity.moveTaskToBack(true))activity.finish()
    }

    fun clearMessage26(){biometricStatus=null}

    internal suspend fun checkPin26(pin:String):AppLockCheck26 {
        val ticket=session.ticket() ?: return AppLockCheck26.ERROR
        val result=withContext(Dispatchers.IO){storage.unlock(pin) to storage.waitFor()}
        if(ticket!=session.ticket())return AppLockCheck26.ERROR
        waitMs=result.second;retryEpoch++
        if(result.first==AppLockCheck26.OK && session.accept(ticket)){
            locked=false;biometricStatus=null;protectWindow()
        }
        return result.first
    }

    internal suspend fun update26(action:AppLockChange26,oldPin:String,newPin:String):AppLockCheck26 {
        if(!active || locked || (action==AppLockChange26.ENABLE_BIO && !biometricsAvailable26()))return AppLockCheck26.ERROR
        val result=withContext(Dispatchers.IO){
            val outcome=storage.change(action,oldPin,newPin)
            Triple(outcome,storage.options(),storage.waitFor())
        }
        options=result.second;waitMs=result.third;retryEpoch++
        observeSettings()
        return result.first
    }

    internal suspend fun changeRecents26(value:Boolean):Boolean {
        if(!active || locked)return false
        val result=withContext(Dispatchers.IO){storage.setHide(value) to storage.options()}
        options=result.second;observeSettings()
        return result.first
    }

    private fun observeSettings() {
        session.setOptIn(options.pin)
        if(options.damaged){session.stop();session.start(true)}
        locked=session.locked
        protectWindow()
    }

    fun biometricsAvailable26():Boolean=runCatching {
        activity.getSystemService(BiometricManager::class.java)
            ?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)==BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    fun verifyBiometric26(title:String,negative:String) {
        val ticket=session.ticket() ?: return
        if(authenticating || !options.biometrics)return
        biometricStatus=null
        val cipher=runCatching { if(biometricsAvailable26())storage.biometricCipher() else null }.getOrNull()
        if(cipher==null){biometricStatus=BiometricStatus.USE_PIN;return}
        val cancellation=CancellationSignal()
        biometric=cancellation;authenticating=true
        fun done(status:BiometricStatus?){
            if(biometric!==cancellation)return
            biometric=null;authenticating=false;biometricStatus=status
        }
        try {
            BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButton(negative,activity.mainExecutor){ _,_->
                    done(BiometricStatus.CANCELLED);cancellation.cancel()
                }.build().authenticate(BiometricPrompt.CryptoObject(cipher),cancellation,activity.mainExecutor,
                    object:BiometricPrompt.AuthenticationCallback(){
                        override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){
                            if(biometric!==cancellation || session.ticket()!=ticket)return
                            val authorized=runCatching {
                                // Android Keystore checks the operation-bound biometric token.
                                // A success callback alone is not proof for this local gate.
                                val approved=requireNotNull(result.cryptoObject?.cipher)
                                approved.doFinal(byteArrayOf(0x26)).isNotEmpty()
                            }.getOrDefault(false)
                            if(authorized && session.accept(ticket)){
                                done(null);locked=false;protectWindow()
                            }else done(BiometricStatus.USE_PIN)
                        }
                        override fun onAuthenticationError(errorCode:Int,errString:CharSequence){
                            done(if(errorCode==BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                                errorCode==BiometricPrompt.BIOMETRIC_ERROR_CANCELED) BiometricStatus.CANCELLED
                            else BiometricStatus.USE_PIN)
                        }
                    })
        }catch(_:Exception){done(BiometricStatus.USE_PIN)}
    }
}
