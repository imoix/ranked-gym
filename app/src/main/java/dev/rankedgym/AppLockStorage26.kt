package dev.rankedgym

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class AppLockOptions26(val pin:Boolean=false,val biometrics:Boolean=false,val hideRecents:Boolean=false,val damaged:Boolean=false)
internal enum class AppLockChange26 { SET_PIN, REMOVE_PIN, ENABLE_BIO, DISABLE_BIO }
internal enum class AppLockCheck26 { OK, WRONG, WAIT, ERROR }

private const val PIN_ALIAS26="rg-app-lock-pin-v1"
private const val BIO_ALIAS26="rg-app-lock-biometric-v1"
private const val KEYSTORE26="AndroidKeyStore"
private const val SALT_SIZE26=24
private const val TAG_SIZE26=32
private const val RECORD_LIMIT26=128
private val lockIo26=Any()

internal class AppLockStorage26(context:Context) {
    private val app=context.applicationContext
    private val base=File(app.noBackupFilesDir,"app-protection-v1")
    private val file=AtomicFile(base)
    private data class Verifier(val salt:ByteArray,val tag:ByteArray)
    private data class Device(
        val verifier:Verifier?=null,val bio:Boolean=false,val hide:Boolean=false,val retry:PinRetry26=PinRetry26.empty,
    ) { fun options()=AppLockOptions26(verifier!=null,bio,hide) }

    private fun read():Device {
        val raw=try {file.openRead().use { stream->
            val bytes=ByteArray(RECORD_LIMIT26+1)
            val size=stream.readNBytes(bytes,0,bytes.size)
            require(size in 1..RECORD_LIMIT26)
            bytes.copyOf(size)
        }}catch(e:FileNotFoundException){
            if(base.exists() || File(base.path+".bak").exists() || File(base.path+".new").exists())throw e
            return Device()
        }
        return DataInputStream(ByteArrayInputStream(raw)).use {
            require(it.readInt()==1)
            val active=it.readBoolean()
            val bio=it.readBoolean();val hide=it.readBoolean()
            val retry=PinRetry26(it.readInt(),it.readInt(),it.readLong(),it.readLong())
            require(retry.failures in 0..1000 && retry.wallEnd>=0L && retry.elapsedEnd>=0L)
            require(active || (!bio && retry.failures==0))
            val record=if(active){
                val salt=ByteArray(SALT_SIZE26);val tag=ByteArray(TAG_SIZE26)
                it.readFully(salt);it.readFully(tag);Verifier(salt,tag)
            }else null
            require(it.read()==-1)
            Device(record,bio,hide,retry)
        }
    }

    private fun write(device:Device) {
        val bytes=ByteArrayOutputStream().also { sink->
            DataOutputStream(sink).use {
                it.writeInt(1);it.writeBoolean(device.verifier!=null)
                it.writeBoolean(device.bio);it.writeBoolean(device.hide)
                with(device.retry){it.writeInt(failures);it.writeInt(boot);it.writeLong(wallEnd);it.writeLong(elapsedEnd)}
                device.verifier?.let { v->it.write(v.salt);it.write(v.tag) }
            }
        }.toByteArray()
        val output=file.startWrite()
        try {output.write(bytes)}catch(e:Exception){file.failWrite(output);throw e}
        file.finishWrite(output)
        require(file.openRead().use { MessageDigest.isEqual(it.readNBytes(RECORD_LIMIT26+1),bytes) })
    }

    fun options():AppLockOptions26=synchronized(lockIo26){
        runCatching { read().options() }.getOrElse { AppLockOptions26(pin=true,hideRecents=true,damaged=true) }
    }
    private fun boot()=runCatching { Settings.Global.getInt(app.contentResolver,Settings.Global.BOOT_COUNT,-1) }.getOrDefault(-1)
    private fun remaining(retry:PinRetry26)=retry.remaining(boot(),System.currentTimeMillis(),SystemClock.elapsedRealtime())
    fun waitFor():Long=synchronized(lockIo26){runCatching { remaining(read().retry) }.getOrDefault(0L)}

    fun setHide(enabled:Boolean):Boolean = synchronized(lockIo26) {
        runCatching { write(read().copy(hide=enabled)) }.isSuccess
    }

