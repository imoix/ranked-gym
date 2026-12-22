package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueBarbell19Test {
    private val parents = listOf(-1,0,1,1,3,4,1,6,7,0,9,10,0,12,13)
    private val rig = Rig18(Rig18.jointIds.mapIndexed { i, id ->
        val y = if (i == 4) 11140.667f else if (i == 7) 11141.833f else 10000f
        RigJoint18(id, parents[i], 0f, y, -110.833f)
    })

    private fun point(m:FloatArray, x:Float) =
        RigVector18(m[0]*x+m[12],m[1]*x+m[13],m[2]*x+m[14])

    @Test fun completeLoopHasOneRigidBarAndBothHandAnchors() {
        for (step in 0..256) {
            val frame = TechniqueBarbell19.sample(rig,step/256f)
            val m = frame.worldModel
            val x=RigVector18(m[0],m[1],m[2])
            val y=RigVector18(m[4],m[5],m[6])
            val z=RigVector18(m[8],m[9],m[10])
            assertTrue(m.all(Float::isFinite))
            for (a in listOf(x,y,z)) assertEquals(1f,a.length(),.00001f)
            for (v in listOf(x.dot(y),x.dot(z),y.dot(z))) assertEquals(0f,v,.00001f)
            assertTrue((point(m,TechniqueBarbell19.GRIP_HALF_SPAN)-frame.leftContact).length()<.01f)
            assertTrue((point(m,-TechniqueBarbell19.GRIP_HALF_SPAN)-frame.rightContact).length()<.01f)
        }
        assertArrayEquals(TechniqueBarbell19.sample(rig,0f).worldModel,TechniqueBarbell19.sample(rig,1f).worldModel,0f)
        assertEquals(0f,TechniqueBarbell19.sample(rig,Float.NaN).elbowFlex,0f)
        assertEquals(1f,TechniqueBarbell19.sample(rig,.5f).elbowFlex,0f)
    }

    @Test fun cylindersHaveTrueRigidProfileAndOppositeMatchingEnds() {
        val floats = TechniqueBarbell19.vertices()
        assertTrue(floats.size % 18 == 0)
        val vertices = floats.indices.step(6).map { i -> RigVector18(floats[i],floats[i+1],floats[i+2]) }
        assertEquals(-TechniqueBarbell19.PLATE_OUTER,vertices.minOf { it.x },0f)
        assertEquals(TechniqueBarbell19.PLATE_OUTER,vertices.maxOf { it.x },0f)
        floats.indices.step(6).forEach { i ->
            val n=RigVector18(floats[i+3],floats[i+4],floats[i+5])
            assertEquals(1f,n.length(),.00001f)
        }
        assertEquals("rg013",TechniqueBarbell19.MOVEMENT_ID)
        assertEquals("B",TechniqueBarbell19.EQUIPMENT)
    }
}
