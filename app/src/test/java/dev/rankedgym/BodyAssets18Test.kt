package dev.rankedgym

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BodyAssets18Test {
    private val assets: File by lazy {
        val root = File(System.getProperty("user.dir")!!)
        generateSequence(root) { it.parentFile }.flatMap { dir ->
            sequenceOf(File(dir, "src/main/assets"), File(dir, "app/src/main/assets"))
        }.first { File(it, "ecorche.glb").isFile && File(it, "rig/rig18.json").isFile }
    }

    @Test fun localSidecarsBindExactlyToOriginalNamedMeshes() {
        val base = RigRenderAssets18.base(File(assets, "ecorche.glb").readBytes())
        assertEquals(634, base.meshes.size)
        assertEquals(486005, base.meshes.sumOf { it.vertices })
        val rig = RigRenderAssets18.binding(File(assets, "rig/rig18.json").readText(),
            File(assets, "rig/weights.bin").readBytes(), base.meshes)
        assertEquals(base.meshes.size, rig.meshOffsets.size)
        assertEquals(486005 * 4, rig.weights.remaining())
        assertTrue(rig.rig.palette(RigPose18.LEG_CHECK).all { it.isFinite() })
    }

    @Test fun invalidFilesFailWithoutReplacingOriginalFallbackModel() {
        val raw = File(assets, "ecorche.glb").readBytes()
        val base = RigRenderAssets18.base(raw)
        val info = File(assets, "rig/rig18.json").readText()
        val data = File(assets, "rig/weights.bin").readBytes()
        data[5] = (data[5].toInt() xor 1).toByte()
        assertThrows(IllegalArgumentException::class.java) { RigRenderAssets18.binding(info, data, base.meshes) }
        assertEquals(634, base.meshes.size)
        assertThrows(IllegalArgumentException::class.java) { RigRenderAssets18.base(raw.copyOf(raw.size - 10)) }
    }

    @Test fun lodIndexLimitsAndIdentityCanBeVerifiedWithoutGles() {
        val m = RigRenderAssets18.base(File(assets, "ecorche.glb").readBytes()).meshes.associateBy { it.name }
        val lod = RigRenderAssets18.simplified(File(assets, "rig/lod18.json").readText(),
            File(assets, "rig/lod18.bin").readBytes(), m.values.toList())
        assertTrue(lod.mesh.isNotEmpty())
        assertTrue(lod.mesh.all { (name, row) -> row.count % 3 == 0 && row.count < m.getValue(name).count })
    }

    @Test fun cameraStateCanBeRestoredBoundedEvenAfterInvalidPinch() {
        assertEquals(BodyCamera18(), BodyCamera18(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN).checked())
        assertEquals(BodyCamera18(0f, 3f, 2f), BodyCamera18(0f, 9f, 50f).checked())
        assertEquals(BodyCamera18(0f, .8f, 0f), BodyCamera18(0f, .05f, .8f).checked())
    }
}
