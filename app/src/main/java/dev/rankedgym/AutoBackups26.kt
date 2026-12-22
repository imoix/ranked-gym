package dev.rankedgym

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val AUTO_WORK_ID_26 = "rankedgym-weekly-backup-26"
private const val PASSWORD_KEY_26 = "rankedgym-automatic-archive-26"
private const val GRANT_26 = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
private val autoBackupLock26 = Mutex()

@Serializable
internal enum class AutoBackupState26 { READY, SAVED, PRUNE_FAILED, FOLDER_UNAVAILABLE, PASSWORD_UNAVAILABLE, FAILED }

@Serializable
private data class AutoPassword26(val iv: String, val wrapped: String)
@Serializable
private data class AutoSelection26(val tree: String, val password: AutoPassword26)
@Serializable
private data class AutoFolder26(
    val lastSuccess: Long? = null,
    val copies: List<AutoCopy26> = emptyList(),
)
@Serializable
private data class AutoBackupDisk26(
    val selection: AutoSelection26? = null,
    val folders: Map<String, AutoFolder26> = emptyMap(),
    val state: AutoBackupState26 = AutoBackupState26.READY,
)

internal data class AutoBackupStatus26(
    val enabled: Boolean,
    val lastSuccess: Long?,
    val state: AutoBackupState26,
)

private class AutoBackupSettings26(app: Context) {
    private val file = AtomicFile(File(app.noBackupFilesDir, "auto-backup-26.json"))
    fun read(): AutoBackupDisk26 = try {
        Json.decodeFromString<AutoBackupDisk26>(file.readFully().decodeToString(throwOnInvalidSequence = true))
    } catch (_: FileNotFoundException) {
        AutoBackupDisk26()
    }

    fun save(value: AutoBackupDisk26) {
        val bytes = Json.encodeToString(value).encodeToByteArray()
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        check(read() == value) { "Automatic backup state could not be verified" }
    }
}

private object AutoBackupKey26 {
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun key(create: Boolean): SecretKey {
        (store().getKey(PASSWORD_KEY_26, null) as? SecretKey)?.let { return it }
        if (!create) throw GeneralSecurityException("Automatic backup password key unavailable")
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(PASSWORD_KEY_26,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    private fun Cipher.scope(tree: String) = updateAAD(("auto-backup-26:" + tree).encodeToByteArray())

    fun wrap(tree: String, password: String): AutoPassword26 {
        val bytes = password.encodeToByteArray(throwOnInvalidSequence = true)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
            cipher.scope(tree)
            return AutoPassword26(Base64.getEncoder().encodeToString(cipher.iv),
                Base64.getEncoder().encodeToString(cipher.doFinal(bytes)))
        } finally {
            bytes.fill(0)
        }
    }

    fun unwrap(selection: AutoSelection26): String {
        val decoder = Base64.getDecoder()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, decoder.decode(selection.password.iv)))
        cipher.scope(selection.tree)
        val clear = cipher.doFinal(decoder.decode(selection.password.wrapped))
        return try {
            clear.decodeToString(throwOnInvalidSequence = true)
        } finally {
            clear.fill(0)
        }
    }

    fun remove() = store().deleteEntry(PASSWORD_KEY_26)
}

private class SafAutoBackup26(private val resolver: ContentResolver, private val tree: Uri) : AutoBackupTarget26 {
    private val parent = Docs.buildDocumentUriUsingTree(tree, Docs.getTreeDocumentId(tree))
    private fun uri(id: String): Uri = Docs.buildDocumentUriUsingTree(tree, id)
    private val fields = arrayOf(Doc.COLUMN_DISPLAY_NAME, Doc.COLUMN_MIME_TYPE, Doc.COLUMN_FLAGS)

    private data class Metadata(val label: String?, val kind: String?, val flags: Int)
    private fun metadata(document: Uri): Metadata? =
        resolver.query(document, fields, null, null, null)?.use {
            if (!it.moveToFirst()) null else Metadata(it.getString(0), it.getString(1), it.getInt(2))
        }

    fun requireWritable() {
        val granted = resolver.persistedUriPermissions.any {
            it.uri == tree && it.isReadPermission && it.isWritePermission
        }
        if (!granted) throw SecurityException("Automatic backup folder access unavailable")
        val folder = metadata(parent) ?: throw FileNotFoundException("Automatic backup folder not found")
        if (folder.kind != Doc.MIME_TYPE_DIR || folder.flags and Doc.FLAG_DIR_SUPPORTS_CREATE == 0)
            throw IOException("Automatic backup folder cannot create documents")
    }

    override fun create(label: String): String {
        val document = Docs.createDocument(resolver, parent, "application/octet-stream", label)
            ?: throw IOException("Automatic backup document not created")
        require(document.authority == tree.authority)
        val id = Docs.getDocumentId(document)
        // No append/fallback to a preexisting or renamed document.
        val created = metadata(uri(id))
        if (created == null || created.label != label || created.kind == Doc.MIME_TYPE_DIR)
            throw IOException("Unexpected backup document")
        return id
    }

    override fun write(id: String, archive: ByteArray) {
        (resolver.openOutputStream(uri(id), "wt") ?: throw IOException("No backup output stream")).use {
            it.write(archive)
        }
    }

