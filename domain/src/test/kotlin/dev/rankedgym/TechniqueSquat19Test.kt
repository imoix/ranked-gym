package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.sqrt

class TechniqueSquat19Test {
    @Test fun inverseKinematicsClosesBothChainsWithoutStretchOrNonRigidTransforms() {
        val joints = source.joints
        val rig = Rig18(joints)
        fun posed(i: Int, point: Int, p: FloatArray) = rig.skin(joints[point].vector(), p, i, i, 255, 0)
        var previous = joints.map { it.vector() }
        var greatestStep = 0f
        for (frame in 0..1000) {
            val p = TechniqueSquat19.sample(frame / 1000f, joints)
            val points = joints.mapIndexed { i, _ -> posed(i, i, p) }
            assertTrue(p.all(Float::isFinite))
            for (j in joints.indices) {
                val i = 16 * j
                val a = RigVector18(p[i], p[i + 1], p[i + 2])
                val b = RigVector18(p[i + 4], p[i + 5], p[i + 6])
                val c = RigVector18(p[i + 8], p[i + 9], p[i + 10])
                assertEquals(1f, a.length(), 2e-5f)
                assertEquals(1f, b.length(), 2e-5f)
                assertEquals(1f, c.length(), 2e-5f)
                assertEquals(0f, a.dot(b), 2e-5f)
                assertEquals(0f, a.dot(c), 2e-5f)
                assertEquals(0f, b.dot(c), 2e-5f)
                val det = a.x * (b.y * c.z - b.z * c.y) + a.y * (b.z * c.x - b.x * c.z) + a.z * (b.x * c.y - b.y * c.x)
                assertEquals(1f, det, 5e-5f)
                val parent = joints[j].parent
                if (parent >= 0 && j !in listOf(9, 12)) {
                    assertTrue("open chain at joint $j, frame $frame", (posed(parent, j, p) - points[j]).length() < .017f)
                }
            }
            for (upper in listOf(9, 12)) {
                assertTrue((posed(0, upper, p) - points[upper]).length() < .017f)
                assertEquals(joints[upper].distance(joints[upper + 1]),
                    (points[upper] - points[upper + 1]).length(), .012f)
                assertEquals(joints[upper + 1].distance(joints[upper + 2]),
                    (points[upper + 1] - points[upper + 2]).length(), .012f)
                assertArrayEquals(identity19(), p.copyOfRange((upper + 2) * 16, (upper + 3) * 16), 0f)
            }
            greatestStep = maxOf(greatestStep, previous.zip(points).maxOf { (a, b) -> (a - b).length() })
            previous = points
        }
        assertTrue("step $greatestStep at 1/1000 loop", greatestStep < 45f)
        println("Joint step max at 1/1000 loop: $greatestStep bind units")
    }

