package dev.rankedgym

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class TechniqueLowCableRig19Test {
    // Exact pivot rows from repaired A18 rig18.json, source SHA in companion real-geometry proof.
    private val rig = Rig18(listOf(
        RigJoint18("pelvis", -1,-4f,9547f,-518f),
        RigJoint18("spine", 0,-6f,10706f,-125f),
        RigJoint18("head", 1,-9.5f,15488.5f,-117f),
        RigJoint18("upper_arm.L", 1,1635f,13924f,11f),
        RigJoint18("forearm.L", 3,2171.5f,11140.667f,-110.833f),
        RigJoint18("hand.L", 4,2491.5f,8921.5f,349.75f),
        RigJoint18("upper_arm.R", 1,-1625.5f,13918.5f,9f),
        RigJoint18("forearm.R", 6,-2170.333f,11141.833f,-110.833f),
        RigJoint18("hand.R", 7,-2509.75f,8923.75f,355f),
        RigJoint18("thigh.L", 0,1023f,8825f,-53f),
        RigJoint18("shin.L", 9,723f,4528.5f,-49f),
        RigJoint18("foot.L", 10,721f,821.5f,-48.5f),
        RigJoint18("thigh.R", 0,-1054.5f,8815.5f,-55.5f),
        RigJoint18("shin.R", 12,-691.75f,4532f,-48.25f),
        RigJoint18("foot.R", 13,-660f,815.25f,-35.75f),
    ))

    @Test fun exactRigTrackRemainsTangentAndTwoHandedWithBareHandleAndStationaryFeet() {
        var first: TechniqueLowCableFrame19? = null
        var maxContactError = 0f
        val pulley = TechniqueLowCable19.stand.pulleyCenter
        for (i in 0..512) {
            val basis = TechniqueBarbell19.sample(rig, i/512f)
            val m = basis.worldModel
            val a = RigVector18(m[0],m[1],m[2])
            val c = RigVector18(m[12],m[13],m[14])
            val bar = TechniqueCableBarFrame19(c,a)
            val f = requireNotNull(TechniqueLowCable19.frame(bar))
            val handle = requireNotNull(TechniqueLowCable19.handle(bar))
            assertEquals(c,f.centerSwivel.from)
            assertEquals(f.centerSwivel.to,f.tautLine.to)
            assertEquals(0f,abs((f.tautLine.from-pulley).dot((f.tautLine.to-f.tautLine.from).unit())),.03f)
            assertEquals(TechniqueBarbell19.SHAFT_RADIUS,handle.radius)
            assertTrue(handle.length/2f < TechniqueBarbell19.COLLAR_INNER)
            for ((side,hand) in listOf(1f to basis.leftContact,-1f to basis.rightContact)) {
                val contact=c+a*(side*TechniqueBarbell19.GRIP_HALF_SPAN)
                maxContactError=maxOf(maxContactError,(contact-hand).length())
                assertTrue(abs((hand-c).dot(a))<handle.length/2f)
            }
            val p = RigVector18(601f,92f,1350f)
            listOf(11,14).forEach { j -> assertEquals(p,rig.skin(p,basis.palette,j,j,255,0)) }
            if(i==0) first=f
            if(i==512) assertEquals(first,f)
        }
        assertTrue("Contact residual: " + maxContactError, maxContactError<.02f)
    }

    @Test fun exactRestAndPeakMatchIndependentGeometryFixture() {
        for ((phase,expected) in listOf(0f to RigVector18(0f,7890f,1075f),
                                      .5f to RigVector18(0f,12495.5f,3074.3f))) {
            val c=TechniqueBarbell19.sample(rig,phase).worldModel
            assertEquals(expected.x,c[12],.01f)
            assertEquals(expected.y,c[13],.6f)
            assertEquals(expected.z,c[14],.6f)
        }
    }
}
