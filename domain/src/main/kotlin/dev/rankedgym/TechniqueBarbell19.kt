package dev.rankedgym

import kotlin.math.cos
import kotlin.math.sin

/** Exact rg013 scene props. Local coordinate +X follows the shared bar's handle. */
data class BarbellFrame19(
    val palette: FloatArray,
    val worldModel: FloatArray,
    val leftContact: RigVector18,
    val rightContact: RigVector18,
    val elbowFlex: Float,
)

object TechniqueBarbell19 {
    const val MOVEMENT_ID = "rg013"
    const val EQUIPMENT = "B"
    const val VERSION = "standing-barbell-curl-rig-v1"
    const val DURATION_MS = 4100
    const val SHAFT_RADIUS = 125f
    const val SHAFT_HALF_LENGTH = 5900f
    const val PLATE_INNER = 5760f
    const val PLATE_OUTER = 6240f
    const val PLATE_RADIUS = 925f
    const val COLLAR_INNER = 5500f
    const val COLLAR_OUTER = PLATE_INNER
    const val COLLAR_RADIUS = 240f
    const val GRIP_HALF_SPAN = 2570f
    const val LEFT_HAND_JOINT = 5
    const val RIGHT_HAND_JOINT = 8
    val LEFT_BIND_CONTACT = RigVector18(GRIP_HALF_SPAN, 7890f, 1075f)
    val RIGHT_BIND_CONTACT = RigVector18(-GRIP_HALF_SPAN, 7890f, 1075f)
    val phases = listOf(
        TechniquePhase19(0f, "Исходное положение", "Start"),
        TechniquePhase19(.15f, "Подъём", "Lift"),
        TechniquePhase19(.46f, "Верхняя точка", "Top"),
        TechniquePhase19(.58f, "Опускание", "Lower"),
    )

    private val digits = listOf(
        listOf(-20f, -45f), listOf(-71f, -29f, -15f), listOf(-71f, -29f, -15f),
        listOf(-62f, -52f, -30f), listOf(-46f, -57f, -19f),
    )
    fun fingerAngles(index: Int): List<Float> = digits[index]

    /** Authored normalized loop evaluation; a neutral/paused frame is still a real rig pose. */
    fun sample(rig: Rig18, fraction: Float): BarbellFrame19 {
        val t = fraction.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        val curve = when {
            t <= .15f || t >= .95f -> 0f
            t in .46f.. .58f -> 1f
            t < .46f -> (t - .15f) / .31f
            else -> (.95f - t) / .37f
        }
        val bend = curve * curve * (3f - 2f * curve)
        val palette = rig.palette(RigPose18.CURL_BOTH, bend)
        val left = rig.skin(LEFT_BIND_CONTACT, palette, LEFT_HAND_JOINT, LEFT_HAND_JOINT, 255, 0)
        val right = rig.skin(RIGHT_BIND_CONTACT, palette, RIGHT_HAND_JOINT, RIGHT_HAND_JOINT, 255, 0)
        val span = left - right
        // A rigid bar must never scale to disguise a mismatched hand separation.
        require(kotlin.math.abs(span.length() - 2f * GRIP_HALF_SPAN) <= 1f)
        val x = span.unit()
        val y = RigVector18(0f,0f,1f).cross(x).unit()
        val z = x.cross(y).unit()
        val center = (left + right) * .5f
        val m = floatArrayOf(x.x,x.y,x.z,0f, y.x,y.y,y.z,0f, z.x,z.y,z.z,0f,
            center.x,center.y,center.z,1f)
        return BarbellFrame19(palette,m,left,right,bend)
    }

    /** Original cylinder-and-disk geometry suitable for one native VBO, with unit vertex normals. */
    fun vertices(): FloatArray {
        val out = ArrayList<Float>(4608)
        fun write(p: RigVector18, n: RigVector18) {
            out.add(p.x); out.add(p.y); out.add(p.z); out.add(n.x); out.add(n.y); out.add(n.z)
        }
        fun cylinder(a: Float, b: Float, radius: Float, faces: Int) {
            for (i in 0 until faces) {
                val t0 = (2 * Math.PI * i / faces).toFloat()
                val t1 = (2 * Math.PI * (i+1) / faces).toFloat()
                val n0=RigVector18(0f,cos(t0),sin(t0)); val n1=RigVector18(0f,cos(t1),sin(t1))
                fun point(ax:Float,n:RigVector18) = RigVector18(ax,n.y*radius,n.z*radius)
                val p0=point(a,n0); val p1=point(a,n1); val p2=point(b,n0); val p3=point(b,n1)
                write(p0,n0); write(p1,n1); write(p3,n1)
                write(p0,n0); write(p3,n1); write(p2,n0)
                val back=RigVector18(-1f,0f,0f); val front=RigVector18(1f,0f,0f)
                write(RigVector18(a,0f,0f),back); write(p1,back); write(p0,back)
                write(RigVector18(b,0f,0f),front); write(p2,front); write(p3,front)
            }
        }
        cylinder(-SHAFT_HALF_LENGTH,SHAFT_HALF_LENGTH,SHAFT_RADIUS,20)
        cylinder(-COLLAR_OUTER,-COLLAR_INNER,COLLAR_RADIUS,20)
        cylinder(COLLAR_INNER,COLLAR_OUTER,COLLAR_RADIUS,20)
        cylinder(-PLATE_OUTER,-PLATE_INNER,PLATE_RADIUS,28)
        cylinder(PLATE_INNER,PLATE_OUTER,PLATE_RADIUS,28)
        return out.toFloatArray()
    }

    private fun RigVector18.cross(v: RigVector18) =
        RigVector18(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x)
}
