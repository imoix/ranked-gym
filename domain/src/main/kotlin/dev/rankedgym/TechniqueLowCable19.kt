package dev.rankedgym

import kotlin.math.abs
import kotlin.math.sqrt

/** Original animation geometry, not machine specifications or a claim about exercise safety.
 * Raw rig world units: 10,000/m; +Y up, +Z forward, +X anatomical left.
 * A consumer must pass a rigid bar transform with independently established two-hand contacts. */
data class TechniqueCableBarFrame19(
    val center: RigVector18,
    val gripAxis: RigVector18,
)

data class TechniqueCableCylinder19(val from: RigVector18, val to: RigVector18, val radius: Float) {
    val length: Float get() = (to - from).length()
}

data class TechniqueCableBox19(val center: RigVector18, val halfExtent: RigVector18)
data class TechniqueCableStand19(
    val base: TechniqueCableBox19,
    val post: TechniqueCableBox19,
    val pulleyCenter: RigVector18,
    val cheekLeft: TechniqueCableBox19,
    val cheekRight: TechniqueCableBox19,
    val sheave: TechniqueCableCylinder19,
    val axle: TechniqueCableCylinder19,
    val flangeLeft: TechniqueCableCylinder19,
    val flangeRight: TechniqueCableCylinder19,
)

data class TechniqueLowCableFrame19(
    val centerSwivel: TechniqueCableCylinder19,
    val tautLine: TechniqueCableCylinder19,
)

enum class TechniqueCableBody19 {
    HEAD, TORSO, PELVIS,
    LEFT_UPPER_ARM, RIGHT_UPPER_ARM, LEFT_FOREARM, RIGHT_FOREARM, LEFT_HAND, RIGHT_HAND,
    LEFT_THIGH, RIGHT_THIGH, LEFT_SHIN, RIGHT_SHIN, LEFT_FOOT, RIGHT_FOOT,
}

/** Caller supplies conservative swept-body bounds in world space; the solver does not generate them. */
data class TechniqueCableCapsule19(
    val part: TechniqueCableBody19,
    val from: RigVector18,
    val to: RigVector18,
    val radius: Float,
)

data class TechniqueCableTrackSample19(
    val phase: Float,
    val bar: TechniqueCableBarFrame19,
    val occupied: List<TechniqueCableCapsule19>,
)

data class TechniqueCableSampleCheck19(
    val accepted: Boolean,
    val minimumBodyClearance: Float? = null,
    val issue: String? = null,
)

/** Separate, unregistered exact-variant candidate: rg097 bilateral straight-bar low pulley.
 * Does not acquire a bar transform from a different exercise or declare a drawable/accepted clip. */
object TechniqueLowCable19 {
    const val MOVEMENT_ID = "rg097"
    const val HANDLE_RADIUS = 125f
    const val HANDLE_HALF_LENGTH = 3340f
    const val CABLE_RADIUS = 37f
    const val SHEAVE_RADIUS = 415f
    const val SWIVEL_LENGTH = 335f
    const val SWIVEL_RADIUS = 69f
    const val BODY_MARGIN = 90f
    const val MAX_TRACK_GAP = 1f / 64f

    private const val MAX_LATERAL_FEED = .025f
    private const val MAX_SWIVEL_TILT = .12f
    private const val FLOOR_MARGIN = 85f
    private val pulleyCenter = RigVector18(0f, 960f, 9600f)

    val stand = TechniqueCableStand19(
        base = TechniqueCableBox19(RigVector18(0f, 145f, 9780f), RigVector18(1500f, 145f, 950f)),
        post = TechniqueCableBox19(RigVector18(0f, 845f, 10150f), RigVector18(270f, 700f, 230f)),
        pulleyCenter = pulleyCenter,
        cheekLeft = TechniqueCableBox19(RigVector18(-250f, 960f, 9840f), RigVector18(70f, 170f, 310f)),
        cheekRight = TechniqueCableBox19(RigVector18(250f, 960f, 9840f), RigVector18(70f, 170f, 310f)),
        sheave = centeredAxle(-120f, 120f, SHEAVE_RADIUS),
        axle = centeredAxle(-295f, 295f, 102f),
        flangeLeft = centeredAxle(-168f, -120f, 447f),
        flangeRight = centeredAxle(120f, 168f, 447f),
    )

