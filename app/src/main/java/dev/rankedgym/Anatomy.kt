package dev.rankedgym

import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import java.nio.ByteBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

data class BodyCamera18(val azimuth: Float = 0f, val zoom: Float = 1f, val pan: Float = 0f) {
    internal fun checked(): BodyCamera18 {
        val scale = zoom.takeIf(Float::isFinite)?.coerceIn(.8f, 3f) ?: 1f
        val range = (scale - 1f).coerceAtLeast(0f)
        return BodyCamera18(azimuth.takeIf(Float::isFinite)?.rem(2f * PI.toFloat()) ?: 0f,
            scale, pan.takeIf(Float::isFinite)?.coerceIn(-range, range) ?: 0f)
    }
}
enum class BodyModelStatus18 { LOADING, READY, STATIC_FALLBACK, UNAVAILABLE }

/** Original GLB remains readable with or without its validated experimental rig and LOD. */
class BodyView @JvmOverloads constructor(context: Context, pick: (Muscle) -> Unit = {}) : GLSurfaceView(context) {
    private var cameraObserver: ((BodyCamera18) -> Unit)? = null
    private var statusObserver: ((BodyModelStatus18) -> Unit)? = null
    private var metricObserver: ((RigFrameStats18) -> Unit)? = null
    private var disposed = false
    private val scene = Scene(context.applicationContext,
        onPick = { m -> post { if (!disposed) pick(m) } },
        onStatus = { status -> post { if (!disposed) statusObserver?.invoke(status) } },
        onMetrics = { stats -> post { if (!disposed) metricObserver?.invoke(stats) } },
    )

    private fun setCamera(value: BodyCamera18, notify: Boolean) {
        val camera = value.checked()
        if (scene.camera != camera) {
            scene.camera = camera
            if (notify) cameraObserver?.invoke(camera)
            requestRender()
        }
    }

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom(detector.scaleFactor)
            return true
        }
    })
    private val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onDoubleTap(e: MotionEvent): Boolean {
            val c = scene.camera
            if (c.zoom > 1.1f) reset()
            else setCamera(c.copy(zoom = 1.85f, pan = (1f - 2f * e.y / height.coerceAtLeast(1)) * -.85f), true)
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            performClick()
            scene.pick = e.x.toInt() to height - 1 - e.y.toInt()
            requestRender()
            return true
        }

        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean {
            if (!scale.isInProgress) {
                val c = scene.camera
                setCamera(c.copy(azimuth = c.azimuth - dx * 2f * PI.toFloat() / width.coerceAtLeast(1),
                    pan = c.pan + dy * 2f / height.coerceAtLeast(1)), true)
            }
            return true
        }
    })

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 24, 0)
        preserveEGLContextOnPause = false
        setRenderer(scene)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun pose(pose: RigPose18, amount: Float = 1f) {
        val next = PoseFrame18(pose, amount.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f)
        if (next != scene.pose) {
            scene.pose = next
            requestRender()
        }
    }

    fun flex(amount: Float, alternate: Boolean) = pose(if (alternate) RigPose18.CURL_LEFT else RigPose18.CURL_BOTH, amount)

    fun restoreCamera(camera: BodyCamera18) = setCamera(camera, false)
    fun observeCamera(observer: ((BodyCamera18) -> Unit)?) { cameraObserver = observer }
    fun observeStatus(observer: ((BodyModelStatus18) -> Unit)?) {
        statusObserver = observer
        observer?.invoke(scene.status)
    }
    fun observeMetrics(observer: ((RigFrameStats18) -> Unit)?) {
        metricObserver = observer
        scene.collectMetrics = observer != null
    }

    fun reset() = setCamera(BodyCamera18(), true)
    fun turn() = rotateBy(PI.toFloat())
    fun rotateBy(radians: Float) = setCamera(scene.camera.copy(azimuth = scene.camera.azimuth + radians), true)
    fun zoom(factor: Float) = setCamera(scene.camera.copy(zoom = scene.camera.zoom * factor), true)

    fun focus(group: Muscle) {
        val fromBack = group in setOf(Muscle.BACK, Muscle.LATS, Muscle.TRAPS, Muscle.LOWER, Muscle.HAMS, Muscle.CALVES, Muscle.GLUTES)
        val y = scene.focusHeight[group] ?: 8572f
        val scale = 1.85f
        setCamera(BodyCamera18(if (fromBack) PI.toFloat() else 0f, scale, -(y - 8572f) / 8900f * scale), true)
    }

    fun paint(model: PaintState) {
        if (scene.state != model) {
            scene.state = model
            requestRender()
        }
    }

    /** Called by Compose on removal; GLSurfaceView detach also destroys the owning EGL context. */
    fun release() {
        if (disposed) return
        disposed = true
        cameraObserver = null
        statusObserver = null
        metricObserver = null
        queueEvent { scene.release() }
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(e.actionMasked != MotionEvent.ACTION_UP &&
            e.actionMasked != MotionEvent.ACTION_CANCEL)
        scale.onTouchEvent(e)
        gesture.onTouchEvent(e)
        return true
    }
}

