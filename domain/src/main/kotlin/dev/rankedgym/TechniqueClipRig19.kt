package dev.rankedgym

import kotlin.math.cos
import kotlin.math.sin

data class TechniquePhase19(val start: Float, val ru: String, val en: String)
data class TechniqueClip19(
    val movementId: String,
    val durationMillis: Int,
    val phases: List<TechniquePhase19>,
    val assetRevision: String,
    val equipment: String,
    val muscle: Muscle,
    internal val hammer: Boolean,
)
data class Grip19(val joint: Int, val center: RigVector18, val axis: RigVector18)
data class RigSample19(val palette: FloatArray, val grips: List<Grip19>, val elbowFlex: Float)

private val curlPhases19 = listOf(
    TechniquePhase19(0f, "Исходное положение", "Start"),
    TechniquePhase19(.15f, "Подъём", "Lift"),
    TechniquePhase19(.46f, "Верхняя точка", "Top"),
    TechniquePhase19(.58f, "Опускание", "Lower"),
)
private val clips19 = listOf(
    TechniqueClip19("rg013", 4100, curlPhases19, "barbell-curl-rigid-two-hand-v1", "B", Muscle.BICEPS, false),
    TechniqueClip19("rg014", 4100, curlPhases19, "curl-dumbbells-rig-v1", "D", Muscle.BICEPS, false),
    TechniqueClip19("rg015", 4100, curlPhases19, "hammer-dumbbells-rig-v1", "D", Muscle.BRACHIALIS, true),
    TechniqueClip19(TechniqueLowCable19.MOVEMENT_ID, 4100, curlPhases19, "low-cable-two-hand-v1", "C", Muscle.BICEPS, false),
    TechniqueClip19(TechniqueSquat19.MOVEMENT_ID, TechniqueSquat19.DURATION_MILLIS,
        TechniqueSquat19.phases, TechniqueSquat19.ASSET_REVISION, "W", Muscle.QUADS, false),
).associateBy { it.movementId }

/** No substitute motion or published review status for other catalogue entries. */
fun clip19(movementId: String): TechniqueClip19? = clips19[movementId]

/** Locally authored illustrative curl tracks for exact IDs, with authored palm-space grip anchors.
 * Angles and timing are animation staging, not workout guidance, technique or clinical criteria. */
object TechniqueRig19 {
    val grips = listOf(
        Grip19(5, RigVector18(2570f, 7890f, 925f), RigVector18(1f, .11f, .05f).unit()),
        Grip19(8, RigVector18(-2570f, 7890f, 925f), RigVector18(-1f, .11f, .05f).unit()),
    )

    fun sample(clip: TechniqueClip19, normalized: Float, rig: Rig18, joints: List<RigJoint18>): RigSample19 {
        require(clip.equipment == "D" && clip19(clip.movementId) == clip && joints.map { it.id } == Rig18.jointIds)
        val t = normalized.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        val bend = when {
            t <= .15f || t >= .95f -> 0f
            t < .46f -> smooth19((t - .15f) / .31f)
            t <= .58f -> 1f
            else -> smooth19((.95f - t) / .37f)
        }
        val palette = rig.palette(RigPose18.CURL_BOTH, bend)
        if (clip.hammer) {
            // The anatomically relaxed open-palm asset faces forward. Roll the resting
            // forearm/hand around the elbow→wrist axis toward the neutral/hammer grip.
            for ((elbow, hand, sign) in listOf(Triple(4, 5, 1f), Triple(7, 8, -1f))) {
                val e = joints[elbow].point()
                val w = joints[hand].point()
                val twist = pivotRotation19(e, (w - e).unit(), 82f * sign)
                for (j in elbow..hand) {
                    val offset = j * 16
                    multiply19(palette.copyOfRange(offset, offset + 16), twist).copyInto(palette, offset)
                }
            }
        }
        return RigSample19(palette, grips, bend)
    }

    fun propContact(rig: Rig18, sample: RigSample19, grip: Grip19): RigVector18 =
        rig.skin(grip.center, sample.palette, grip.joint, grip.joint, 255, 0)

    fun digitLocals(finger: List<DigitJoint19>): Map<String, FloatArray> {
        val rotations = hashMapOf<String, FloatArray>()
        for (joint in finger) {
            val hinge = pivotRotation19(joint.center, joint.axis.unit(), joint.degrees)
            rotations[joint.mesh] = joint.parent?.let { multiply19(rotations.getValue(it), hinge) } ?: hinge
        }
        return rotations
    }

    private fun smooth19(t: Float) = t * t * (3f - 2f * t)
    private fun RigJoint18.point() = RigVector18(x, y, z)
}

data class DigitJoint19(val mesh: String, val parent: String?, val center: RigVector18, val axis: RigVector18, val degrees: Float)

internal fun identity19() = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

internal fun multiply19(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
    val row = i % 4
    val col = i / 4 * 4
    a[row] * b[col] + a[row + 4] * b[col + 1] + a[row + 8] * b[col + 2] + a[row + 12] * b[col + 3]
}

internal fun pivotRotation19(c: RigVector18, axis: RigVector18, degrees: Float): FloatArray {
    require(axis.length() in .99f..1.01f)
    val theta = degrees * (Math.PI / 180.0).toFloat()
    val s = sin(theta)
    val k = cos(theta)
    val u = 1f - k
    val (x, y, z) = axis
    return identity19().also { m ->
        m[0] = k + x * x * u; m[1] = y * x * u + z * s; m[2] = z * x * u - y * s
        m[4] = x * y * u - z * s; m[5] = k + y * y * u; m[6] = z * y * u + x * s
        m[8] = x * z * u + y * s; m[9] = y * z * u - x * s; m[10] = k + z * z * u
        m[12] = c.x - (m[0] * c.x + m[4] * c.y + m[8] * c.z)
        m[13] = c.y - (m[1] * c.x + m[5] * c.y + m[9] * c.z)
        m[14] = c.z - (m[2] * c.x + m[6] * c.y + m[10] * c.z)
    }
}