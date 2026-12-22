package dev.rankedgym

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Unit procedural primitives for exact verified animation dimensions; xyz and normals interleaved. */
internal object TechniqueWorldProps19 {
    private fun RigVector18.cross(o: RigVector18) =
        RigVector18(y*o.z-z*o.y,z*o.x-x*o.z,x*o.y-y*o.x)

    fun cylinderModel(from: RigVector18, to: RigVector18, radius: Float): FloatArray {
        val axis = to - from
        require(axis.length().isFinite() && axis.length() > 0f && radius.isFinite() && radius > 0f)
        val tangent = axis.unit()
        val reference = if (abs(tangent.y)<.9f) RigVector18(0f,1f,0f) else RigVector18(0f,0f,1f)
        val side = (reference-tangent*reference.dot(tangent)).unit()
        val vertical = tangent.cross(side).unit()
        val center = (from+to)*.5f
        return matrix(axis,side*radius,vertical*radius,center)
    }
    fun boxModel(center: RigVector18, half: RigVector18): FloatArray {
        require(half.x>0f && half.y>0f && half.z>0f && half.length().isFinite())
        return matrix(RigVector18(half.x,0f,0f),RigVector18(0f,half.y,0f),
            RigVector18(0f,0f,half.z),center)
    }
    private fun matrix(x: RigVector18,y: RigVector18,z: RigVector18,center: RigVector18) =
        floatArrayOf(x.x,x.y,x.z,0f,y.x,y.y,y.z,0f,z.x,z.y,z.z,0f,center.x,center.y,center.z,1f)

    private fun MutableList<Float>.vertex(p:RigVector18,n:RigVector18) { add(p.x);add(p.y);add(p.z);add(n.x);add(n.y);add(n.z) }
    fun cylinderVertices():FloatArray = mutableListOf<Float>().apply {
        val steps=20
        fun direction(i:Int):RigVector18 {
            val a=2.0*Math.PI*(i%steps)/steps
            return RigVector18(0f,cos(a).toFloat(),sin(a).toFloat())
        }
        val start=RigVector18(-.5f,0f,0f)
        val end=RigVector18(.5f,0f,0f)
        repeat(steps) { i ->
            val a=direction(i);val b=direction(i+1)
            vertex(start+a,a);vertex(end+a,a);vertex(end+b,b)
            vertex(start+a,a);vertex(end+b,b);vertex(start+b,b)
            val low=RigVector18(-1f,0f,0f);val high=RigVector18(1f,0f,0f)
            vertex(start,low);vertex(start+b,low);vertex(start+a,low)
            vertex(end,high);vertex(end+a,high);vertex(end+b,high)
        }
    }.toFloatArray()

    fun boxVertices():FloatArray = mutableListOf<Float>().apply {
        val right=RigVector18(1f,0f,0f);val up=RigVector18(0f,1f,0f);val near=RigVector18(0f,0f,1f)
        for (n in listOf(right,up,near,right*(-1f),up*(-1f),near*(-1f))) {
            val u=if(abs(n.y)>.5f) right else up
            val v=n.cross(u)
            val a=n-u-v;val b=n+u-v;val c=n+u+v;val d=n-u+v
            vertex(a,n);vertex(b,n);vertex(c,n)
            vertex(a,n);vertex(c,n);vertex(d,n)
        }
    }.toFloatArray()
}
