package dev.rankedgym

import kotlin.math.cos
import kotlin.math.sin

/** Local generic geometry, no brands or borrowed assets. Size is in the source GLB units. */
object TechniqueDumbbell19 {
    const val SIDES = 16
    const val HANDLE_RADIUS = 110f
    const val HANDLE_LENGTH = 1450f
    const val HEAD_RADIUS = 345f
    const val HEAD_DEPTH = 210f

    /** Vertex positions are in bind space; the same hand-joint skin matrix moves the handle and heads. */
    fun vertices(grip: Grip19): FloatArray {
        val axis = grip.axis.unit()
        val first = axis.cross(RigVector18(0f, 0f, 1f)).unit()
        val second = axis.cross(first).unit()
        val list = ArrayList<Float>(SIDES * 3 * 12 * 6)
        fun vertex(p: RigVector18, normal: RigVector18) {
            list.add(p.x); list.add(p.y); list.add(p.z)
            list.add(normal.x); list.add(normal.y); list.add(normal.z)
        }
        fun cylinder(start: Float, end: Float, radius: Float) {
            val from = grip.center + axis * start
            val to = grip.center + axis * end
            val capFrom = axis * -1f
            for (i in 0 until SIDES) {
                val a = (2.0 * Math.PI * i / SIDES).toFloat()
                val b = (2.0 * Math.PI * (i + 1) / SIDES).toFloat()
                val n1 = first * cos(a) + second * sin(a)
                val n2 = first * cos(b) + second * sin(b)
                val a0 = from + n1 * radius
                val b0 = from + n2 * radius
                val a1 = to + n1 * radius
                val b1 = to + n2 * radius
                vertex(a0, n1); vertex(b0, n2); vertex(b1, n2)
                vertex(a0, n1); vertex(b1, n2); vertex(a1, n1)
                vertex(from, capFrom); vertex(b0, capFrom); vertex(a0, capFrom)
                vertex(to, axis); vertex(a1, axis); vertex(b1, axis)
            }
        }
        val half = HANDLE_LENGTH / 2f
        cylinder(-half, half, HANDLE_RADIUS)
        cylinder(-half - HEAD_DEPTH, -half, HEAD_RADIUS)
        cylinder(half, half + HEAD_DEPTH, HEAD_RADIUS)
        return list.toFloatArray()
    }

    private fun RigVector18.cross(v: RigVector18) =
        RigVector18(y * v.z - z * v.y, z * v.x - x * v.z, x * v.y - y * v.x)
}