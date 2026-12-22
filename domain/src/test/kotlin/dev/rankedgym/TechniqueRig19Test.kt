package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueRig19Test {
    private val parents = listOf(-1,0,1,1,3,4,1,6,7,0,9,10,0,12,13)
    private val joints = Rig18.jointIds.mapIndexed { i, name ->
        val p = when (i) {
            3 -> RigVector18(1635f,13924f,11f)
            4 -> RigVector18(2171.5f,11140.667f,-110.833f)
            5 -> RigVector18(2491.5f,8921.5f,349.75f)
            6 -> RigVector18(-1625.5f,13918.5f,9f)
            7 -> RigVector18(-2170.333f,11141.833f,-110.833f)
            8 -> RigVector18(-2509.75f,8923.75f,355f)
            else -> RigVector18(0f,0f,0f)
        }
        RigJoint18(name,parents[i],p.x,p.y,p.z)
    }
    private val rig = Rig18(joints)

    @Test fun onlyTwoExactIdsAndOrderedBilingualPhases() {
        val clips = listOf("rg014","rg015").map { requireNotNull(clip19(it)) }
        assertEquals(listOf(Muscle.BICEPS,Muscle.BRACHIALIS), clips.map { it.muscle })
        assertEquals(2, clips.map { it.assetRevision }.toSet().size)
        for (id in listOf("rg002","rg001","own-123","RG014","")) assertNull(clip19(id))
        for (c in clips) {
            assertEquals(listOf(0f,.15f,.46f,.58f), c.phases.map { it.start })
            assertTrue(c.phases.all { it.ru.isNotBlank() && it.en.isNotBlank() })
        }
    }

    @Test fun periodicTrajectoryAndContinuousTopAndStart() {
        for (id in listOf("rg014", "rg015")) {
            val authored = requireNotNull(clip19(id))
            fun s(t:Float) = TechniqueRig19.sample(authored,t,rig,joints)
            assertArrayEquals(s(0f).palette,s(1f).palette,0f)
            assertEquals(0f, s(.15f).elbowFlex, 0f)
            assertEquals(1f, s(.46f).elbowFlex, 0f)
            assertEquals(1f, s(.58f).elbowFlex, 0f)
            assertTrue(s(.68f).elbowFlex in 0.01f..0.99f)
            assertArrayEquals(s(.45999f).palette,s(.46001f).palette,.015f)
            assertArrayEquals(s(Float.NaN).palette,s(0f).palette,0f)
        }
    }

    @Test fun hammerHasDistinctInwardPalmsAndGripIsFixedToItsHandAtBothEndsOfTravel() {
        val clip = requireNotNull(clip19("rg015"))
        val start = TechniqueRig19.sample(clip,0f,rig,joints)
        val end = TechniqueRig19.sample(clip,.5f,rig,joints)
        for ((i, grip) in start.grips.withIndex()) {
            val wrist = joints[grip.joint].let { RigVector18(it.x,it.y,it.z) }
            val normal = rig.skinNormal(RigVector18(0f,0f,1f),start.palette,grip.joint,grip.joint,255,0)
            assertTrue(if (i == 0) normal.x < -.8f else normal.x > .8f)
            val anchor = TechniqueRig19.propContact(rig,end,grip)
            val posedWrist = rig.skin(wrist,end.palette,grip.joint,grip.joint,255,0)
            assertEquals((grip.center-wrist).length(),(anchor-posedWrist).length(),.01f)
            assertTrue((anchor-TechniqueRig19.propContact(rig,start,grip)).length() > 1000f)
        }
    }

    @Test fun generatedGeometryHasUnitOutwardNormalsAndRealGripCenter() {
        val grip = TechniqueRig19.grips.first()
        val mesh = TechniqueDumbbell19.vertices(grip)
        assertEquals(TechniqueDumbbell19.SIDES * 3 * 12 * 6, mesh.size)
        for (i in mesh.indices step 6) {
            val n = RigVector18(mesh[i+3],mesh[i+4],mesh[i+5])
            assertEquals(1f,n.length(),.00001f)
            assertTrue(mesh[i].isFinite() && mesh[i+1].isFinite() && mesh[i+2].isFinite())
        }
        val from = RigVector18(mesh[36],mesh[37],mesh[38])
        val to = RigVector18(mesh[54],mesh[55],mesh[56])
        assertTrue(((from+to)*.5f-grip.center).length()<.01f)
        assertEquals(TechniqueDumbbell19.HANDLE_LENGTH,(to-from).length(),.01f)
    }
}
