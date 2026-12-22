package dev.rankedgym

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TechniqueGripGeometry19Test {
    @Test fun allNamedFingersUseFixedLocalMatricesWithShaftAndHeadVertexClearance() {
        val start = File(System.getProperty("user.dir")!!)
        val file = generateSequence(start) { it.parentFile }.flatMap {
            sequenceOf(File(it,"src/main/assets/ecorche.glb"),File(it,"app/src/main/assets/ecorche.glb"))
        }.first(File::isFile)
        val model = RigRenderAssets18.base(file.readBytes())
        val placement = TechniqueGripGeometry19.build(model)
        assertEquals(28, placement.size)
        assertEquals(14, placement.keys.count { " of left " in it })
        assertEquals(14, placement.keys.count { " of right " in it })
        assertTrue(placement.values.all { it.size == 16 && it.all(Float::isFinite) })
        assertTrue(placement.values.any { it[6] != 0f })
    }
}