    override fun stillMatches(copy: AutoCopy26): Boolean {
        val document = uri(copy.id)
        if (metadata(document)?.label != copy.label) return false
        val stream = resolver.openInputStream(document) ?: throw IOException("No backup input stream")
        val digest = MessageDigest.getInstance("SHA-256")
        return stream.use {
            val buf = ByteArray(8192)
            var seen = 0L
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                if (n == 0) throw IOException("Backup stream made no progress")
                seen += n
                if (seen > ArchiveCodec.LIMIT) return false
                digest.update(buf, 0, n)
            }
            digest.digest().hex26() == copy.sha256
        }
    }

    override fun delete(id: String): Boolean = Docs.deleteDocument(resolver, uri(id))
}

internal object AutoBackups26 {
    suspend fun status(context: Context): AutoBackupStatus26 = withContext(Dispatchers.IO) {
        autoBackupLock26.withLock {
            val disk = AutoBackupSettings26(context.applicationContext).read()
            AutoBackupStatus26(disk.selection != null, disk.selection?.let { disk.folders[it.tree]?.lastSuccess }, disk.state)
        }
    }

    suspend fun enable(context: Context, tree: Uri, password: String) = withContext(Dispatchers.IO) {
        require(password.length in 8..256 && password.isNotBlank())
        require(tree.scheme == ContentResolver.SCHEME_CONTENT && Docs.isTreeUri(tree))
        autoBackupLock26.withLock {
            val app = context.applicationContext
            val resolver = app.contentResolver
            val settings = AutoBackupSettings26(app)
            val old = settings.read()
            val alreadyGranted = resolver.persistedUriPermissions.any {
                it.uri == tree && (it.isReadPermission || it.isWritePermission)
            }
            try {
                resolver.takePersistableUriPermission(tree, GRANT_26)
                SafAutoBackup26(resolver, tree).requireWritable()
                val treeId = tree.toString()
                val wrapped = AutoBackupKey26.wrap(treeId, password)
                settings.save(old.copy(selection = AutoSelection26(treeId, wrapped), state = AutoBackupState26.READY))
                try {
                    val weekly = PeriodicWorkRequestBuilder<AutoBackupWorker26>(7, TimeUnit.DAYS).build()
                    WorkManager.getInstance(app)
                        .enqueueUniquePeriodicWork(AUTO_WORK_ID_26, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, weekly)
                        .result.get(15, TimeUnit.SECONDS)
                    old.selection?.tree?.let(Uri::parse)?.takeIf { it != tree }?.let {
                        runCatching { resolver.releasePersistableUriPermission(it, GRANT_26) }
                    }
                } catch (e: Exception) {
                    settings.save(old)
                    throw e
                }
            } catch (e: Exception) {
                if (!alreadyGranted) runCatching { resolver.releasePersistableUriPermission(tree, GRANT_26) }
                throw e
            }
        }
    }

    suspend fun disable(context: Context) = withContext(Dispatchers.IO) {
        autoBackupLock26.withLock {
            val app = context.applicationContext
            val settings = AutoBackupSettings26(app)
            val old = settings.read()
            settings.save(old.copy(selection = null, state = AutoBackupState26.READY))
            // The worker is unable to proceed as soon as the disabled config commits.
            // This deletes no backup file and retains the exact history needed to re-enable safely.
            runCatching { AutoBackupKey26.remove() }
            old.selection?.let {
                runCatching { app.contentResolver.releasePersistableUriPermission(Uri.parse(it.tree), GRANT_26) }
            }
            WorkManager.getInstance(app).cancelUniqueWork(AUTO_WORK_ID_26)
        }
        Unit
    }

    internal suspend fun run(context: Context): Boolean = autoBackupLock26.withLock {
        val settings = AutoBackupSettings26(context)
        var disk = settings.read()
        val selection = disk.selection ?: return true
        val prior = disk.folders[selection.tree] ?: AutoFolder26()
        val target = SafAutoBackup26(context.contentResolver, Uri.parse(selection.tree))
        fun mark(state: AutoBackupState26) {
            disk = disk.copy(state = state)
            settings.save(disk)
        }
        try {
            target.requireWritable()
            val password = try {
                AutoBackupKey26.unwrap(selection)
            } catch (_: GeneralSecurityException) {
                mark(AutoBackupState26.PASSWORD_UNAVAILABLE)
                return true
            }
            val db = GymDb.get(context)
            val journal = db.journal()
            val prefs = context.prefs()
            // A periodic job must not export a just-replaced DB with the previous profile.
            val snapshot = db.withTransaction {
                check(journal.slot("pending") == null) { "Restore is pending" }
                journal.snapshot(prefs.portable())
            }
            val archive = ArchiveCodec.encrypt(snapshot, password)
            val now = System.currentTimeMillis()
            val label = "RankedGym-auto-$now-" + UUID.randomUUID().toString() + ".rgym"
            val result = writeAutoBackup26(target, prior.copies, archive, label) { list, isNew ->
                val folder = AutoFolder26(if (isNew) now else disk.folders.getValue(selection.tree).lastSuccess, list)
                val next = disk.copy(
                    folders = disk.folders + (selection.tree to folder),
                    state = AutoBackupState26.SAVED,
                )
                settings.save(next)
                disk = next
            }
            if (result.retentionWarning) mark(AutoBackupState26.PRUNE_FAILED)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            mark(AutoBackupState26.FOLDER_UNAVAILABLE)
            true
        } catch (_: FileNotFoundException) {
            mark(AutoBackupState26.FOLDER_UNAVAILABLE)
            false
        } catch (_: Exception) {
            mark(AutoBackupState26.FAILED)
            false
        }
    }
}

class AutoBackupWorker26(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            if (AutoBackups26.run(applicationContext) || runAttemptCount >= 2) Result.success() else Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount >= 2) Result.success() else Result.retry()
        }
    }
}
