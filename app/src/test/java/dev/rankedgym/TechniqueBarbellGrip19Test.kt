package dev.rankedgym

import java.io.File
import kotlin.math.hypot
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TechniqueBarbellGrip19Test {
    private fun locateAssets(): File {
        val cwd = File(System.getProperty("user.dir")!!)
        return generateSequence(cwd) { it.parentFile }.flatMap {
            sequenceOf(File(it,"src/main/assets"),File(it,"app/src/main/assets"))
        }.first { File(it,"ecorche.glb").isFile && File(it,"rig/rig18.json").isFile }
    }
    private data class Point(val y:Float,val z:Float)

    private fun apply(p:RigVector18,m:FloatArray) = RigVector18(
        m[0]*p.x+m[4]*p.y+m[8]*p.z+m[12],m[1]*p.x+m[5]*p.y+m[9]*p.z+m[13],
        m[2]*p.x+m[6]*p.y+m[10]*p.z+m[14],
    )

    private fun segment(a:Point,b:Point):Float {
        val dy=b.y-a.y; val dz=b.z-a.z;val dd=dy*dy+dz*dz
        val t=if(dd==0f)0f else ((-a.y*dy-a.z*dz)/dd).coerceIn(0f,1f)
        return hypot(a.y+dy*t,a.z+dz*t)
    }
    private fun triangle(a:Point,b:Point,c:Point):Float {
        val det=(b.z-c.z)*(a.y-c.y)+(c.y-b.y)*(a.z-c.z)
        if(det!=0f){
            val q=((b.z-c.z)*-c.y+(c.y-b.y)*-c.z)/det
            val r=((c.z-a.z)*-c.y+(a.y-c.y)*-c.z)/det
            if(q>=0f&&r>=0f&&q+r<=1f)return 0f
        }
        return minOf(segment(a,b),segment(b,c),segment(c,a))
    }

    @Test fun sameAppGripMatricesAndRealSourceTrianglesClearTheSharedShaft() {
        val assets=locateAssets()
        val base=RigRenderAssets18.base(File(assets,"ecorche.glb").readBytes())
        val metadata=File(assets,"rig/rig18.json").readText()
        val source=JSONObject(metadata)
        assertEquals("palm-attachment-2",source.getString("generatorRevision"))
        val binding=RigRenderAssets18.binding(metadata,File(assets,"rig/weights.bin").readBytes(),base.meshes)
        val actual=TechniqueGripGeometry19.buildLocal(base,TechniqueBarbell19::fingerAngles)
        assertEquals(28,actual.size)
        val initial=TechniqueBarbell19.sample(binding.rig,0f)
        val peak=TechniqueBarbell19.sample(binding.rig,.5f)
        assertEquals(7890f,initial.worldModel[13],.01f)
        assertEquals(1075f,initial.worldModel[14],.01f)
        assertTrue("Shared bar is visibly lifted",peak.worldModel[13]>12000f&&peak.worldModel[14]>3000f)
        val world=base.geometry
        val meshes=base.meshes.associateBy { it.name }
        for(fraction in listOf(0f,.21f,.32f,.43f,.51f,.69f,.8f,.94f,1f)){
            val frame=TechniqueBarbell19.sample(binding.rig,fraction)
            val m=frame.worldModel
            val center=RigVector18(m[12],m[13],m[14])
            val axisY=RigVector18(m[4],m[5],m[6])
            val axisZ=RigVector18(m[8],m[9],m[10])
            for((name,pre)in actual){
                val mesh=meshes.getValue(name)
                val joint=if(" of left " in name)5 else 8
                val q=List(mesh.vertices){v->
                    val i=mesh.pos+8*v
                    val p=apply(RigVector18(world.getShort(i).toFloat(),world.getShort(i+2).toFloat(),world.getShort(i+4).toFloat()),pre)
                    val worldPoint=binding.rig.skin(p,frame.palette,joint,joint,255,0)-center
                    Point(worldPoint.dot(axisY),worldPoint.dot(axisZ))
                }
                for(i in 0 until mesh.count step 3){
                    val t=mesh.indices+i*2
                    fun idx(offset:Int)=world.getShort(t+offset).toInt() and 65535
                    val radial=triangle(q[idx(0)],q[idx(2)],q[idx(4)])
                    assertTrue("$name clips shared shaft at phase $fraction: $radial",
                        radial>=TechniqueBarbell19.SHAFT_RADIUS+8f)
                }
            }
        }
    }
}
