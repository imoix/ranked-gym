package dev.rankedgym

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.PixelCopy
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.abs

/** Dedicated API36 QA only. No gym actions, data reads/edits, network or profile reset.
 * MainActivity can perform normal bootstrap, so only a disposable non-owner Android user is allowed. */
class BodyRenderer18InstrumentedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()

    private fun emulatorOnly() {
        assumeTrue("Use the designated API 36 QA emulator",
            Build.VERSION.SDK_INT == 36 &&
                (Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
                    Build.MODEL.contains("sdk", ignoreCase = true) || Build.HARDWARE.contains("ranchu")))
        assumeTrue("Use a disposable non-owner Android user and pass -e rankedRigEphemeral18 true",
            args.getString("rankedRigEphemeral18") == "true" &&
                Process.myUserHandle() != UserHandle.getUserHandleForUid(0))
    }

    private class Harness(val activity: MainActivity, val frame: FrameLayout)
    private class Render(
        val view: BodyView,
        val status: LinkedBlockingQueue<BodyModelStatus18>,
        val metrics: LinkedBlockingQueue<RigFrameStats18>,
        val cameras: LinkedBlockingQueue<BodyCamera18>,
        val pick: LinkedBlockingQueue<Muscle>,
    )

    private fun withActivity(block: (Harness) -> Unit) {
        emulatorOnly()
        val intent = Intent(inst.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        val a = inst.startActivitySync(intent) as MainActivity
        try {
            lateinit var frame: FrameLayout
            inst.runOnMainSync {
                frame = FrameLayout(a)
                // Replace this test-launched activity's transient content only, never settings/history.
                a.setContentView(frame)
            }
            block(Harness(a, frame))
        } finally {
            inst.runOnMainSync { a.finish() }
            inst.waitForIdleSync()
        }
    }

    private fun attach(h: Harness): Render {
        val status = LinkedBlockingQueue<BodyModelStatus18>()
        val metrics = LinkedBlockingQueue<RigFrameStats18>()
        val camera = LinkedBlockingQueue<BodyCamera18>()
        val pick = LinkedBlockingQueue<Muscle>()
        lateinit var body: BodyView
        inst.runOnMainSync {
            body = BodyView(h.activity) { pick.offer(it) }
            body.observeStatus { status.offer(it) }
            body.observeMetrics { metrics.offer(it) }
            body.observeCamera { camera.offer(it) }
            body.paint(PaintState(mode = 1))
            h.frame.addView(body, FrameLayout.LayoutParams(-1, -1))
        }
        return Render(body, status, metrics, camera, pick)
    }

    private fun detach(h: Harness, r: Render) {
        inst.runOnMainSync {
            r.view.release()
            h.frame.removeView(r.view)
        }
    }

    private fun first(r: Render): RigFrameStats18 {
        val deadline = SystemClock.elapsedRealtime() + 45_000
        var status: BodyModelStatus18? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            val candidate = r.status.poll(1, TimeUnit.SECONDS) ?: continue
            if (candidate != BodyModelStatus18.LOADING) { status = candidate; break }
        }
        assertEquals("GPU must use the 15-joint binding without falling back", BodyModelStatus18.READY, status)
        val sample = requireNotNull(r.metrics.poll(15, TimeUnit.SECONDS)) { "No frame submission callback" }
        assertTrue(sample.count >= 1)
        assertTrue(sample.p50Ms > 0 && sample.p95Ms >= sample.p50Ms && sample.maxMs >= sample.p95Ms)
        val first = requireNotNull(sample.firstSubmissionMs)
        assertTrue(first > 0 && first.isFinite())
        return sample
    }

    private fun capture(view: BodyView): IntArray {
        val bm = Bitmap.createBitmap(200, 360, Bitmap.Config.ARGB_8888)
        val deadline = SystemClock.elapsedRealtime() + 4_500L
        var copyPending = false
        var attempts = 0
        try {
            while (attempts < 24 && SystemClock.elapsedRealtime() < deadline) {
                ++attempts
                val ready = CountDownLatch(1)
                var result = -1
                copyPending = true
                PixelCopy.request(view, bm, { value -> result = value; ready.countDown() }, Handler(Looper.getMainLooper()))
                val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1L)
                assertTrue("PixelCopy handler never completed", ready.await(remaining, TimeUnit.MILLISECONDS))
                copyPending = false
                when (result) {
                    PixelCopy.SUCCESS -> return IntArray(bm.width * bm.height).also {
                        bm.getPixels(it, 0, bm.width, 0, 0, bm.width, bm.height)
                    }
                    PixelCopy.ERROR_SOURCE_NO_DATA -> {
                        // Scene's metric is emitted at CPU submission, before EGL/SurfaceFlinger
                        // presents. Only this documented transient condition gets a bounded retry.
                        SystemClock.sleep(75L)
                        view.requestRender()
                    }
                    else -> fail("PixelCopy failed on the real GLES surface with code $result (attempt $attempts)")
                }
            }
            throw AssertionError("GLES never presented a readable frame (source-no-data after $attempts attempts)")
        } finally {
            // On timeout an outstanding native request may still own this bitmap.
            if (!copyPending) bm.recycle()
        }
    }

    private fun rgbDistance(a: Int, b: Int): Int =
        abs((a shr 16 and 255) - (b shr 16 and 255)) +
            abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))

    private fun assertVisibleModel(image: IntArray) {
        // Surface clear colour at all four corners, but substantial coloured geometry in
        // the central viewport. A successful copy of a blank or solid frame cannot pass.
        val clear = image[0]
        assertTrue("Not the renderer's actual dark clear colour", rgbDistance(clear, 0xff101019.toInt()) < 30)
        val corners = listOf(0, 199, 359 * 200, image.lastIndex)
        assertTrue("Expected empty, clear-colour corners", corners.all { rgbDistance(image[it], clear) < 20 })
        val viewportPixels = (55 until 305).sumOf { y ->
            (32 until 168).count { x -> rgbDistance(image[y * 200 + x], clear) > 30 }
        }
        assertTrue("No coloured central body silhouette: $viewportPixels pixels", viewportPixels > 600)
        assertTrue("No textured body colours", image.toSet().size > 100)
    }

    private fun awaitChange(view: BodyView, baseline: IntArray): Int {
        val deadline = SystemClock.elapsedRealtime() + 12_000
        var change = 0
        while (SystemClock.elapsedRealtime() < deadline) {
            val image = capture(view)
            change = baseline.indices.count { i ->
                rgbDistance(baseline[i], image[i]) >= 18
            }
            if (change > 160) return change
            SystemClock.sleep(50)
        }
        return change
    }

    private fun located(r: Render, x: Int, y: Int): Muscle? {
        r.pick.clear()
        inst.runOnMainSync {
            val h = r.view.height.toFloat()
            val w = r.view.width.toFloat()
            // Mirrors the viewport at azimuth=0, zoom=1, pan=0.
            val sx = (w / 2f + x / 8900f * h / 2f).coerceIn(1f, w - 2f)
            val sy = (h / 2f - (y - 8572f) / 8900f * h / 2f).coerceIn(1f, h - 2f)
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, sx, sy, 0)
            val up = MotionEvent.obtain(now, now + 16L, MotionEvent.ACTION_UP, sx, sy, 0)
            try { r.view.dispatchTouchEvent(down); r.view.dispatchTouchEvent(up) }
            finally { down.recycle(); up.recycle() }
        }
        return r.pick.poll(1_000, TimeUnit.MILLISECONDS)
    }

    @Test
    fun realGlesSurfaceRendersCameraPoseAndFrontChestPicking() = withActivity { h ->
        val r = attach(h)
        try {
            val sample = first(r)
            val neutral = capture(r.view)
            assertVisibleModel(neutral)
            val points = listOf(800 to 13200, -800 to 13200, 1040 to 12950, -1040 to 12950,
                1250 to 13100, -1250 to 13100, 1000 to 12400, -1000 to 12400)
            val point = points.firstOrNull { (x, y) ->
                val picked = located(r, x, y) // one tap confirmation, not a synthetic point-in-mesh test
                SystemClock.sleep(80)
                picked == Muscle.CHEST
            }
            assertNotNull("No chest hotspot selected by real depth/pick pass", point)
            inst.runOnMainSync { r.view.pose(RigPose18.FRONT_DOUBLE_BICEPS, .72f) }
            val difference = awaitChange(r.view, neutral)
            assertTrue("Scrubbed pose changed no appreciable pixels: " + difference, difference > 160)
            val (x, y) = requireNotNull(point)
            assertEquals("Chest is stationary while the raised arms deform; draw and pick must agree",
                Muscle.CHEST, located(r, x, y))
            inst.runOnMainSync { r.view.rotateBy(.4f); r.view.zoom(1.3f) }
            assertEquals(.4f, requireNotNull(r.cameras.poll(4, TimeUnit.SECONDS)).azimuth, .001f)
            assertEquals(1.3f, requireNotNull(r.cameras.poll(4, TimeUnit.SECONDS)).zoom, .001f)
            inst.runOnMainSync { r.view.reset() }
            assertEquals(BodyCamera18(), r.cameras.poll(4, TimeUnit.SECONDS))
            Log.i(TAG, "FIRST_RENDER api=${Build.VERSION.SDK_INT} model=${Build.MODEL} size=${r.view.width}x${r.view.height} " +
                "firstSubmissionMs=${sample.firstSubmissionMs} posePixels=$difference pick=CHEST")
        } finally { detach(h, r) }
    }

    @Test
    fun corruptSourceRejectedAndReleasedGlViewCanReopen() = withActivity { h ->
        val corrupt = inst.targetContext.assets.open("ecorche.glb").use { it.readNBytes(201) }
        assertThrows(IllegalArgumentException::class.java) { RigRenderAssets18.base(corrupt) }
        val original = attach(h)
        try { first(original) } finally { detach(h, original) }
        val deadline = SystemClock.elapsedRealtime() + 7_000L
        while (original.view.holder.surface.isValid && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
        assertFalse("Detached surface still valid", original.view.holder.surface.isValid)
        val fresh = attach(h)
        try {
            first(fresh)
            assertVisibleModel(capture(fresh.view))
        } finally { detach(h, fresh) }
        Log.i(TAG, "REOPEN rendered twice; truncated pinned GLB rejected (loader-level only)")
    }

    @Test
    fun optionalTwentyOpensCollectCpuFrameStatsAndAppPss() {
        assumeTrue("Enable only on isolated QA AVD: -e rankedRigPerf18 true", args.getString("rankedRigPerf18") == "true")
        withActivity { h ->
            fun pssKb() = Debug.MemoryInfo().apply { Debug.getMemoryInfo(this) }.totalPss
            val pre = pssKb()
            var maximum = pre
            lateinit var sample: RigFrameStats18
            for (i in 1..20) {
                val r = attach(h)
                try {
                    val first = first(r)
                    maximum = maxOf(maximum, pssKb())
                    if (i == 1) {
                        sample = first
                        val deadline = SystemClock.elapsedRealtime() + 28_000
                        var tick = 0
                        while (sample.count < 30 && SystemClock.elapsedRealtime() < deadline) {
                            val step = ++tick
                            inst.runOnMainSync { r.view.restoreCamera(BodyCamera18(2f * step / 60f)) }
                            r.metrics.poll(24, TimeUnit.MILLISECONDS)?.let { sample = it }
                        }
                        assertTrue("Need >=30 measured CPU submissions for the rotation profile", sample.count >= 30)
                    }
                } finally { detach(h, r) }
                SystemClock.sleep(180)
            }
            SystemClock.sleep(900)
            val after = pssKb()
            Log.i(TAG, "PERF api=${Build.VERSION.SDK_INT} model=${Build.MODEL} opens=20 " +
                "PSS_KiB_before=$pre peakSample=$maximum after=$after CPU_draw_samples=${sample.count} " +
                "CPU_p50_ms=${sample.p50Ms} CPU_p95_ms=${sample.p95Ms} CPU_max_ms=${sample.maxMs} " +
                "firstSubmission_ms=${sample.firstSubmissionMs} (not GPU/FPS/presentation)")
        }
    }

    companion object { private const val TAG = "RankedRig18QA" }
}