    private fun centeredAxle(x0: Float, x1: Float, r: Float) = TechniqueCableCylinder19(
        RigVector18(x0, pulleyCenter.y, pulleyCenter.z), RigVector18(x1, pulleyCenter.y, pulleyCenter.z), r,
    )

    /** Bare cylindrical attachment only; no plates, collars, or hammer or other cable variations. */
    fun handle(bar: TechniqueCableBarFrame19): TechniqueCableCylinder19? {
        if (frame(bar) == null) return null
        return TechniqueCableCylinder19(
            bar.center - bar.gripAxis * HANDLE_HALF_LENGTH,
            bar.center + bar.gripAxis * HANDLE_HALF_LENGTH,
            HANDLE_RADIUS,
        )
    }

    /** Cable centreline is tangent at the lower, body-facing edge of the fixed sheave.
     * The bar centre→tangent direction also orients its small pivoting swivel. */
    fun frame(bar: TechniqueCableBarFrame19): TechniqueLowCableFrame19? {
        val p = bar.center
        val a = bar.gripAxis
        if (!p.valid() || !a.valid() || a.length() !in .999f..1.001f || abs(a.x) < .98f ||
            p.y !in 4500f..15000f || p.z !in 0f..6500f || abs(p.x) > 190f) return null

        val dy = p.y - pulleyCenter.y
        val dz = p.z - pulleyCenter.z
        val r = SHEAVE_RADIUS + CABLE_RADIUS
        val d2 = dy * dy + dz * dz
        if (dy <= r || dz >= -r || d2 <= r * r) return null
        val radial = r * r / d2
        val tangent = r * sqrt(d2 - r * r) / d2
        val exit = pulleyCenter + RigVector18(0f, dy * radial + dz * tangent, dz * radial - dy * tangent)
        val towardsPulley = (exit - p).unit()
        if (abs(towardsPulley.x) > MAX_LATERAL_FEED || abs(towardsPulley.dot(a)) > MAX_SWIVEL_TILT ||
            towardsPulley.y >= 0f || towardsPulley.z <= 0f) return null
        val swivelEnd = p + towardsPulley * SWIVEL_LENGTH
        val swivel = TechniqueCableCylinder19(p, swivelEnd, SWIVEL_RADIUS)
        val cable = TechniqueCableCylinder19(exit, swivelEnd, CABLE_RADIUS)
        if (cable.length < 800f ||
            minOf(exit.y, swivelEnd.y) <= stand.base.center.y + stand.base.halfExtent.y + CABLE_RADIUS + FLOOR_MARGIN ||
            maxOf(exit.z, swivelEnd.z) + CABLE_RADIUS >= stand.cheekLeft.center.z - stand.cheekLeft.halfExtent.z ||
            minOf(p.y, swivelEnd.y) - SWIVEL_RADIUS <= FLOOR_MARGIN) return null
        return TechniqueLowCableFrame19(swivel, cable)
    }

