package dev.rankedgym

import android.app.ActivityManager
import android.content.Context
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin
import org.json.JSONObject

/** Only exact, local prototype clips. The atlas controls playback and owns text fallback. */
@Composable
fun RigTechnique19(
    clip: TechniqueClip19, frame: Float, azimuth: Float, highlighted: Boolean, onBroken: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val failed by rememberUpdatedState(onBroken)
    var surface by remember { mutableStateOf<TechniqueView19?>(null) }
    val supported = remember(context) {
        ((context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x00030000
    }
    if (!supported || clip19(clip.movementId) != clip) {
        LaunchedEffect(clip.movementId) { failed() }
        return
    }
    val content = tr("Непроверенный 3D-показ движения", "Unreviewed 3D movement demonstration")
    key(clip.movementId) {
        AndroidView(factory = { c -> TechniqueView19(c, clip) { failed() }.also { surface = it } },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = content },
            onRelease = { view -> if (surface === view) surface = null; view.release() },
            update = { it.render(PoseInput19(clip, frame, azimuth, highlighted)) })
    }
    DisposableEffect(owner, surface) {
        val view = surface
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) view?.onResume()
            if (event == Lifecycle.Event.ON_PAUSE) view?.onPause()
        }
        owner.lifecycle.addObserver(observer)
        if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view?.onResume() else view?.onPause()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

private data class PoseInput19(val clip: TechniqueClip19, val fraction: Float, val azimuth: Float, val highlighted: Boolean)
private class TechniqueView19(context: Context, clip: TechniqueClip19, failure: () -> Unit) : GLSurfaceView(context) {
    private var released = false
    private val renderer19 = TechniqueRenderer19(context.applicationContext, clip) { post { if (!released) failure() } }
    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 24, 0)
        preserveEGLContextOnPause = false
        setRenderer(renderer19)
        renderMode = RENDERMODE_WHEN_DIRTY
    }
    fun render(request: PoseInput19) {
        if (renderer19.input == request) return
        renderer19.input = request
        requestRender()
    }
    fun release() {
        if (released) return
        released = true
        queueEvent { renderer19.destroy() }
    }
}

private class TechniqueRenderer19(private val context: Context, private val ownedClip: TechniqueClip19, val onBroken: () -> Unit) : GLSurfaceView.Renderer {
    @Volatile var input: PoseInput19? = null
    private var width = 1
    private var height = 1
    private var program = 0
    private var paletteUniform = -1
    private var transformUniform = -1
    private var colourUniform = -1
    private var propUniform = -1
    private var digitUniform = -1
    private var localMatUniform = -1
    private var worldUniform = -1
    private var cameraUniform = -1
    private var plantUniform = -1
    private data class Part(
        val mesh: RigRenderAssets18.Mesh,
        val vao: Int,
        val digit: FloatArray? = null,
    )
    private data class Implement(val vao: Int, val vertices: Int, val joint: Int)
    private val parts = mutableListOf<Part>()
    private val equipment = mutableListOf<Implement>()
    private val buffers = mutableListOf<Int>()
    private val vaos = mutableListOf<Int>()
    private var skeleton: Rig18? = null
    private var joints = emptyList<RigJoint18>()
    private var lastFrame: Pair<String, Float>? = null
    private var worldPropMatrix: FloatArray? = null
    private var cableCylinder: Implement? = null
    private var cableBox: Implement? = null
    private var cableStaticBoxes = emptyList<FloatArray>()
    private var cableStaticRollers = emptyList<FloatArray>()
    private var cableDynamic = emptyList<FloatArray>()

    private fun read(name: String, limit: Int): ByteArray = context.assets.open(name).use {
        it.readNBytes(limit + 1).also { b -> require(b.size <= limit) }
    }

    private fun upload(buffer: ByteBuffer): Int {
        val index = IntArray(1)
        glGenBuffers(1, index, 0)
        buffers += index[0]
        glBindBuffer(GL_ARRAY_BUFFER, index[0])
        glBufferData(GL_ARRAY_BUFFER, buffer.remaining(), buffer, GL_STATIC_DRAW)
        check(glGetError() == GL_NO_ERROR)
        return index[0]
    }

    private inline fun withVao(attributes: () -> Unit): Int {
        val v = IntArray(1)
        glGenVertexArrays(1, v, 0)
        vaos += v[0]
        glBindVertexArray(v[0])
        attributes()
        glBindVertexArray(0)
        return v[0]
    }

