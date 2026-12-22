package dev.rankedgym

import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Authored, unloaded rg184 preview on the pinned Écorché/rig18 coordinate system (+Y up, +Z forward).
 * The numbers stage an illustrative loop; they are not a prescription, anatomical norms or a rating.
 */
object TechniqueSquat19 {
    const val MOVEMENT_ID = "rg184"
    const val ASSET_REVISION = "bodyweight-squat-rig-v1"
    const val DURATION_MILLIS = 4400
    val phases = listOf(
        TechniquePhase19(0f, "Исходное положение", "Start"),
        TechniquePhase19(.14f, "Опускание", "Lower"),
        TechniquePhase19(.52f, "Нижняя точка", "Bottom"),
        TechniquePhase19(.62f, "Подъём", "Rise"),
    )

    // GLB POSITION units. Intrinsic foot geometry finishes below the first boundary.
    // The v1 weights otherwise let distal calf tendons (and some intrinsic muscles) slide with the shin.
    const val PLANTED_THROUGH_Y = 820f
    const val ORIGINAL_FROM_Y = 1450f

    /** Use original skinning except on non-bone shin-influenced vertices, where the renderer computes
     * mix(footMatrix, originalSkinMatrix, plantBlend(bindY)). For all skeletal parts use their
     * original rigid weights: the femur, tibia and fibula are not part of the stationary foot.
     */
    fun plantBlend(bindY: Float): Float =
        smooth(((bindY - PLANTED_THROUGH_Y) / (ORIGINAL_FROM_Y - PLANTED_THROUGH_Y)).coerceIn(0f, 1f))

    /** The pelvis follows an authored trajectory; each anchored ankle independently solves the
     * same two-segment constraint using the actual, slightly asymmetric bind lengths.
     * Returns 15 column-major matrices in the same shader contract as [Rig18.palette].
     */
    fun sample(normalized: Float, joints: List<RigJoint18>): FloatArray {
        val rig = Rig18(joints) // Reject missing, reordered or non-finite pivots before doing IK.
        val t = normalized.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        val depth = when {
            t <= .14f || t >= .96f -> 0f
            t < .52f -> smooth((t - .14f) / .38f)
            t <= .62f -> 1f
            else -> smooth((.96f - t) / .34f)
        }
        if (depth == 0f) return rig.palette(RigPose18.NEUTRAL)
        val bind = joints.map { RigVector18(it.x, it.y, it.z) }
        val skin = Array(Rig18.JOINT_COUNT) { identity19() }
        val travel = depth * depth
        val pelvicPitch = pivotRotation19(bind[0], X, 6f * travel)
        skin[0] = multiply19(translation(RigVector18(0f, -2280f * travel, -1450f * travel)), pelvicPitch)
        fun attached(j: Int, axis: RigVector18, degrees: Float) {
            skin[j] = multiply19(skin[joints[j].parent], pivotRotation19(bind[j], axis, degrees))
        }
        attached(1, X, 21f * depth)
        attached(2, X, -11f * depth)
        for ((shoulder, sign) in listOf(3 to 1f, 6 to -1f)) {
            // The arms move forward as a counterbalance, not towards an implement.
            skin[shoulder] = multiply19(skin[1], multiply19(
                pivotRotation19(bind[shoulder], Z, 5f * depth * sign),
                pivotRotation19(bind[shoulder], X, -90f * depth),
            ))
            attached(shoulder + 1, X, -13f * depth)
            skin[shoulder + 2] = skin[shoulder + 1]
        }
        for ((upper, side) in listOf(9 to 1f, 12 to -1f)) {
            val hip = bind[upper]
            val knee = bind[upper + 1]
            val ankle = bind[upper + 2]
            val movedHip = apply(skin[0], hip)
            val movedKnee = solveKnee(hip, knee, ankle, movedHip, depth, side)
            skin[upper] = align(hip, knee, movedHip, movedKnee)
            skin[upper + 1] = align(knee, ankle, movedKnee, ankle)
            // Identity on the *entire* foot in world space, not a compensation on its pivot alone.
        }
        return FloatArray(Rig18.JOINT_COUNT * 16).also { out ->
            skin.forEachIndexed { i, m -> m.copyInto(out, i * 16) }
        }
    }

    private fun solveKnee(
        hip: RigVector18, knee: RigVector18, ankle: RigVector18, movedHip: RigVector18,
        depth: Float, side: Float,
    ): RigVector18 {
        val a = (knee - hip).length()
        val b = (ankle - knee).length()
        val newSpan = ankle - movedHip
        val d = newSpan.length()
        require(d > kotlin.math.abs(a - b) && d < a + b) { "Unreachable squat pivot" }
        val axis = newSpan * (1f / d)
        val base = (ankle - hip).unit()
        fun perpendicular(vector: RigVector18, direction: RigVector18) = vector - direction * vector.dot(direction)
        val neutralPole = perpendicular(knee - hip, base).unit()
        val frontPole = RigVector18(.14f * side, 0f, 1f)
        // Preserve exactly the bind branch as the track begins; shift toward front before the
        // authored travel makes the knee visibly fold, without crossing a pole singularity.
        val blend = depth / (.015f + .985f * depth)
        val pole = perpendicular(neutralPole * (1f - blend) + frontPole * blend, axis).unit()
        require(pole.length() > .99f)
        val offset = ((a * a - b * b + d * d) / (2f * d))
        val height = sqrt((a * a - offset * offset).coerceAtLeast(0f))
        return movedHip + axis * offset + pole * height
    }

    private fun align(
        from: RigVector18, to: RigVector18, movedFrom: RigVector18, movedTo: RigVector18,
    ): FloatArray {
        val a = (to - from).unit()
        val b = (movedTo - movedFrom).unit()
        val axis = RigVector18(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)
        val norm = axis.length()
        val dot = a.dot(b)
        require(norm > 1e-6f || dot > 0f) { "Ambiguous squat segment rotation" }
        val part = if (norm <= 1e-6f) identity19() else pivotRotation19(
            from, axis * (1f / norm), (atan2(norm, dot) * (180.0 / Math.PI)).toFloat(),
        )
        return multiply19(translation(movedFrom - from), part)
    }

    private fun translation(v: RigVector18) = identity19().also { it[12] = v.x; it[13] = v.y; it[14] = v.z }
    private fun apply(m: FloatArray, v: RigVector18) = RigVector18(
        m[0] * v.x + m[4] * v.y + m[8] * v.z + m[12],
        m[1] * v.x + m[5] * v.y + m[9] * v.z + m[13],
        m[2] * v.x + m[6] * v.y + m[10] * v.z + m[14],
    )

    private fun smooth(t: Float): Float = t * t * (3f - 2f * t)
    private val X = RigVector18(1f, 0f, 0f)
    private val Z = RigVector18(0f, 0f, 1f)
}