    @Test fun neutralPauseAndCycleAreExactAndBottomHasLegBendAndArmClearance() {
        val joints = source.joints
        val rig = Rig18(joints)
        val bind = rig.palette(RigPose18.NEUTRAL)
        for (t in listOf(0f, 1f, .14f, .96f, -.3f, 1.2f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertArrayEquals("phase $t", bind, TechniqueSquat19.sample(t, joints), 0f)
        }
        val bottom = TechniqueSquat19.sample(.56f, joints)
        assertArrayEquals(bottom, TechniqueSquat19.sample(.62f, joints), 0f)
        fun p(i: Int) = rig.skin(joints[i].vector(), bottom, i, i, 255, 0)
        val pelvis = p(0)
        assertTrue(pelvis.y < joints[0].y - 2100f && pelvis.z < joints[0].z - 1300f)
        for ((upper, shoulder, sign) in listOf(Triple(9, 3, 1f), Triple(12, 6, -1f))) {
            val knee = p(upper + 1)
            assertTrue(knee.z - p(upper + 2).z in 1000f..2050f)
            assertTrue((knee.x - p(upper + 2).x) * sign in 0f..680f)
            val wrist = p(shoulder + 2)
            assertTrue(wrist.z - p(shoulder).z in 3100f..5200f)
            assertTrue(wrist.x * sign > 1800f)
            assertTrue(wrist.y - knee.y > 3300f)
        }
        assertEquals(listOf(0f, .14f, .52f, .62f), TechniqueSquat19.phases.map { it.start })
        assertThrows(IllegalArgumentException::class.java) { TechniqueSquat19.sample(.5f, joints.reversed()) }
    }

    @Test fun actualGlbFeetAndSolesDoNotDriftAndNoGeometryPassesThroughContactPlane() {
        val source = source
        var planted = 0
        var left = 0
        var right = 0
        var blendedIntrinsic = 0
        for (mesh in source.meshes) {
            for (i in 0 until mesh.count) {
                val offset = mesh.offset + i * 8
                val y = source.glb.getShort(offset + 2).toInt()
                val w = mesh.weight + i * 4
                val a = source.weights.u8(w)
                val b = source.weights.u8(w + 1)
                val footSkin = a == 11 || a == 14 || b == 11 || b == 14
                val shinSkin = shin(a) || shin(b)
                val included = y <= TechniqueSquat19.PLANTED_THROUGH_Y && (footSkin || (shinSkin && !mesh.bone))
                if (mesh.footBone) {
                    assertTrue("unanchored foot bone " + mesh.name, footSkin && !shinSkin && included)
                }
                if (mesh.intrinsicFoot) {
                    assertTrue("unanchored intrinsic foot vertex " + mesh.name + " at $y", included)
                    if (shinSkin) blendedIntrinsic++
                }
                if (included) {
                    planted++
                    if (source.glb.getShort(offset) > 0) left++ else right++
                }
            }
        }
        assertTrue("planted=$planted L=$left R=$right", left > 6000 && right > 6000)
        assertTrue("sometimes masked by unit tests of ankle pivot alone", blendedIntrinsic > 300)

        val neutralFloor = 41f // Lowest actual GLB POSITION (not an SDK stage surface or clinical dimension).
        var lowest = Float.POSITIVE_INFINITY
        var highest = Float.NEGATIVE_INFINITY
        var radial = 0f
        var uncorrectedIntrinsicSlip = 0f
        for (frame in 0..32) {
            val p = TechniqueSquat19.sample(frame / 32f, source.joints)
            for (mesh in source.meshes) {
                for (v in 0 until mesh.count) {
                    val xyz = mesh.offset + v * 8
                    val x = source.glb.getShort(xyz).toFloat()
                    val y = source.glb.getShort(xyz + 2).toFloat()
                    val z = source.glb.getShort(xyz + 4).toFloat()
                    val w = mesh.weight + v * 4
                    val a = source.weights.u8(w)
                    val b = source.weights.u8(w + 1)
                    val wa = source.weights.u8(w + 2)
                    val wb = source.weights.u8(w + 3)
                    fun axis(k: Int): Float {
                        val i = a * 16 + k
                        val j = b * 16 + k
                        fun transform(o: Int) = p[o] * x + p[o + 4] * y + p[o + 8] * z + p[o + 12]
                        return (transform(i) * wa + transform(j) * wb) / 255f
                    }
                    val footSkin = a == 11 || a == 14 || b == 11 || b == 14
                    val shinSkin = shin(a) || shin(b)
                    val px = axis(0); val py = axis(1); val pz = axis(2)
                    val t = if (!mesh.bone && shinSkin) TechniqueSquat19.plantBlend(y) else 1f
                    val sx = x + t * (px - x); val sy = y + t * (py - y); val sz = z + t * (pz - z)
                    if (y <= TechniqueSquat19.PLANTED_THROUGH_Y && (footSkin || (!mesh.bone && shinSkin))) {
                        if (sx != x || sy != y || sz != z) fail("foot slide " + mesh.name + " frame $frame at $v")
                    }
                    if (mesh.intrinsicFoot && shinSkin) uncorrectedIntrinsicSlip = maxOf(uncorrectedIntrinsicSlip, abs(pz - z))
                    lowest = minOf(lowest, sy)
                    highest = maxOf(highest, sy)
                    radial = maxOf(radial, sqrt(sx * sx + sz * sz))
                }
            }
        }
        assertEquals(neutralFloor, lowest, 0f)
        assertTrue("source intrinsic foot actually needs the correction", uncorrectedIntrinsicSlip > 25f)
        assertTrue("camera extents: maxY=$highest radius=$radial", highest < 17300f && radial < 7200f)
        println("Actual GLB: planted $planted ($left L/$right R); $blendedIntrinsic blended intrinsic; " +
            "floor=$lowest, maxY=$highest, radial=$radial; uncorrected intrinsic Z slip=$uncorrectedIntrinsicSlip")
    }

    @Test fun clipOnlyDistalBlendHasStableBoundaries() {
        assertEquals(0f, TechniqueSquat19.plantBlend(41f), 0f)
        assertEquals(0f, TechniqueSquat19.plantBlend(820f), 0f)
        assertEquals(0.5f, TechniqueSquat19.plantBlend(1135f), 0f)
        assertEquals(1f, TechniqueSquat19.plantBlend(1450f), 0f)
        assertEquals(1f, TechniqueSquat19.plantBlend(9000f), 0f)
        assertTrue((821..1450).all { y ->
            val d = TechniqueSquat19.plantBlend(y.toFloat()) - TechniqueSquat19.plantBlend(y - 1f)
            d in 0f..0.004f
        })
    }

    private fun RigJoint18.vector() = RigVector18(x, y, z)
    private fun RigJoint18.distance(j: RigJoint18) = (vector() - j.vector()).length()
    private fun shin(j: Int) = j == 10 || j == 13
    private fun ByteArray.u8(i: Int) = this[i].toInt() and 255

    private data class Mesh(val name: String, val bone: Boolean, val footBone: Boolean, val intrinsicFoot: Boolean, val offset: Int, val count: Int, val weight: Int)
    private data class Source(val joints: List<RigJoint18>, val meshes: List<Mesh>, val glb: ByteBuffer, val weights: ByteArray)

    companion object {
        /** Minimal, deliberately pinned fixture reader, not a general or production glTF parser.
         * The source package and rig metadata are verified before using their documented layouts.
         */
        private val source by lazy {
            val dir = listOf(File("../app/src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
            val raw = dir.resolve("ecorche.glb").readBytes()
            val metadata = dir.resolve("rig/rig18.json").readBytes()
            val weight = dir.resolve("rig/weights.bin").readBytes()
            fun hash(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            assertEquals("9744d3dffced835961104447d23a781ad469588289ce322d84d000e0d498326c", hash(raw))
            assertEquals("09789f53f3dc0203b30531d226555f2764eea948587395bc706fcc826f0cb311", hash(metadata))
            assertEquals("adc388e80852928c4d114941bda645dc57a392a383d85e8d3d1962c93b6ffdf3", hash(weight))
            val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val length = buf.getInt(12)
            val json = String(raw, 20, length, Charsets.UTF_8)
            val bin = 20 + length + 8
            val rig = metadata.toString(Charsets.UTF_8)
            val joints = Regex("""\{"index":(\d+),"id":"([^"]+)","parent":(-?\d+),"pivot":\[([^,]+),([^,]+),([^]]+)]}""")
                .findAll(rig.filterNot(Char::isWhitespace)).map { it.groupValues }.map {
                    RigJoint18(it[2], it[3].toInt(), it[4].toFloat(), it[5].toFloat(), it[6].toFloat())
                }.toList()
            val meta = Regex(""""name":\s*"([^"]+)",\s*"offset":\s*(\d+),\s*"vertices":\s*(\d+),""")
                .findAll(rig).associate { it.groupValues[1] to (it.groupValues[2].toInt() to it.groupValues[3].toInt()) }
            val positions = Regex(""""POSITION":(\d+)""").findAll(json).map { it.groupValues[1].toInt() }.toList()
            val accessors = Regex("""\{"bufferView":(\d+),"componentType":(\d+),(?:"normalized":(?:true|false),)?"count":(\d+)""")
                .findAll(json).map { it.groupValues }.toList()
            val views = Regex("""\{"buffer":0,"byteOffset":(\d+),"byteLength":(\d+),""")
                .findAll(json).map { it.groupValues }.toList()
            val footBones = listOf("toe", "metatarsal", "cuneiform", "navicular", "calcaneus", "cuboid", "talus")
            val namedIntrinsic = listOf("hallucis brevis", "abductor hallucis", "digitorum brevis", "adductor hallucis",
                "of left foot", "of right foot")
            val meshes = Regex(""""name":"([^"]+)","mesh":(\d+),"extras":\{"name":"[^"]+","layer":"([^"]+)"""")
                .findAll(json).map { it.groupValues }.map { v ->
                    val a = accessors[positions[v[2].toInt()]]
                    assertEquals(5122, a[2].toInt())
                    val view = views[a[1].toInt()]
                    val n = a[3].toInt()
                    val w = meta.getValue(v[1])
                    assertEquals(n, w.second)
                    assertEquals(n * 8, view[2].toInt())
                    val bone = v[3] == "skeleton"
                    val name = v[1].lowercase()
                    Mesh(v[1], bone, bone && footBones.any { it in name },
                        !bone && namedIntrinsic.any { it in name }, bin + view[1].toInt(), n, w.first)
                }.toList()
            assertEquals(52, meshes.count { it.footBone })
            assertEquals(34, meshes.count { it.intrinsicFoot })
            assertEquals(634, meshes.size)
            assertEquals(486005, meshes.sumOf { it.count })
            assertEquals(15, joints.size)
            Source(joints, meshes, buf, weight)
        }
    }
}