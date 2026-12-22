package dev.rankedgym

import dev.rankedgym.TechniqueCableBody19.*
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class TechniqueLowCable19Test {
    private fun v(x: Float, y: Float, z: Float) = RigVector18(x,y,z)
    private fun frame(q: Float): TechniqueCableBarFrame19 {
        val motion = sin(Math.PI * q).toFloat()
        return TechniqueCableBarFrame19(v(70f*motion,7900f+4450f*motion,930f+2150f*motion), v(1f,.01f*motion,-.01f*motion).unit())
    }

    // Engineering test proxies, not skin-derived proof and not the authoritative rg013/rg097 rig.
    private fun fixture(q: Float): TechniqueCableTrackSample19 {
        val bar = frame(q)
        val p = bar.center
        fun part(k: TechniqueCableBody19, a: RigVector18, b: RigVector18, r: Float) = TechniqueCableCapsule19(k,a,b,r)
        val occupied = listOf(
                part(HEAD,v(0f,14800f,-300f),v(0f,16700f,-300f),900f),
                part(TORSO,v(0f,9700f,-410f),v(0f,14100f,-285f),1420f),
                part(PELVIS,v(0f,8000f,-500f),v(0f,9550f,-500f),1200f),
                part(LEFT_UPPER_ARM,v(1630f,13900f,0f),v(2180f,11100f,-110f),550f),
                part(RIGHT_UPPER_ARM,v(-1630f,13900f,0f),v(-2180f,11100f,-110f),550f),
                part(LEFT_FOREARM,v(2180f,11100f,-110f),p+v(2100f,0f,-200f),490f),
                part(RIGHT_FOREARM,v(-2180f,11100f,-110f),p+v(-2100f,0f,-200f),490f),
                part(LEFT_HAND,p+v(2100f,0f,0f),p+v(2400f,0f,0f),510f),
                part(RIGHT_HAND,p+v(-2100f,0f,0f),p+v(-2400f,0f,0f),510f),
                part(LEFT_THIGH,v(1000f,8800f,-50f),v(720f,4500f,-60f),780f),
                part(RIGHT_THIGH,v(-1000f,8800f,-50f),v(-690f,4500f,-60f),780f),
                part(LEFT_SHIN,v(720f,4500f,-60f),v(720f,820f,-45f),495f),
                part(RIGHT_SHIN,v(-690f,4500f,-60f),v(-690f,820f,-45f),495f),
                part(LEFT_FOOT,v(720f,270f,-550f),v(720f,270f,1400f),265f),
                part(RIGHT_FOOT,v(-690f,270f,-550f),v(-690f,270f,1400f),265f),
        )
        return TechniqueCableTrackSample19(q,bar,occupied)
    }

    @Test fun fixedWorldSheaveSupportsTangentPayoutAndPivotWithoutDrift() {
        val stand = TechniqueLowCable19.stand
        val restFrame = requireNotNull(TechniqueLowCable19.frame(frame(0f)))
        val finalFrame = requireNotNull(TechniqueLowCable19.frame(frame(1f)))
        assertEquals(0f,(restFrame.tautLine.from - finalFrame.tautLine.from).length(),.01f)
        assertEquals(0f,(restFrame.tautLine.to - finalFrame.tautLine.to).length(),.01f)
        val topFrame = requireNotNull(TechniqueLowCable19.frame(frame(.5f)))
        assertNotEquals(restFrame.tautLine.from,topFrame.tautLine.from)
        assertTrue(topFrame.tautLine.length > restFrame.tautLine.length)
        for (i in 0..128) {
            val bar = frame(i / 128f)
            val f = requireNotNull(TechniqueLowCable19.frame(bar))
            val radial = f.tautLine.from - stand.pulleyCenter
            val towardsSwivel = (f.tautLine.to - f.tautLine.from).unit()
            assertEquals(TechniqueLowCable19.SHEAVE_RADIUS+TechniqueLowCable19.CABLE_RADIUS,radial.length(),.02f)
            assertEquals(0f,radial.dot(towardsSwivel),.03f)
            assertEquals(bar.center, f.centerSwivel.from)
            assertEquals(f.centerSwivel.to, f.tautLine.to)
            assertEquals(TechniqueLowCable19.SWIVEL_LENGTH, f.centerSwivel.length,.01f)
            assertEquals(-1f,(f.centerSwivel.to-f.centerSwivel.from).unit().dot(towardsSwivel),.0001f)
            assertTrue(f.tautLine.from.z < stand.pulleyCenter.z && f.tautLine.from.y < stand.pulleyCenter.y)
            assertTrue(abs(f.tautLine.from.x) < .001f)
        }
    }

    @Test fun sampledEngineeringLoopClearsBodyAndStand() {
        val check = TechniqueLowCable19.checkSampledLoop((0..128).map { fixture(it/128f) })
        assertTrue(check.issue, check.accepted)
        assertTrue(requireNotNull(check.minimumBodyClearance) >= TechniqueLowCable19.BODY_MARGIN)
    }

    @Test fun crossedCableAndSwivelAndStandRejectConservativeBounds() {
        val sample=fixture(.5f)
        val f=requireNotNull(TechniqueLowCable19.frame(sample.bar))
        for (spot in listOf(
            (f.tautLine.from+f.tautLine.to)*.5f,
            (f.centerSwivel.from+f.centerSwivel.to)*.5f,
            TechniqueLowCable19.stand.post.center,
        )) {
            val bumped=sample.copy(occupied=sample.occupied.map {
                if(it.part!=TechniqueCableBody19.LEFT_HAND) it else it.copy(from=spot,to=spot)
            })
            val check=TechniqueLowCable19.checkSample(bumped)
            assertFalse(check.accepted)
            assertTrue(requireNotNull(check.minimumBodyClearance)<0f)
        }
    }

    @Test fun damagedAndUndersampledOrDiscontinuousInputsFailClosed() {
        val s=fixture(0f)
        val bar=s.bar
        assertNull(TechniqueLowCable19.frame(bar.copy(center=v(2000f,9900f,1300f))))
        assertNull(TechniqueLowCable19.frame(bar.copy(center=v(0f,9900f,9999f))))
        assertNull(TechniqueLowCable19.frame(bar.copy(center=v(0f,Float.NaN,1300f))))
        assertNull(TechniqueLowCable19.frame(bar.copy(gripAxis=v(0f,1f,0f))))
        assertNull(TechniqueLowCable19.frame(bar.copy(gripAxis=v(5f,0f,0f))))
        assertFalse(TechniqueLowCable19.checkSample(s.copy(occupied=s.occupied.drop(1))).accepted)
        assertFalse(TechniqueLowCable19.checkSample(s.copy(occupied=s.occupied.map { it.copy(radius=Float.NaN) })).accepted)
        assertFalse(TechniqueLowCable19.checkSampledLoop((0..32).map { fixture(it/32f) }).accepted)
        val loop=(0..64).map { fixture(it/64f) }
        assertFalse(TechniqueLowCable19.checkSampledLoop(loop.dropLast(1)+fixture(.5f).copy(phase=1f)).accepted)
    }
}
