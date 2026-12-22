package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class Rig18Test {
    private fun p(x: Float, y: Float, z: Float) = RigVector18(x, y, z)
    private val parents = listOf(-1, 0, 1, 1, 3, 4, 1, 6, 7, 0, 9, 10, 0, 12, 13)
    private val joints = listOf(
        p(0f, 9500f, -430f), p(0f, 10600f, -220f), p(0f, 15500f, -120f),
        p(1650f, 14000f, 0f), p(2190f, 11200f, -80f), p(2600f, 9000f, 410f),
        p(-1650f, 14000f, 0f), p(-2190f, 11200f, -80f), p(-2600f, 9000f, 410f),
        p(870f, 9200f, -80f), p(800f, 4500f, 10f), p(760f, 770f, 60f),
        p(-870f, 9200f, -80f), p(-800f, 4500f, 10f), p(-760f, 770f, 60f),
    ).mapIndexed { i, pivot -> RigJoint18(Rig18.jointIds[i], parents[i], pivot.x, pivot.y, pivot.z) }
    private val rig = Rig18(joints)

    @Test fun neutralIsIdentityForEveryBlendAndCancelReturnsNeutral() {
        for (pose in RigPose18.entries) {
            val pal = rig.palette(pose, 0f)
            for (i in 0 until Rig18.JOINT_COUNT)
                assertEquals(p(101f, 1122f, -325f), rig.skin(p(101f, 1122f, -325f), pal, i, i, 255, 0))
        }
        val pal = rig.palette(RigPose18.NEUTRAL)
        val v = p(-1230f, 14120f, -620f)
        assertTrue((rig.skin(v, pal, 1, 2, 130, 125) - v).length() < .003f)
        assertEquals(0f, Rig18.transitionAmount(.5f, true, cancelled = true), 0f)
        assertEquals(0f, Rig18.transitionAmount(Float.NaN, false), 0f)
    }

    @Test fun curlMovesWristForwardKeepsElbowAndOtherSide() {
        val curl = rig.palette(RigPose18.CURL_LEFT)
        val elbow = p(2190f, 11200f, -80f)
        val wrist = p(2600f, 9000f, 410f)
        val rightWrist = p(-2600f, 9000f, 410f)
        assertTrue((rig.skin(elbow, curl, 4, 4, 255, 0) - elbow).length() < .01f)
        val moved = rig.skin(wrist, curl, 5, 5, 255, 0)
        assertTrue(moved.z > wrist.z + 1000f)
        assertEquals((wrist - elbow).length(), (moved - elbow).length(), .01f)
        assertEquals(rightWrist, rig.skin(rightWrist, curl, 8, 8, 255, 0))
        val blend = rig.skin(wrist, curl, 3, 4, 127, 128)
        assertTrue(blend.z in wrist.z..moved.z)
        val normal = rig.skinNormal(p(0f, 0f, 1f), curl, 3, 4, 127, 128)
        assertEquals(1f, normal.length(), .001f)
    }

    @Test fun kneeAndShoulderMaintainTheJointAnchorsAndLocallyMoveLimbs() {
        val leg = rig.palette(RigPose18.LEG_CHECK)
        val knee = p(800f, 4500f, 10f)
        assertTrue((rig.skin(knee, leg, 9, 9, 255, 0) - rig.skin(knee, leg, 10, 10, 255, 0)).length() < .01f)
        assertTrue((rig.skin(knee, leg, 9, 9, 255, 0) - knee).length() > 500f)
        val pose = rig.palette(RigPose18.FRONT_DOUBLE_BICEPS)
        val shoulder = p(1650f, 14000f, 0f)
        assertTrue((rig.skin(shoulder, pose, 3, 3, 255, 0) - shoulder).length() < .01f)
        assertTrue(RigPose18.entries.all { mode -> rig.palette(mode, .75f).all(Float::isFinite) })
    }

    @Test fun staticModeHasNoIntermediatePoseAndTransitionHasFixedHoldAndReturn() {
        for (phase in listOf(0f, .1f, .5f, .83f, 1f)) {
            assertEquals(1f, Rig18.transitionAmount(phase, true), 0f)
            assertArrayEquals(rig.palette(RigPose18.SIDE_CHEST), rig.palette(RigPose18.SIDE_CHEST,
                Rig18.transitionAmount(phase, true)), 0f)
        }
        assertEquals(0f, Rig18.transitionAmount(0f, false), 0f)
        assertEquals(1f, Rig18.transitionAmount(.5f, false), 0f)
        assertEquals(0f, Rig18.transitionAmount(1f, false), 0f)
        assertTrue(Rig18.transitionAmount(.14f, false) in .01f.. .99f)
    }

    @Test fun rankMorphTapersNearJointAndDoesNotGrowBonesOrLength() {
        val center = p(0f, 0f, 0f)
        val vertex = p(100f, 200f, 100f)
        val axis = p(0f, 1f, 0f)
        assertEquals(vertex, Rig18.morph(vertex, center, axis, 1f, 1f, false))
        assertEquals(vertex, Rig18.morph(vertex, center, axis, 1f, .5f, true))
        assertEquals(vertex, Rig18.morph(vertex, center, axis, 0f, 1f, true))
        val grown = Rig18.morph(vertex, center, axis, 1f, 1f, true)
        assertEquals(106f, grown.x, .001f)
        assertEquals(200f, grown.y, 0f)
        assertEquals(106f, grown.z, .001f)
    }
}
