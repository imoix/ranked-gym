package dev.rankedgym

import android.content.Context
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileDataStoreTest {
    @Test
    fun migratesAnExistingProfileOnceAndKeepsLegacyPlanAndEquipment() = runBlocking {
        withProfileFixture { fixture ->
            val rack = Rack(15.0, mapOf(10.0 to 2)).encodeRack()
            val plan = samplePlan
            val schedule = GymCalendar().encodeCalendar()
            assertTrue(
                fixture.legacy.edit()
                    .putBoolean("en", true)
                    .putBoolean("ready", true)
                    .putString("name", "QA Legacy")
                    .putString("height", "174.5")
                    .putString("weight", "68.5")
                    .putInt("goal", 2)
                    .putInt("kcal", 2100)
                    .putInt("water", 1700)
                    .putInt("glass", 310)
                    .putInt("restSeconds", 100)
                    .putBoolean("useRpe", true)
                    .putString("plan", plan)
                    .putString("rack", rack)
                    .putString("schedule", schedule)
                    .putString("target:Bench press", "90")
                    .commit()
            )
            val changed = fixture.withStore { store ->
                val state = store.read()
                assertEquals("QA Legacy", state.profile.name)
                assertEquals(174.5, state.profile.heightCm!!, 0.0)
                assertEquals(68.5, state.profile.weightKg!!, 0.0)
                assertEquals(2, state.profile.goal)
                assertTrue(state.onboarding.complete)
                assertTrue(state.settings.english)
                assertEquals(2100, state.settings.calorieGoal)
                assertEquals(1700, state.settings.waterGoalMl)
                assertEquals(310, state.settings.glassMl)
                assertEquals(100, state.settings.restSeconds)
                assertTrue(state.settings.useRpe)
                store.update { it.copy(settings = it.settings.copy(english = false, glassMl = 390)) }
            }
            // A stale alpha12/13 preference must not be reapplied when the store opens again.
            assertTrue(fixture.legacy.edit().putBoolean("en", true).putInt("glass", 250)
                .putBoolean("ready", false).putString("name", "Stale preference").commit())
            fixture.withStore { store -> assertEquals(changed, store.read()) }
            assertEquals(plan, fixture.legacy.getString("plan", null))
            assertEquals(rack, fixture.legacy.getString("rack", null))
            assertEquals(schedule, fixture.legacy.getString("schedule", null))
            assertEquals("90", fixture.legacy.getString("target:Bench press", null))
        }
    }

    @Test
    fun firstRunDraftResumesAfterDataStoreReopen() = runBlocking {
        withProfileFixture { fixture ->
            val draft = fixture.withStore { store ->
                val initial = store.read()
                assertFalse(initial.onboarding.complete)
                assertNull(initial.profile.name)
                assertEquals("language", initial.onboarding.step)
                store.update { state ->
                    state.copy(
                        settings = state.settings.copy(english = true),
                        onboarding = state.onboarding.copy(
                            step = "basic",
                            draft = mapOf("name" to "QA Draft"),
                            visitedKeys = setOf("language"),
                            skippedKeys = emptySet(),
                        ),
                    )
                }
            }
            fixture.withStore { store ->
                val reopened = store.read()
                assertEquals(draft, reopened)
                assertTrue(reopened.settings.english)
                assertFalse(reopened.onboarding.complete)
                assertEquals("basic", reopened.onboarding.step)
                assertEquals("QA Draft", reopened.onboarding.draft["name"])
            }
        }
    }

    private suspend fun withProfileFixture(block: suspend (Fixture) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "qa-profile14-" + uid()
        val file = File(context.cacheDir, "$name.preferences_pb")
        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            block(Fixture(file, legacy))
        } finally {
            context.deleteSharedPreferences(name)
            file.delete()
        }
    }

    private class Fixture(val file: File, val legacy: SharedPreferences) {
        suspend fun <T> withStore(block: suspend (ProfileStore14) -> T): T {
            val job = SupervisorJob()
            val scope = CoroutineScope(job + Dispatchers.IO)
            return try {
                block(ProfileStore14.forTest(file, legacy, scope))
            } finally {
                job.cancelAndJoin()
            }
        }
    }
}
