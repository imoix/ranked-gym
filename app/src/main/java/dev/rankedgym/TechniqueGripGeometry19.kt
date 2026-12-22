package dev.rankedgym

internal object TechniqueGripGeometry19 {
    /** Derive an illustrative finger curl from the ORIGINAL phalanx and metacarpal regions.
     * The bones are separately authored meshes, so bind local transforms are applied per mesh. */
    internal fun buildLocal(model: RigRenderAssets18.Model, angles: (Int) -> List<Float>): Map<String, FloatArray> {
        val byName = model.meshes.associateBy { it.name }
        val data = model.geometry
        fun anchor(name: String, proximal: Boolean): RigVector18 {
            val m = requireNotNull(byName[name])
            val values = List(m.vertices) { i ->
                val at = m.pos + 8 * i
                RigVector18(data.getShort(at).toFloat(), data.getShort(at + 2).toFloat(), data.getShort(at + 4).toFloat())
            }
            val yMin = values.minOf { it.y }; val yMax = values.maxOf { it.y }
            val sorted = values.filter { if (proximal) it.y >= yMax - .16f * (yMax - yMin)
                else it.y <= yMin + .16f * (yMax - yMin) }
            require(sorted.isNotEmpty())
            fun median(values: List<Float>): Float = values.sorted()[values.size / 2]
            return RigVector18(median(sorted.map { it.x }), median(sorted.map { it.y }), median(sorted.map { it.z }))
        }

        val digits = buildList {
            for (side in listOf("left", "right")) {
                val sideTitle = side.replaceFirstChar { it.uppercase() }
                for ((index, finger) in listOf("thumb", "index finger", "middle finger", "ring finger", "little finger").withIndex()) {
                    val metacarpal = listOf("first", "second", "third", "fourth", "fifth")[index]
                    val parts = (if (index == 0) listOf("Proximal", "Distal") else listOf("Proximal", "Middle", "Distal"))
                        .map { "$it phalanx of $side $finger" }
                    var previous = "$sideTitle $metacarpal metacarpal bone"
                    for ((joint, mesh) in parts.withIndex()) {
                        val center = (anchor(mesh, true) + anchor(previous, false)) * .5f
                        // Flex toward the gripping side; thumb opposition is a small presentation pose.
                        val axis = if (index == 0) RigVector18(.45f, 0f, if (side == "left") .89f else -.89f).unit()
                            else RigVector18(1f, 0f, 0f)
                        val degrees = angles(index)[joint]
                        add(DigitJoint19(mesh, previous.takeIf { joint > 0 }, center, axis, degrees))
                        previous = mesh
                    }
                }
            }
        }
        return TechniqueRig19.digitLocals(digits)
    }

    fun build(model: RigRenderAssets18.Model): Map<String, FloatArray> {
        val byName = model.meshes.associateBy { it.name }
        val data = model.geometry
        val graspAngles = listOf(listOf(-20f, -45f), listOf(-20f, -45f, -17f),
            listOf(-15f, -25f, -19f), listOf(-60f, -38f, -20f), listOf(-45f, -46f, -26f))
        val placement = buildLocal(model) { graspAngles[it] }
        val half = TechniqueDumbbell19.HANDLE_LENGTH / 2f
        val end = half + TechniqueDumbbell19.HEAD_DEPTH
        // Vertex-only clearance check in bind space. The shared rigid hand matrix
        // preserves these distances while posing, but this is not a surface/collision audit.
        for ((name, mat) in placement) {
            val mesh = byName.getValue(name)
            val grip = TechniqueRig19.grips[if (" of left " in name) 0 else 1]
            for (v in 0 until mesh.vertices) {
                val at = mesh.pos + 8 * v
                val x = data.getShort(at).toFloat()
                val y = data.getShort(at + 2).toFloat()
                val z = data.getShort(at + 4).toFloat()
                val offset = RigVector18(
                    mat[0] * x + mat[4] * y + mat[8] * z + mat[12],
                    mat[1] * x + mat[5] * y + mat[9] * z + mat[13],
                    mat[2] * x + mat[6] * y + mat[10] * z + mat[14],
                ) - grip.center
                val along = offset.dot(grip.axis)
                val a = kotlin.math.abs(along)
                val radialSq = (offset - grip.axis * along).let { it.dot(it) }
                if (a <= end) {
                    val radius = if (a <= half) TechniqueDumbbell19.HANDLE_RADIUS else TechniqueDumbbell19.HEAD_RADIUS
                    require(radialSq >= radius * radius) { "Grasp clearance: " + name }
                }
            }
        }
        return placement
    }

}
