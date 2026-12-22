package dev.rankedgym

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class AutoBackupRotation26Test {
    private val incoming = byteArrayOf(8, 2, 6)
    private val name = "RankedGym-auto-new.rgym"

    private class FakeTarget : AutoBackupTarget26 {
        val bytes = linkedMapOf<String, ByteArray>()
        val labels = mutableMapOf<String, String>()
        val deletions = mutableListOf<String>()
        var id = "new"
        var writeError = false
        var wrongBytes = false
        var rejectDelete = false
        var revoked = false

        fun store(id: String, label: String): AutoCopy26 {
            val old = id.encodeToByteArray()
            bytes[id] = old
            labels[id] = label
            return AutoCopy26(id, label, sha256Hex26(old))
        }

        override fun create(label: String): String {
            if (revoked) throw SecurityException("Revoked")
            if (id !in bytes) store(id, label)
            return id
        }
        override fun write(id: String, archive: ByteArray) {
            bytes[id] = if (writeError || wrongBytes) archive.copyOf(1) else archive.copyOf()
            if (writeError) throw IOException("Provider full")
        }
        override fun stillMatches(copy: AutoCopy26): Boolean {
            val stored = bytes[copy.id] ?: return false
            return labels[copy.id] == copy.label && sha256Hex26(stored) == copy.sha256
        }

        override fun delete(id: String): Boolean {
            deletions += id
            if (rejectDelete) return false
            labels.remove(id)
            return bytes.remove(id) != null
        }
    }

    private fun old(target: FakeTarget, count: Int = 7): List<AutoCopy26> =
        (1..count).map { target.store("auto" + it, "RankedGym-auto-old-" + it + ".rgym") }

    @Test fun verifiesAndRecordsNewCopyBeforeDeletingExactOwnedId() {
        val target = FakeTarget()
        val old = old(target)
        target.store("manual", "RankedGym-manual.rgym")
        target.store("unowned", "RankedGym-auto-unowned.rgym")
        var ledger = old
        val outcome = writeAutoBackup26(target, ledger, incoming, name, commit = { list, new ->
            if (new) {
                assertTrue(target.deletions.isEmpty())
                assertEquals(8, list.size)
                assertArrayEquals(incoming, target.bytes["new"])
            }
            ledger = list
        })
        assertEquals(AutoBackupOutcome26(true), outcome)
        assertEquals(listOf("auto1"), target.deletions)
        assertEquals(7, ledger.size)
        assertTrue(target.bytes.keys.containsAll(listOf("manual", "unowned", "new")))
    }

    @Test fun revokedFullAndPartialWriteNeverRotatePreviousFiles() {
        for (failure in listOf("revoked", "full", "mismatch")) {
            val target = FakeTarget()
            val ledger = old(target)
            target.revoked = failure == "revoked"
            target.writeError = failure == "full"
            target.wrongBytes = failure == "mismatch"
            val failed = runCatching {
                writeAutoBackup26(target, ledger, incoming, name, commit = { _, _ ->
                    fail("An unsuccessful write may not record success")
                })
            }
            assertTrue(failure, failed.isFailure)
            assertEquals(ledger.map { it.id }, target.bytes.keys.toList())
            assertFalse(target.deletions.any { id -> ledger.any { it.id == id } })
        }
    }

    @Test fun ledgerErrorDoesNotDeleteAnyVerifiedPriorCopy() {
        val target = FakeTarget()
        val old = old(target)
        try {
            writeAutoBackup26(target, old, incoming, name, commit = { _, _ -> throw IOException("Ledger full") })
            fail("Expected ledger failure")
        } catch (_: IOException) {
            assertTrue(old.all { target.stillMatches(it) })
            assertEquals(listOf("new"), target.deletions)
        }
    }

    @Test fun overwrittenOwnedFileIsNotDeleted() {
        val target = FakeTarget()
        val ledger = old(target)
        target.bytes["auto1"] = "written by user".encodeToByteArray()
        lateinit var updated: List<AutoCopy26>
        writeAutoBackup26(target, ledger, incoming, name, commit = { list, _ -> updated = list })
        assertTrue(target.deletions.isEmpty())
        assertArrayEquals("written by user".encodeToByteArray(), target.bytes["auto1"])
        assertEquals(7, updated.size)
        assertFalse(updated.any { it.id == "auto1" })
    }

    @Test fun failedPruneRemainsTrackedAndReportsWarning() {
        val target = FakeTarget().also { it.rejectDelete = true }
        val old = old(target)
        lateinit var updated: List<AutoCopy26>
        val outcome = writeAutoBackup26(target, old, incoming, name, commit = { list, _ -> updated = list })
        assertEquals(AutoBackupOutcome26(true, retentionWarning = true), outcome)
        assertEquals(8, updated.size)
        assertTrue(old.all { target.stillMatches(it) })
    }

    @Test fun reusedDocumentIdDoesNotOverwriteOrDeletePreviousCopy() {
        val target = FakeTarget().also { it.id = "auto1" }
        val ledger = old(target)
        val result = runCatching {
            writeAutoBackup26(target, ledger, incoming, name, commit = { _, _ -> error("Must not commit") })
        }
        assertTrue(result.isFailure)
        assertTrue(target.deletions.isEmpty())
        assertTrue(ledger.all { target.stillMatches(it) })
    }
}