    /** Samples exact component-to-capsule surfaces, excluding intended bar/grip and sheave contacts. */
    fun checkSample(sample: TechniqueCableTrackSample19): TechniqueCableSampleCheck19 {
        if (!sample.phase.isFinite() || sample.phase !in 0f..1f) return rejected("Invalid phase")
        val frame = frame(sample.bar) ?: return rejected("Invalid cable path or stand clearance")
        if (sample.occupied.map { it.part }.toSet() != TechniqueCableBody19.entries.toSet() ||
            sample.occupied.any { !it.from.valid() || !it.to.valid() || it.radius !in 1f..6500f }) {
            return rejected("Missing or invalid conservative world-space body bounds")
        }
        var min = Float.POSITIVE_INFINITY
        // Boxes are enclosed by their sphere; intentionally conservative for body versus the fixed stand.
        val staticBoxes = listOf(stand.base, stand.post, stand.cheekLeft, stand.cheekRight)
        val staticRollers = listOf(stand.sheave, stand.axle, stand.flangeLeft, stand.flangeRight)
        for (body in sample.occupied) {
            for (box in staticBoxes) {
                val d = segmentDistance19(box.center, box.center, body.from, body.to) - box.halfExtent.length() - body.radius
                min = minOf(min, d)
            }
            for (roller in staticRollers) {
                val d = segmentDistance19(roller.from, roller.to, body.from, body.to) - roller.radius - body.radius
                min = minOf(min, d)
            }
        }
        for (component in listOf(frame.tautLine, frame.centerSwivel)) {
            for (body in sample.occupied) {
                val d = segmentDistance19(component.from, component.to, body.from, body.to) -
                    component.radius - body.radius
                min = minOf(min, d)
            }
        }
        return if (min < BODY_MARGIN) rejected("Cable, swivel or stand is too close to the supplied body bounds", min)
        else TechniqueCableSampleCheck19(true, min)
    }

    /** Dense caller-supplied observations, not a proof between sampled instants. */
    fun checkSampledLoop(samples: List<TechniqueCableTrackSample19>): TechniqueCableSampleCheck19 {
        if (samples.size !in 65..4097 || samples.first().phase != 0f || samples.last().phase != 1f ||
            samples.zipWithNext().any { (a,b) -> !(b.phase - a.phase in 0.000001f..(MAX_TRACK_GAP + .000001f)) }) {
            return rejected("Missing, unordered, or sparse loop samples")
        }
        val first = samples.first().bar
        val last = samples.last().bar
        if ((first.center - last.center).length() > 1f || (first.gripAxis - last.gripAxis).length() > .001f) {
            return rejected("Discontinuity at loop restart")
        }
        var min = Float.POSITIVE_INFINITY
        for (sample in samples) {
            val check = checkSample(sample)
            if (!check.accepted) return check
            min = minOf(min, check.minimumBodyClearance ?: return rejected("No clearance result"))
        }
        return TechniqueCableSampleCheck19(true, min)
    }

    private fun rejected(issue: String, clearance: Float? = null) =
        TechniqueCableSampleCheck19(false, clearance, issue)

    private fun RigVector18.valid() =
        x.isFinite() && y.isFinite() && z.isFinite() && abs(x) <= 50000f && abs(y) <= 50000f && abs(z) <= 50000f
}

/** Closest distance between two closed world-space segments, including point and parallel bounds.
 * Double scalar products avoid cancellation when long segments are nearly parallel. */
private fun segmentDistance19(a: RigVector18, b: RigVector18, c: RigVector18, d: RigVector18): Float {
    fun dotD(x: RigVector18, y: RigVector18) =
        x.x.toDouble() * y.x + x.y.toDouble() * y.y + x.z.toDouble() * y.z
    val u = b - a
    val v = d - c
    val w = a - c
    val uu = dotD(u,u)
    val vv = dotD(v,v)
    val uv = dotD(u,v)
    val uw = dotD(u,w)
    val vw = dotD(v,w)
    var best = Double.POSITIVE_INFINITY
    fun check(s: Double, t: Double) {
        val x = w.x + u.x * s - v.x * t
        val y = w.y + u.y * s - v.y * t
        val z = w.z + u.z * s - v.z * t
        best = minOf(best, x*x + y*y + z*z)
    }
    fun vAt(s: Double) = if (vv == 0.0) 0.0 else ((vw + uv*s)/vv).coerceIn(0.0,1.0)
    fun uAt(t: Double) = if (uu == 0.0) 0.0 else ((uv*t - uw)/uu).coerceIn(0.0,1.0)
    check(0.0,vAt(0.0));check(1.0,vAt(1.0));check(uAt(0.0),0.0);check(uAt(1.0),1.0)
    val delta = uu*vv - uv*uv
    if (delta > 0.0) {
        val s = (uv*vw - vv*uw)/delta
        val t = (uu*vw - uv*uw)/delta
        if (s in 0.0..1.0 && t in 0.0..1.0) check(s,t)
    }
    return sqrt(best).toFloat()
}
