package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueWorldProps19Test {
    private fun p(m:FloatArray,x:Float,y:Float,z:Float)=RigVector18(
        m[0]*x+m[4]*y+m[8]*z+m[12],
        m[1]*x+m[5]*y+m[9]*z+m[13],
        m[2]*x+m[6]*y+m[10]*z+m[14])

    @Test fun cylinderSegmentPreservesAcceptedEndpointsAndRadius() {
        val a=RigVector18(-9f,50f,10f); val b=RigVector18(50f,90f,140f)
        val m=TechniqueWorldProps19.cylinderModel(a,b,37f)
        assertTrue((p(m,-.5f,0f,0f)-a).length()<.0001f)
        assertTrue((p(m,.5f,0f,0f)-b).length()<.0001f)
        assertEquals(37f,(p(m,0f,1f,0f)-p(m,0f,0f,0f)).length(),.0001f)
        assertEquals(0f,(p(m,0f,1f,0f)-p(m,0f,0f,0f)).dot((b-a).unit()),.0002f)
    }

    @Test fun staticStandBoxConsumesExactHalfExtents() {
        val center=RigVector18(0f,145f,9780f)
        val half=RigVector18(1500f,145f,950f)
        val m=TechniqueWorldProps19.boxModel(center,half)
        assertEquals(center-half,p(m,-1f,-1f,-1f))
        assertEquals(center+half,p(m,1f,1f,1f))
        assertEquals(36*6,TechniqueWorldProps19.boxVertices().size)
        assertEquals(240*6,TechniqueWorldProps19.cylinderVertices().size)
    }
}
