package dev.rankedgym

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import java.security.MessageDigest

internal const val AUTO_BACKUP_KEEP_26 = 7

@Serializable
internal data class AutoCopy26(val id: String, val label: String, val sha256: String)
internal data class AutoBackupOutcome26(val saved: Boolean, val retentionWarning: Boolean = false)

internal interface AutoBackupTarget26 {
    fun create(label: String): String
    fun write(id: String, archive: ByteArray)
    /** Reopen the stored document; a successful stream close alone is not enough. */
    fun stillMatches(copy: AutoCopy26): Boolean
    fun delete(id: String): Boolean
}

internal fun sha256Hex26(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).hex26()

internal fun ByteArray.hex26(): String {
    val digits = "0123456789abcdef"
    return CharArray(size * 2).also { out ->
        forEachIndexed { i, value ->
            val n = value.toInt() and 255
            out[i * 2] = digits[n ushr 4]
            out[i * 2 + 1] = digits[n and 15]
        }
    }.concatToString()
}

/** Only the exact IDs returned by create and recorded after verification are eligible for pruning. */
internal fun writeAutoBackup26(
    target: AutoBackupTarget26,
    owned: List<AutoCopy26>,
    archive: ByteArray,
    label: String,
    keep: Int = AUTO_BACKUP_KEEP_26,
    commit: (copies: List<AutoCopy26>, newCopy: Boolean) -> Unit,
): AutoBackupOutcome26 {
    require(keep > 0)
    val digest = sha256Hex26(archive)
    var created: String? = null
    var committed = false
    try {
        // A broken provider that returns an old document must not cause an overwrite or cleanup.
        val id = target.create(label).also { new ->
            check(owned.none { it.id == new }) { "Provider returned a known document" }
        }
        created = id
        target.write(id, archive)
        val added = AutoCopy26(id, label, digest)
        check(target.stillMatches(added)) { "Written backup could not be verified" }
        val all = owned + added
        commit(all, true)
        committed = true

        val retained = all.takeLast(keep)
        val uncertain = mutableListOf<AutoCopy26>()
        for (old in all.dropLast(minOf(keep, all.size))) {
            // Restrict to identical bytes/name: a renamed/replaced file is no longer ours to prune.
            try {
                if (target.stillMatches(old) && !target.delete(old.id)) uncertain += old
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                uncertain += old
            }
        }
        var retentionWarning = uncertain.isNotEmpty()
        if (uncertain + retained != all) {
            try {
                commit(uncertain + retained, false)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // The new copy is already durable. Report cleanup trouble, not a failed backup.
                retentionWarning = true
            }
        }
        return AutoBackupOutcome26(true, retentionWarning)
    } finally {
        if (!committed) created?.let { id ->
            // Best effort after a failed write; never search the folder or touch an earlier copy.
            runCatching { target.delete(id) }
        }
    }
}
