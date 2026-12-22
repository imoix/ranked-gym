package dev.rankedgym

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Bind coordinates are raw source GLB POSITION units (10000 units per metre). */
data class RigJoint18(val id: String, val parent: Int, val x: Float, val y: Float, val z: Float)
data class RigVector18(val x: Float, val y: Float, val z: Float) {
    operator fun plus(v: RigVector18) = RigVector18(x + v.x, y + v.y, z + v.z)
    operator fun minus(v: RigVector18) = RigVector18(x - v.x, y - v.y, z - v.z)
    operator fun times(s: Float) = RigVector18(x * s, y * s, z * s)
    fun dot(v: RigVector18) = x * v.x + y * v.y + z * v.z
    fun length() = sqrt(dot(this))
    fun unit() = if (length() > 0f) this * (1f / length()) else this
}

enum class RigPose18 {
    NEUTRAL, FRONT_DOUBLE_BICEPS, SIDE_CHEST, FRONT_LAT_SPREAD, LEG_CHECK, CURL_LEFT, CURL_BOTH,
}

/** Deterministic experimental skeleton. The mesh, weights and poses are not a clinical model. */
class Rig18(private val joints: List<RigJoint18>) {
    init {
        require(joints.map { it.id } == jointIds && joints.map { it.parent } == expectedParents)
        require(joints.all { j -> listOf(j.x, j.y, j.z).all { it.isFinite() && it in -30000f..30000f } })
    }

    /** Fifteen column-major 4x4 matrices, in rig18.json index order, for glUniformMatrix4fv.
     * Posed global * inverse bind global; no source asset changes and no animation clock. */
    fun palette(pose: RigPose18, amount: Float = 1f): FloatArray {
        val rotations = poseAngles(pose)
        return compute(rotations, amount)
    }

    /** Reference CPU path, for neutral/articulated verification independently of GLES. */
    fun skin(
        source: RigVector18,
        palette: FloatArray,
        first: Int,
        second: Int,
        firstByteWeight: Int,
        secondByteWeight: Int,
    ): RigVector18 = blend(source, palette, first, second, firstByteWeight, secondByteWeight, 1f)

    fun skinNormal(
        source: RigVector18,
        palette: FloatArray,
        first: Int,
        second: Int,
        firstByteWeight: Int,
        secondByteWeight: Int,
    ): RigVector18 = blend(source, palette, first, second, firstByteWeight, secondByteWeight, 0f).unit()

    private fun blend(
        v: RigVector18, p: FloatArray, first: Int, second: Int, w0: Int, w1: Int, w: Float,
    ): RigVector18 {
        require(p.size == JOINT_COUNT * 16 && first in joints.indices && second in joints.indices &&
            w0 in 0..255 && w1 in 0..255 && w0 + w1 == 255)
        fun apply(id: Int): RigVector18 {
            val a = id * 16
            return RigVector18(
                p[a] * v.x + p[a + 4] * v.y + p[a + 8] * v.z + p[a + 12] * w,
                p[a + 1] * v.x + p[a + 5] * v.y + p[a + 9] * v.z + p[a + 13] * w,
                p[a + 2] * v.x + p[a + 6] * v.y + p[a + 10] * v.z + p[a + 14] * w,
            )
        }
        return apply(first) * (w0 / 255f) + apply(second) * (w1 / 255f)
    }

    private fun compute(rotations: Map<String, RigVector18>, amount: Float): FloatArray {
        val result = FloatArray(JOINT_COUNT * 16)
        val value = amount.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        if (value == 0f || rotations.isEmpty()) {
            for (i in joints.indices) identity().copyInto(result, i * 16)
            return result
        }
        val posed = Array(JOINT_COUNT) { identity() }
        for ((i, j) in joints.withIndex()) {
            val parent = joints.getOrNull(j.parent)
            val localOffset = identity().also {
                it[12] = j.x - (parent?.x ?: 0f)
                it[13] = j.y - (parent?.y ?: 0f)
                it[14] = j.z - (parent?.z ?: 0f)
            }
            val angles = rotations[j.id]
            val local = if (angles == null) localOffset else multiply(localOffset, rotation(angles * value))
            posed[i] = if (parent == null) local else multiply(posed[j.parent], local)
            val inverseBind = identity().also { it[12] = -j.x; it[13] = -j.y; it[14] = -j.z }
            multiply(posed[i], inverseBind).copyInto(result, i * 16)
        }
        return result
    }