data class PaintState(
    val mode: Int = 0,
    val active: Muscle? = null,
    val load: Map<Muscle, Double> = emptyMap(),
    val scores: Map<Muscle, Grade> = emptyMap(),
    val recovery: Map<Muscle, RecoveryEstimate13> = emptyMap(),
)

internal data class PoseFrame18(val pose: RigPose18 = RigPose18.NEUTRAL, val amount: Float = 0f)

private class Scene(
    val ctx: Context, val onPick: (Muscle) -> Unit,
    val onStatus: (BodyModelStatus18) -> Unit, val onMetrics: (RigFrameStats18) -> Unit,
) : GLSurfaceView.Renderer {
    @Volatile var camera = BodyCamera18()
    @Volatile var pose = PoseFrame18()
    @Volatile var pick: Pair<Int, Int>? = null
    @Volatile var state = PaintState()
    @Volatile var status = BodyModelStatus18.LOADING
        private set
    @Volatile var focusHeight: Map<Muscle, Float> = emptyMap()
        private set
    @Volatile var collectMetrics = false
    private val frames = ArrayDeque<Long>()
    private var started = 0L
    private var firstSubmitted: Long? = null
    private var framesSinceReport = 0
    private var w = 1
    private var h = 1
    private var program = 0
    private var vertexBuffer = 0
    private var weightBuffer = 0
    private var lodBuffer = 0
    private var transform = 0
    private var tint = 0
    private var flags = 0
    private var morph = 0
    private var skin = 0
    private var hasRig = 0
    private var rig: Rig18? = null
    private var renderedPose: PoseFrame18? = null
    private val pickPixel = ByteBuffer.allocateDirect(4)
    private data class Drawable(val data: RigRenderAssets18.Mesh, val vao: Int,
        val farVao: Int = 0, val farOffset: Int = 0, val farCount: Int = 0)
    private val drawables = mutableListOf<Drawable>()
    private val allocatedVaos = mutableListOf<Int>()

    private fun shader(type: Int, source: String): Int {
        val handle = glCreateShader(type)
        try {
            glShaderSource(handle, source)
            glCompileShader(handle)
            val ok = IntArray(1)
            glGetShaderiv(handle, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { glGetShaderInfoLog(handle) }
            return handle
        } catch (e: Exception) {
            glDeleteShader(handle)
            throw e
        }
    }

    private fun bytes(name: String, maxSize: Int): ByteArray = ctx.assets.open(name).use {
        it.readNBytes(maxSize + 1).also { b -> require(b.size <= maxSize) }
    }
    private fun text(name: String, maxSize: Int) = bytes(name, maxSize).toString(Charsets.UTF_8)

    private fun report(s: BodyModelStatus18) {
        status = s
        onStatus(s)
    }

    private fun upload(data: ByteBuffer): Int {
        val ids = IntArray(1)
        glGenBuffers(1, ids, 0)
        glBindBuffer(GL_ARRAY_BUFFER, ids[0])
        glBufferData(GL_ARRAY_BUFFER, data.remaining(), data, GL_STATIC_DRAW)
        if (glGetError() != GL_NO_ERROR) {
            glDeleteBuffers(1, ids, 0)
            error("Could not upload body geometry")
        }
        return ids[0]
    }

    private fun attributes(m: RigRenderAssets18.Mesh, weightsOffset: Int?, elements: Int): Int {
        val ids = IntArray(1)
        glGenVertexArrays(1, ids, 0)
        allocatedVaos.add(ids[0])
        glBindVertexArray(ids[0])
        glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer)
        glVertexAttribPointer(0, 3, GL_SHORT, false, 8, m.pos)
        glVertexAttribPointer(1, 3, GL_BYTE, true, 4, m.normal)
        glVertexAttribPointer(2, 4, GL_UNSIGNED_BYTE, true, 4, m.color)
        repeat(3) { glEnableVertexAttribArray(it) }
        if (weightsOffset != null) {
            glBindBuffer(GL_ARRAY_BUFFER, weightBuffer)
            glVertexAttribPointer(3, 2, GL_UNSIGNED_BYTE, false, 4, weightsOffset)
            glVertexAttribPointer(4, 2, GL_UNSIGNED_BYTE, true, 4, weightsOffset + 2)
            glEnableVertexAttribArray(3)
            glEnableVertexAttribArray(4)
        }
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, elements)
        glBindVertexArray(0)
        return ids[0]
    }

    override fun onSurfaceCreated(gl: GL10?, cfg: EGLConfig?) {
        // Context recreation: old handles belong to a dead context and must not be deleted here.
        program = 0; vertexBuffer = 0; weightBuffer = 0; lodBuffer = 0
        allocatedVaos.clear(); drawables.clear(); rig = null; renderedPose = null
        focusHeight = emptyMap()
        frames.clear(); firstSubmitted = null; framesSinceReport = 0; started = System.nanoTime()
        report(BodyModelStatus18.LOADING)
        try {
            val base = RigRenderAssets18.base(bytes("ecorche.glb", RigRenderAssets18.SOURCE_SIZE))
            val binding = runCatching {
                RigRenderAssets18.binding(text("rig/rig18.json", 500000),
                    bytes("rig/weights.bin", RigRenderAssets18.VERTICES * 4), base.meshes)
            }.getOrNull()
            val lod = runCatching {
                RigRenderAssets18.simplified(text("rig/lod18.json", 500000), bytes("rig/lod18.bin", 6_000_000), base.meshes, binding?.sha256)
            }.getOrNull()
            val vert = shader(GL_VERTEX_SHADER, VERT)
            try {
                val frag = shader(GL_FRAGMENT_SHADER, FRAG)
                try {
                    program = glCreateProgram()
                    glAttachShader(program, vert)
                    glAttachShader(program, frag)
                    glLinkProgram(program)
                    val ok = IntArray(1)
                    glGetProgramiv(program, GL_LINK_STATUS, ok, 0)
                    check(ok[0] != 0) { glGetProgramInfoLog(program) }
                } finally { glDeleteShader(frag) }
            } finally { glDeleteShader(vert) }
            glUseProgram(program)
            transform = glGetUniformLocation(program, "u")
            tint = glGetUniformLocation(program, "tint")
            flags = glGetUniformLocation(program, "flags")
            morph = glGetUniformLocation(program, "morph")
            skin = glGetUniformLocation(program, "joints[0]")
            hasRig = glGetUniformLocation(program, "useRig")
            check(skin >= 0 && hasRig >= 0)
            vertexBuffer = upload(base.geometry)
            if (binding != null) {
                weightBuffer = runCatching { upload(binding.weights) }.getOrDefault(0)
                if (weightBuffer != 0) rig = binding.rig
            }
            if (lod != null) lodBuffer = runCatching { upload(lod.geometry) }.getOrDefault(0)
            for ((i, mesh) in base.meshes.withIndex()) {
                val offset = binding?.meshOffsets?.get(i)?.takeIf { weightBuffer != 0 }
                val primary = attributes(mesh, offset, vertexBuffer)
                val far = lod?.mesh?.get(mesh.name)?.takeIf { lodBuffer != 0 }
                drawables += if (far != null) Drawable(mesh, primary, attributes(mesh, offset, lodBuffer), far.offset, far.count)
                    else Drawable(mesh, primary)
            }
            check(glGetError() == GL_NO_ERROR)
            glEnable(GL_DEPTH_TEST)
            glDisable(GL_DITHER)
            focusHeight = base.meshes.filter { it.group != null }.groupBy { requireNotNull(it.group) }
                .mapValues { (_, meshes) -> meshes.map { it.center.y }.average().toFloat() }
            report(if (rig != null) BodyModelStatus18.READY else BodyModelStatus18.STATIC_FALLBACK)
        } catch (_: Exception) {
            release()
            report(BodyModelStatus18.UNAVAILABLE)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        w = width.coerceAtLeast(1)
        h = height.coerceAtLeast(1)
        glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (program == 0) {
            glClearColor(.064f, .062f, .099f, 1f)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            return
        }
        val begin = System.nanoTime()
        val s = state
        val camera = camera
        val requestedPose = pose
        val skeleton = rig
        glUseProgram(program)
        glUniform4f(transform, cos(camera.azimuth), sin(camera.azimuth), camera.zoom * h / w, camera.zoom)
        glUniform1i(hasRig, if (skeleton == null) 0 else 1)
        if (skeleton != null && renderedPose != requestedPose) {
            glUniformMatrix4fv(skin, Rig18.JOINT_COUNT, false, skeleton.palette(requestedPose.pose, requestedPose.amount), 0)
            renderedPose = requestedPose
        }
        // Picking and normal draw must select the same index buffer and use identical vertex transforms.
        val far = camera.zoom <= 1.1f && requestedPose.amount == 0f
        fun draw(picking: Boolean) {
            glClearColor(if (picking) 0f else .064f, .062f, .099f, 1f)
            glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            for (row in drawables) {
                val m = row.data
                val id = m.group?.ordinal?.plus(1) ?: 0
                val selected = m.group != null && m.group == s.active
                val load = m.group?.let { s.load[it] } ?: 0.0
                val grade = m.group?.let { s.scores[it] }
                val growth = if (!m.bone && skeleton != null && s.mode == 4 && grade != null) grade.rp / 2099f else 0f
                glUniform4f(morph, m.center.x, m.center.y, m.center.z, growth.coerceIn(0f, 1f))
                glUniform4f(flags, camera.pan, if (picking) 1f else 0f, id / 255f, if (selected) 1f else 0f)
                if (!picking) when {
                    selected && s.mode != 0 && s.mode != 2 -> glUniform4f(tint, .78f, .73f, 1f, 1f)
                    s.mode == 1 -> glUniform4f(tint, 0f, 0f, 0f, 0f)
                    s.mode == 3 && load > 0 -> glUniform4f(tint, .50f + min(load.toFloat() / 16, .45f), .25f, .91f, 1f)
                    s.mode == 0 && m.group != null -> {
                        val c = rankTint(grade?.rp)
                        glUniform4f(tint, c.red, c.green, c.blue, 1f)
                    }
                    s.mode == 2 && m.group != null -> {
                        val c = recoveryTint(s.recovery[m.group])
                        glUniform4f(tint, c.red, c.green, c.blue, 1f)
                    }
                    m.bone -> glUniform4f(tint, .32f, .31f, .35f, 1f)
                    else -> glUniform4f(tint, .66f, .65f, .71f, 1f)
                }
                val use = far && row.farVao != 0
                glBindVertexArray(if (use) row.farVao else row.vao)
                glDrawElements(GL_TRIANGLES, if (use) row.farCount else m.count, GL_UNSIGNED_SHORT,
                    if (use) row.farOffset else m.indices)
            }
            glBindVertexArray(0)
        }
        pick?.let { (x, yy) ->
            pick = null
            if (x in 0 until w && yy in 0 until h) {
                draw(true)
                pickPixel.clear()
                glReadPixels(x, yy, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pickPixel)
                Muscle.entries.getOrNull((pickPixel.get(0).toInt() and 255) - 1)?.let(onPick)
            }
        }
        draw(false)
        val done = System.nanoTime()
        if (firstSubmitted == null) firstSubmitted = done
        if (collectMetrics) {
            if (frames.size == 120) frames.removeFirst()
            frames.addLast(done - begin)
            if (++framesSinceReport >= 30 || frames.size == 1) {
                framesSinceReport = 0
                RigMetrics18.summarize(frames.toList(), started, firstSubmitted)?.let(onMetrics)
            }
        }
    }

    fun release() {
        val vaos = allocatedVaos.toIntArray()
        if (vaos.isNotEmpty()) glDeleteVertexArrays(vaos.size, vaos, 0)
        allocatedVaos.clear()
        val buffers = intArrayOf(vertexBuffer, weightBuffer, lodBuffer).filter { it != 0 }.toIntArray()
        if (buffers.isNotEmpty()) glDeleteBuffers(buffers.size, buffers, 0)
        if (program != 0) glDeleteProgram(program)
        program = 0; vertexBuffer = 0; weightBuffer = 0; lodBuffer = 0
        drawables.clear(); rig = null; renderedPose = null
    }

    companion object {
        private const val VERT = """#version 300 es
precision highp float;
layout(location=0) in vec3 pos;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 color;
layout(location=3) in vec2 jointId;
layout(location=4) in vec2 jointWeight;
uniform vec4 u,flags,morph;
uniform mat4 joints[15];
uniform int useRig;
out vec3 N,C;
void main() {
    mat3 rot=mat3(u.x,0.,-u.y,0.,1.,0.,u.y,0.,u.x);
    vec3 p=pos;
    vec3 n=normal;
    if(useRig==1) {
        float ratio=clamp(2.*max(jointWeight.x,jointWeight.y)-1.,0.,1.);
        vec3 radial=vec3(pos.x-morph.x,0.,pos.z-morph.z);
        p+=radial*(0.06*morph.w*ratio);
        mat4 first=joints[int(jointId.x)];
        mat4 second=joints[int(jointId.y)];
        p=(first*vec4(p,1.)*jointWeight.x+second*vec4(p,1.)*jointWeight.y).xyz;
        n=mat3(first)*normal*jointWeight.x+mat3(second)*normal*jointWeight.y;
    }
    p=rot*((p-vec3(0.,8572.,0.))/8900.);
    gl_Position=vec4(p.x*u.z,p.y*u.w+flags.x,-p.z,1.);
    N=rot*n; C=color.rgb;
}"""
        private const val FRAG = """#version 300 es
precision highp float;
in vec3 N,C;
uniform vec4 tint,flags;
out vec4 pixel;
void main() {
    if(flags.y>0.5) { pixel=vec4(flags.z,0.,0.,1.); return; }
    vec3 n=length(N)>0.0001?normalize(N):vec3(0.,0.,1.);
    float key=max(dot(n,normalize(vec3(-.46,.6,.85))),0.);
    float fill=max(dot(n,normalize(vec3(.76,.1,.5))),0.);
    float edge=pow(1.-abs(n.z),2.);
    float shine=pow(max(dot(n,normalize(vec3(-.24,.38,.95))),0.),16.);
    vec3 base=mix(C,tint.rgb*clamp(C.r*1.42,.38,1.),tint.a);
    vec3 lit=base*(.28+.69*key+.22*fill)+vec3(.16)*shine;
    pixel=vec4(lit+edge*(vec3(.32,.17,.44)+flags.w*.35),1.);
}"""
    }
}