    private fun shader(which: Int, code: String): Int {
        val handle = glCreateShader(which)
        glShaderSource(handle, code)
        glCompileShader(handle)
        val ok = IntArray(1)
        glGetShaderiv(handle, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = glGetShaderInfoLog(handle)
            glDeleteShader(handle)
            error(log)
        }
        return handle
    }

    private fun propBuffer(vertices: FloatArray, sourceJoint: Int): Implement {
        check(vertices.isNotEmpty() && vertices.size % 18 == 0)
        val data = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder())
        data.asFloatBuffer().put(vertices)
        val buffer = upload(data)
        val vao = withVao {
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
            glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
            glEnableVertexAttribArray(0)
            glEnableVertexAttribArray(1)
        }
        return Implement(vao, vertices.size / 6, sourceJoint)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = 0; buffers.clear(); vaos.clear(); parts.clear(); equipment.clear(); lastFrame = null
        try {
            val model = RigRenderAssets18.base(read("ecorche.glb", RigRenderAssets18.SOURCE_SIZE))
            val metadata = read("rig/rig18.json", 500000).toString(Charsets.UTF_8)
            val binding = RigRenderAssets18.binding(metadata, read("rig/weights.bin", RigRenderAssets18.VERTICES * 4), model.meshes)
            val array = JSONObject(metadata).getJSONArray("joints")
            joints = (0 until array.length()).map { i ->
                val a = array.getJSONObject(i); val p = a.getJSONArray("pivot")
                RigJoint18(a.getString("id"), a.getInt("parent"), p.getDouble(0).toFloat(),
                    p.getDouble(1).toFloat(), p.getDouble(2).toFloat())
            }
            skeleton = binding.rig
            val digits = when (ownedClip.equipment) {
                "D" -> TechniqueGripGeometry19.build(model)
                "B","C" -> TechniqueGripGeometry19.buildLocal(model, TechniqueBarbell19::fingerAngles)
                else -> emptyMap()
            }
            val vert = shader(GL_VERTEX_SHADER, VERT)
            try {
                val frag = shader(GL_FRAGMENT_SHADER, FRAG)
                try {
                    program = glCreateProgram()
                    glAttachShader(program, vert); glAttachShader(program, frag); glLinkProgram(program)
                    val ok = IntArray(1)
                    glGetProgramiv(program, GL_LINK_STATUS, ok, 0)
                    check(ok[0] == 1) { glGetProgramInfoLog(program) }
                } finally { glDeleteShader(frag) }
            } finally { glDeleteShader(vert) }
            glUseProgram(program)
            paletteUniform = glGetUniformLocation(program, "skin[0]")
            transformUniform = glGetUniformLocation(program, "view")
            colourUniform = glGetUniformLocation(program, "tint")
            propUniform = glGetUniformLocation(program, "propJoint")
            digitUniform = glGetUniformLocation(program, "digit")
            localMatUniform = glGetUniformLocation(program, "preSkin")
            worldUniform = glGetUniformLocation(program, "worldProp")
            cameraUniform = glGetUniformLocation(program, "camera")
            plantUniform = glGetUniformLocation(program, "plantFeet")
            check(paletteUniform >= 0 && localMatUniform >= 0 && worldUniform >= 0 && cameraUniform >= 0 && plantUniform >= 0)
            val bodyBuffer = upload(model.geometry)
            val weights = upload(binding.weights)
            for ((i, mesh) in model.meshes.withIndex()) {
                val vao = withVao {
                    glBindBuffer(GL_ARRAY_BUFFER, bodyBuffer)
                    glVertexAttribPointer(0, 3, GL_SHORT, false, 8, mesh.pos)
                    glVertexAttribPointer(1, 3, GL_BYTE, true, 4, mesh.normal)
                    glVertexAttribPointer(2, 4, GL_UNSIGNED_BYTE, true, 4, mesh.color)
                    glBindBuffer(GL_ARRAY_BUFFER, weights)
                    glVertexAttribPointer(3, 2, GL_UNSIGNED_BYTE, false, 4, binding.meshOffsets[i])
                    glVertexAttribPointer(4, 2, GL_UNSIGNED_BYTE, true, 4, binding.meshOffsets[i] + 2)
                    (0..4).forEach { glEnableVertexAttribArray(it) }
                    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, bodyBuffer)
                }
                parts += Part(mesh, vao, digits[mesh.name])
            }
            when (ownedClip.equipment) {
                "D" -> for (grip in TechniqueRig19.grips) {
                    equipment += propBuffer(TechniqueDumbbell19.vertices(grip), grip.joint)
                }
                "B" -> equipment += propBuffer(TechniqueBarbell19.vertices(), -2)
                "C" -> {
                    cableCylinder = propBuffer(TechniqueWorldProps19.cylinderVertices(), -2)
                    cableBox = propBuffer(TechniqueWorldProps19.boxVertices(), -2)
                    val stand = TechniqueLowCable19.stand
                    cableStaticBoxes = listOf(stand.base,stand.post,stand.cheekLeft,stand.cheekRight)
                        .map { TechniqueWorldProps19.boxModel(it.center,it.halfExtent) }
                    cableStaticRollers = listOf(stand.sheave,stand.axle,stand.flangeLeft,stand.flangeRight)
                        .map(::cableCylinderModel19)
                }
            }
            val expectedProps = when (ownedClip.equipment) { "D" -> 2; "B" -> 1; else -> 0 }
            check(glGetError() == GL_NO_ERROR && equipment.size == expectedProps)
            glEnable(GL_DEPTH_TEST)
        } catch (_: Exception) {
            destroy()
            onBroken()
        }
    }

    private fun cableCylinderModel19(part: TechniqueCableCylinder19) =
        TechniqueWorldProps19.cylinderModel(part.from,part.to,part.radius)

    private fun drawWorld19(implement: Implement, matrix: FloatArray) {
        glUniform1i(propUniform,-2)
        glUniformMatrix4fv(worldUniform,1,false,matrix,0)
        glBindVertexArray(implement.vao)
        glDrawArrays(GL_TRIANGLES,0,implement.vertices)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1); height = h.coerceAtLeast(1)
        glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        glClearColor(.064f, .062f, .099f, 1f)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        val rig = skeleton ?: return
        val req = input ?: return
        if (program == 0) return
        glUseProgram(program)
        val phase = req.fraction.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        val angle = req.azimuth.takeIf(Float::isFinite) ?: 0f
        if (req.clip != ownedClip) return
        val squat = req.clip.movementId == TechniqueSquat19.MOVEMENT_ID
        val cable = req.clip.movementId == TechniqueLowCable19.MOVEMENT_ID
        val wideFrame = squat || cable
        val scale = if (wideFrame) 1f else 1.18f
        glUniform4f(transformUniform, cos(angle), sin(angle), scale * height / width, scale)
        val cameraSpan = when {
            squat -> maxOf(9500f, 7850f * height / width)
            cable -> maxOf(9800f, 8500f * height / width)
            else -> 8900f
        }
        glUniform4f(cameraUniform, if (wideFrame) 8600f else 10500f, cameraSpan,
            if (cable) 3900f else 0f, if (cable) 11000f else cameraSpan)
        if (lastFrame != (req.clip.movementId to phase)) {
            val palette = try {
                when {
                    squat -> TechniqueSquat19.sample(phase, joints)
                    cable -> TechniqueBarbell19.sample(rig, phase).let {
                        val m = it.worldModel
                        val bar = TechniqueCableBarFrame19(RigVector18(m[12],m[13],m[14]),RigVector18(m[0],m[1],m[2]))
                        val handle = requireNotNull(TechniqueLowCable19.handle(bar))
                        val live = requireNotNull(TechniqueLowCable19.frame(bar))
                        cableDynamic = listOf(handle,live.centerSwivel,live.tautLine).map(::cableCylinderModel19)
                        it.palette
                    }
                    req.clip.equipment == "B" -> TechniqueBarbell19.sample(rig, phase).let {
                        worldPropMatrix = it.worldModel
                        it.palette
                    }
                    else -> TechniqueRig19.sample(req.clip, phase, rig, joints).palette
                }
            } catch (_: Exception) {
                onBroken()
                return
            }
            glUniformMatrix4fv(paletteUniform, Rig18.JOINT_COUNT, false, palette, 0)
            lastFrame = req.clip.movementId to phase
        }
        glUniform1i(propUniform, -1)
        for (part in parts) {
            glUniform1i(plantUniform, if (squat && !part.mesh.bone) 1 else 0)
            glUniform1i(digitUniform, if (part.digit == null) 0 else 1)
            part.digit?.let { glUniformMatrix4fv(localMatUniform, 1, false, it, 0) }
            when {
                req.highlighted && part.mesh.group == req.clip.muscle -> glUniform4f(colourUniform,.77f,.59f,.99f,.83f)
                part.mesh.bone -> glUniform4f(colourUniform,.71f,.69f,.80f,.33f)
                else -> glUniform4f(colourUniform,.57f,.50f,.60f,.25f)
            }
            glBindVertexArray(part.vao)
            glDrawElements(GL_TRIANGLES, part.mesh.count, GL_UNSIGNED_SHORT, part.mesh.indices)
        }
        glUniform1i(digitUniform, 0)
        glUniform4f(colourUniform, .46f, .70f, .83f, 1f)
        // Shared depth buffer: hands and implements can occlude each other naturally.
        for (prop in equipment) {
            if (prop.joint == -2) {
                val world = worldPropMatrix ?: continue
                glUniformMatrix4fv(worldUniform, 1, false, world, 0)
            }
            glUniform1i(propUniform, prop.joint)
            glBindVertexArray(prop.vao)
            glDrawArrays(GL_TRIANGLES, 0, prop.vertices)
        }
        if (cable) {
            val box = cableBox
            val cylinder = cableCylinder
            if (box != null && cylinder != null) {
                glUniform4f(colourUniform,.28f,.40f,.53f,1f)
                cableStaticBoxes.forEach { drawWorld19(box,it) }
                cableStaticRollers.forEach { drawWorld19(cylinder,it) }
                cableDynamic.forEachIndexed { i,m ->
                    if (i==2) glUniform4f(colourUniform,.74f,.91f,1f,1f)
                    else glUniform4f(colourUniform,.50f,.73f,.89f,1f)
                    drawWorld19(cylinder,m)
                }
            }
        }
        glBindVertexArray(0)
    }

    fun destroy() {
        if (vaos.isNotEmpty()) glDeleteVertexArrays(vaos.size, vaos.toIntArray(), 0)
        if (buffers.isNotEmpty()) glDeleteBuffers(buffers.size, buffers.toIntArray(), 0)
        if (program != 0) glDeleteProgram(program)
        program = 0; buffers.clear(); vaos.clear(); parts.clear(); equipment.clear()
        skeleton = null; joints = emptyList(); lastFrame = null; worldPropMatrix = null
        cableCylinder=null; cableBox=null; cableStaticBoxes=emptyList(); cableStaticRollers=emptyList(); cableDynamic=emptyList()
    }

    companion object {
        private const val VERT = """#version 300 es
precision highp float;
layout(location=0) in vec3 p;
layout(location=1) in vec3 n;
layout(location=2) in vec4 colour;
layout(location=3) in vec2 joint;
layout(location=4) in vec2 weight;
uniform mat4 skin[15],preSkin,worldProp;
uniform vec4 camera;
uniform vec4 view;
uniform int propJoint,digit,plantFeet;
out vec3 normalOut,baseColour;
void main(){
    vec4 v=vec4(p,1.);
    vec3 n0=n;
    if(digit==1){ v=preSkin*v; n0=mat3(preSkin)*n0; }
    mat4 m=propJoint==-2?worldProp:(propJoint>=0?skin[propJoint]:
        skin[int(joint.x)]*weight.x+skin[int(joint.y)]*weight.y);
    if(plantFeet==1 && propJoint==-1){
        int i=int(joint.x); int j=int(joint.y);
        int shin=(i==10||j==10)?10:((i==13||j==13)?13:-1);
        if(shin>=0){
            float t=smoothstep(820.,1450.,p.y);
            m=skin[shin+1]*(1.-t)+m*t;
        }
    }
    mat3 rot=mat3(view.x,0.,-view.y,0.,1.,0.,view.y,0.,view.x);
    vec3 q=rot*((m*v).xyz-vec3(0.,camera.x,camera.z));
    gl_Position=vec4(q.x*view.z/camera.y,q.y*view.w/camera.y,-q.z/camera.w,1.);
    normalOut=rot*(mat3(m)*n0);
    baseColour=propJoint!=-1?vec3(.68,.80,.88):colour.rgb;
}"""
        private const val FRAG = """#version 300 es
precision highp float;
in vec3 normalOut,baseColour;
uniform vec4 tint;
out vec4 colour;
void main(){
    vec3 n=length(normalOut)>.0001?normalize(normalOut):vec3(0.,0.,1.);
    float k=max(dot(n,normalize(vec3(-.43,.6,.8))),0.);
    float f=max(dot(n,normalize(vec3(.68,.3,.55))),0.);
    colour=vec4(mix(baseColour,tint.rgb,tint.a)*(.34+.52*k+.24*f),1.);
}"""
    }
}