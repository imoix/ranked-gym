package dev.rankedgym

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on the isolated QA AVD. No real audio, vibrator, grant change or media player.
 *
 * A recreated context plus explicit restore exercises the durable preference path without
 * pretending to kill instrumentation's own target process. A real PID change needs an ADB/UI run.
 */
@RunWith(AndroidJUnit4::class)
class WorkoutTimerContract16Test {
    private val base = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val namespace = "timer-contract-16-" + UUID.randomUUID()
    private val session = "fixture-" + UUID.randomUUID()
    private val timerStore = "workout-timers-v16"

    private fun context(): Context = object : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            base.getSharedPreferences("$namespace-$name", mode)

        override fun checkSelfPermission(permission: String): Int =
            if (permission == Manifest.permission.POST_NOTIFICATIONS) PackageManager.PERMISSION_DENIED
            else super.checkSelfPermission(permission)
    }

    private fun clean(c: Context) {
        RestTimer.closeSession(c, session)
        base.deleteSharedPreferences("$namespace-profile")
        base.deleteSharedPreferences("$namespace-$timerStore")
    }

    @Test
    fun pauseShiftResumeSkipAndReopenUseDurableCountdown() {
        val c = context()
        try {
            RestTimer.startInterval(c, session, 120)
            assertEquals(TimerMode16.INTERVAL, checkNotNull(RestTimer.snapshot(c, session)).mode)
            RestTimer.pause(c, session)
            val pause = checkNotNull(RestTimer.snapshot(c, session))
            assertTrue(pause.paused)
            assertTrue(pause.seconds in 110L..120L)

            val reopened = context()
            RestTimer.restore(reopened, session)
            SystemClock.sleep(1100)
            assertEquals(pause, RestTimer.snapshot(reopened, session))
            RestTimer.shift(reopened, session, 15)
            assertEquals(pause.seconds + 15, checkNotNull(RestTimer.snapshot(reopened, session)).seconds)

            RestTimer.resume(reopened, session)
            val nowRunning = checkNotNull(RestTimer.snapshot(reopened, session))
            assertFalse(nowRunning.paused)
            assertTrue(nowRunning.seconds in (pause.seconds + 13)..(pause.seconds + 15))
            RestTimer.skip(reopened, session)
            RestTimer.restore(context(), session)
            assertNull(RestTimer.snapshot(c, session))
        } finally {
            clean(c)
        }
    }

    @Test
    fun deniedNotificationsKeepUiAndMeasurementWorkingAndAudioFlagsLocal() {
        val c = context()
        try {
            assertFalse(c.canNotify())
            c.prefs().edit().putBoolean("restAlerts", true).commit()
            val local = c.getSharedPreferences(timerStore, Context.MODE_PRIVATE)
            // Opt-in paths are checked without ever granting permission to post or duck audio.
            local.edit().putBoolean("setTimerSignal16", true).putBoolean("duckTimerSound16", true).commit()
            assertFalse(c.prefs().contains("setTimerSignal16"))
            assertFalse(c.prefs().contains("duckTimerSound16"))
            val recorded = now()
            RestTimer.recordSet(c, session, "fixture-set", recorded, 90)
            val started = checkNotNull(RestTimer.snapshot(c, session))
            assertEquals(TimerMode16.REST, started.mode)
            assertTrue(started.seconds in 80L..90L)
            RestTimer.pause(c, session)
            val reopened = context()
            RestTimer.restore(reopened, session)
            assertTrue(checkNotNull(RestTimer.snapshot(reopened, session)).paused)

            SystemClock.sleep(1100)
            assertTrue(checkNotNull(RestTimer.actualSeconds(reopened, session, "fixture-set", recorded)) >= 1)
            RestTimer.closeSession(reopened, session)
            assertNull(RestTimer.snapshot(c, session))
            assertFalse(local.contains("measureSession"))
            assertTrue(local.getBoolean("setTimerSignal16", false))
            assertTrue(local.getBoolean("duckTimerSound16", false))
        } finally {
            clean(c)
        }
    }
}