    private fun keystore()=KeyStore.getInstance(KEYSTORE26).apply { load(null) }
    private fun pinKey(create:Boolean):SecretKey {
        val stored=keystore().getKey(PIN_ALIAS26,null)
        if(stored!=null)return stored as SecretKey
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,KEYSTORE26).run {
            init(KeyGenParameterSpec.Builder(PIN_ALIAS26,KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256).setKeySize(256).build())
            generateKey()
        }
    }

    /** Established PBKDF2 plus a non-exportable, per-installation Android Keystore MAC key.
     * The private device file never holds a raw PIN, portable verifier or key. */
    private fun proof(pin:String,salt:ByteArray,key:SecretKey):ByteArray {
        val password=pin.toCharArray()
        val spec=PBEKeySpec(password,salt,600_000,TAG_SIZE26*8)
        password.fill('\u0000')
        val derived=try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }finally {spec.clearPassword()}
        return try {
            Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal(derived)
        }finally {derived.fill(0)}
    }

    private fun verify(device:Device,pin:String):AppLockCheck26 {
        if(!validAppPin26(pin))return AppLockCheck26.WRONG
        val expected=device.verifier ?: return AppLockCheck26.ERROR
        if(remaining(device.retry)>0)return AppLockCheck26.WAIT
        // Consume the attempt before deriving the proof; a cancelled or interrupted
        // operation cannot erase retry evidence. A verified PIN resets it.
        write(device.copy(retry=PinRetry26.after(device.retry.failures,boot(),System.currentTimeMillis(),SystemClock.elapsedRealtime())))
        val actual=proof(pin,expected.salt,pinKey(false))
        val match=try { MessageDigest.isEqual(expected.tag,actual) }finally {actual.fill(0)}
        if(match) {
            write(device.copy(retry=PinRetry26.empty))
            return AppLockCheck26.OK
        }
        return AppLockCheck26.WRONG
    }

    fun unlock(pin:String):AppLockCheck26=synchronized(lockIo26) {
        runCatching { verify(read(),pin) }.getOrDefault(AppLockCheck26.ERROR)
    }

    fun change(action:AppLockChange26,oldPin:String,newPin:String):AppLockCheck26=synchronized(lockIo26) {
        runCatching {
            var device=read()
            if(device.verifier!=null) {
                val proof=verify(device,oldPin)
                if(proof!=AppLockCheck26.OK)return@synchronized proof
                device=read()
            }else if(action!=AppLockChange26.SET_PIN)return@synchronized AppLockCheck26.ERROR
            when(action){
                AppLockChange26.SET_PIN -> {
                    require(validAppPin26(newPin))
                    val salt=ByteArray(SALT_SIZE26).also { SecureRandom().nextBytes(it) }
                    val verifier=Verifier(salt,proof(newPin,salt,pinKey(true)))
                    write(device.copy(verifier=verifier,retry=PinRetry26.empty))
                }
                AppLockChange26.REMOVE_PIN -> {
                    write(Device(hide=device.hide))
                    runCatching { keystore().deleteEntry(BIO_ALIAS26) }
                }
                AppLockChange26.ENABLE_BIO -> {
                    // Rotation deliberately requires the local PIN, including recovery from
                    // invalidated enrollment. No device-credential bypass is allowed.
                    keystore().deleteEntry(BIO_ALIAS26)
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,KEYSTORE26).run {
                        init(KeyGenParameterSpec.Builder(BIO_ALIAS26,KeyProperties.PURPOSE_ENCRYPT)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setUserAuthenticationRequired(true)
                            .setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG)
                            .setInvalidatedByBiometricEnrollment(true).build())
                        generateKey()
                    }
                    write(device.copy(bio=true))
                }
                AppLockChange26.DISABLE_BIO -> {
                    write(device.copy(bio=false))
                    runCatching { keystore().deleteEntry(BIO_ALIAS26) }
                }
            }
            AppLockCheck26.OK
        }.getOrDefault(AppLockCheck26.ERROR)
    }

    fun biometricCipher():Cipher=synchronized(lockIo26) {
        check(read().bio)
        val key=keystore().getKey(BIO_ALIAS26,null) as? SecretKey ?: error("Unavailable")
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE,key) }
    }
}