    companion object {
        const val JOINT_COUNT = 15
        val jointIds = listOf("pelvis", "spine", "head", "upper_arm.L", "forearm.L", "hand.L",
            "upper_arm.R", "forearm.R", "hand.R", "thigh.L", "shin.L", "foot.L",
            "thigh.R", "shin.R", "foot.R")
        private val expectedParents = listOf(-1, 0, 1, 1, 3, 4, 1, 6, 7, 0, 9, 10, 0, 12, 13)

        /** Idle and cancel are neutral; reduced motion returns the selected midpoint without animating.
         * Otherwise [phase] is a single clamped 0→1 event: ease in, hold, return. */
        fun transitionAmount(phase: Float, reducedMotion: Boolean, cancelled: Boolean = false): Float {
            if (cancelled) return 0f
            if (reducedMotion) return 1f
            val t = phase.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            val a = when {
                t < .3f -> t / .3f
                t > .65f -> (1f - t) / .35f
                else -> 1f
            }
            return a * a * (3f - 2f * a)
        }

        /** Modest radial silhouette expansion with a joint blend taper; never scales bone geometry. */
        fun morph(
            p: RigVector18, center: RigVector18, axis: RigVector18,
            rankFraction: Float, dominantWeight: Float, softTissue: Boolean,
        ): RigVector18 {
            if (!softTissue || !rankFraction.isFinite() || !dominantWeight.isFinite()) return p
            val normalAxis = axis.unit()
            val radial = p - center - normalAxis * (p - center).dot(normalAxis)
            val taper = (2f * dominantWeight - 1f).coerceIn(0f, 1f)
            return p + radial * (.06f * rankFraction.coerceIn(0f, 1f) * taper)
        }

        private fun identity() = FloatArray(16) { if (it % 5 == 0) 1f else 0f }
        private fun multiply(a: FloatArray, b: FloatArray) = FloatArray(16) { i ->
            val row = i % 4
            val col = i / 4 * 4
            a[row] * b[col] + a[row + 4] * b[col + 1] +
                a[row + 8] * b[col + 2] + a[row + 12] * b[col + 3]
        }

        private fun rotation(v: RigVector18): FloatArray {
            fun rad(d: Float) = d * (Math.PI / 180.0).toFloat()
            val x = rad(v.x)
            val y = rad(v.y)
            val z = rad(v.z)
            val ax = identity().also {
                it[5] = cos(x); it[6] = sin(x); it[9] = -sin(x); it[10] = cos(x)
            }
            val ay = identity().also {
                it[0] = cos(y); it[2] = -sin(y); it[8] = sin(y); it[10] = cos(y)
            }
            val az = identity().also {
                it[0] = cos(z); it[1] = sin(z); it[4] = -sin(z); it[5] = cos(z)
            }
            return multiply(az, multiply(ay, ax))
        }

        private fun poseAngles(pose: RigPose18): Map<String, RigVector18> {
            fun r(x: Int, y: Int, z: Int) = RigVector18(x.toFloat(), y.toFloat(), z.toFloat())
            // Local angles are illustration values, not physiological limits or exercise prescriptions.
            return when (pose) {
                RigPose18.NEUTRAL -> emptyMap()
                RigPose18.FRONT_DOUBLE_BICEPS -> mapOf(
                    "upper_arm.L" to r(-8, 0, 65), "upper_arm.R" to r(-8, 0, -65),
                    "forearm.L" to r(-32, -16, 67), "forearm.R" to r(-32, 16, -67),
                )
                RigPose18.SIDE_CHEST -> mapOf(
                    "spine" to r(0, 25, 0), "head" to r(0, -20, 0),
                    "upper_arm.L" to r(-30, -14, -8), "forearm.L" to r(-55, 10, -8),
                    "upper_arm.R" to r(-22, 5, -4), "forearm.R" to r(-65, 12, 6),
                    "thigh.L" to r(-12, 0, 3), "shin.L" to r(15, 0, 0),
                )
                RigPose18.FRONT_LAT_SPREAD -> mapOf(
                    "upper_arm.L" to r(-12, -12, 35), "upper_arm.R" to r(-12, 12, -35),
                    "forearm.L" to r(-46, 0, -42), "forearm.R" to r(-46, 0, 42),
                )
                RigPose18.LEG_CHECK -> mapOf(
                    "thigh.L" to r(-34, 1, 4), "shin.L" to r(36, 0, 0), "foot.L" to r(-5, 0, 0),
                    "thigh.R" to r(-5, 0, -4), "shin.R" to r(5, 0, 0),
                )
                RigPose18.CURL_LEFT -> mapOf("forearm.L" to r(-93, 0, 0))
                RigPose18.CURL_BOTH -> mapOf("forearm.L" to r(-93, 0, 0), "forearm.R" to r(-93, 0, 0))
            }
        }
    }
}
