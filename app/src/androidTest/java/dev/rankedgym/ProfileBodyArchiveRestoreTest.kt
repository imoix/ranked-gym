package dev.rankedgym

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBodyArchiveRestoreTest {
    @Test
    fun interruptedTypedProfileAndBodyRestoreReplaysAndCanBeUndone() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-a14-restore-" + uid()
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val file = File(context.cacheDir, "$name.preferences_pb")
        val time = 1767268800000L
        val originalBody = BodyMeasurement14(
            "original-a14", "ARM", "LEFT", "2026-01-01", 30.0, "CM", "MANUAL", "MANUAL", 1, time,
        )
        val originalTrashed = originalBody.copy(id = "old-trash-a14", side = "RIGHT", value = 31.0)
        val incomingBody = originalBody.copy(id = "incoming-a14", day = "2026-01-03", value = 32.0)
        val incomingTrashed = incomingBody.copy(id = "incoming-trash-a14", side = "RIGHT", deletedAtMs = time + 172900000)
        val incomingProfile = ProfileState14(
            profile = Profile14(),
            settings = ProfileSettings14(english = false, glassMl = 410),
            onboarding = OnboardingState14(complete = true),
        )
        val incoming = Archive(
            settings = mapOf("name" to "Obsolete from legacy projection", "weight" to "55",
                "en" to "true", "glass" to "250", "restSeconds" to "90", "useRpe" to "false"),
            profile14 = incomingProfile,
            bodyMeasurements = listOf(incomingBody, incomingTrashed),
        )
        var originalProfile: ProfileState14? = null
        val initialRows = mapOf(originalBody.id to originalBody,
            originalTrashed.id to originalTrashed.copy(deletedAtMs = time + 3000))
        try {
            assertTrue(prefs.edit().putString("name", "QA Original").putString("weight", "70.0")
                .putBoolean("ready", true).putBoolean("en", true).putInt("glass", 320).commit())
            reopen(context, name, prefs, file) { journal, store ->
                val prev = store.read()
                originalProfile = prev
                assertEquals("QA Original", prev.profile.name)
                assertEquals(70.0, prev.profile.weightKg!!, 0.0)
                journal.insertBody14(originalBody)
                journal.insertBody14(originalTrashed)
                assertTrue(journal.trashBody14(originalTrashed.id, time + 3000))
                val rejected = runCatching {
                    journal.replaceAll(incoming.copy(bodyMeasurements = listOf(incomingBody,incomingBody)), prefs.portable())
                }.exceptionOrNull()
                assertTrue(rejected is IllegalArgumentException)
                assertEquals(initialRows, journal.readBody14().associateBy(BodyMeasurement14::id))
                assertNull(journal.slot("pending"))
                assertNull(journal.slot("rollback"))
                assertEquals(prev, store.read())
                journal.replaceAll(incoming, prefs.portable())
                assertNotNull(journal.slot("pending"))
                assertEquals(prev, store.read())
                assertEquals(incoming.bodyMeasurements.associateBy(BodyMeasurement14::id),
                    journal.readBody14().associateBy(BodyMeasurement14::id))
                // Simulate interruption after committing Room but before replaying settings.
            }
            reopen(context, name, prefs, file) { journal, store ->
                assertNotNull(journal.slot("pending"))
                journal.finishRestore(prefs, store)
                journal.finishRestore(prefs, store)
                assertNull(journal.slot("pending"))
                assertEquals(incomingProfile, store.read())
                assertFalse(prefs.contains("name"))
                assertFalse(prefs.contains("weight"))
                assertFalse(prefs.getBoolean("en", true))
                assertEquals(410, prefs.getInt("glass", 0))
                assertEquals(incoming.bodyMeasurements.associateBy(BodyMeasurement14::id),
                    journal.readBody14().associateBy(BodyMeasurement14::id))
                val saved = journal.snapshot(prefs.portable())
                assertEquals(incomingProfile, saved.profile14)
                val rollback = ArchiveCodec.decode(journal.slot("rollback")!!)
                assertEquals(originalProfile, rollback.profile14)
                assertEquals(initialRows, rollback.bodyMeasurements.associateBy(BodyMeasurement14::id))
                journal.replaceAll(rollback, prefs.portable())
                assertNotNull(journal.slot("pending"))
            }
            reopen(context, name, prefs, file) { journal, store ->
                journal.finishRestore(prefs, store)
                journal.finishRestore(prefs, store)
                assertNull(journal.slot("pending"))
                assertEquals(originalProfile, store.read())
                assertEquals("QA Original", prefs.getString("name", null))
                assertEquals(320, prefs.getInt("glass", 0))
                assertEquals(initialRows, journal.readBody14().associateBy(BodyMeasurement14::id))
            }
        } finally {
            context.deleteDatabase(name)
            context.deleteSharedPreferences(name)
            file.delete()
        }
    }

    private suspend fun reopen(
        context: Context,
        name: String,
        prefs: SharedPreferences,
        file: File,
        block: suspend (Journal, ProfileStore14) -> Unit,
    ) {
        val job = SupervisorJob()
        val store = ProfileStore14.forTest(file, prefs, CoroutineScope(job + Dispatchers.IO))
        val db = Room.databaseBuilder(context, GymDb::class.java, name).build()
        try {
            block(db.journal().apply { profileStore = store }, store)
        } finally {
            db.close()
            job.cancelAndJoin()
        }
    }
}
