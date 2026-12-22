package dev.rankedgym

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LinkPayload16(
    val version: Int = 1, val id: String, val kind: String, val round: Int, val slot: Int,
)

@Serializable
private data class StagePayload16(
    val id: String, val mass: Double, val unit: String, val repetitions: Int,
    val restAfterSeconds: Int? = null,
)

@Serializable
private data class ComplexPayload16(
    val version: Int = 1, val kind: String, val stages: List<StagePayload16>,
)

private val workoutJson16 = Json { encodeDefaults = true; explicitNulls = false }

fun encodeLink16(link:LinkPosition16):String =
    workoutJson16.encodeToString(LinkPayload16(1,link.id,link.kind.name,link.round,link.slot))

fun decodeLink16(raw:String):LinkPosition16 {
    require(raw.length <= 512)
    val row = workoutJson16.decodeFromString<LinkPayload16>(raw)
    require(row.version == 1)
    return LinkPosition16(row.id, GroupKind16.valueOf(row.kind), row.round, row.slot)
}

fun encodeComplex16(complex:ComplexWorkoutSet16):String =
    workoutJson16.encodeToString(ComplexPayload16(1,complex.kind.name,complex.stages.map {
        StagePayload16(it.id,it.mass,it.unit.name,it.repetitions,it.restAfterSeconds)
    }))

fun decodeComplex16(raw:String):ComplexWorkoutSet16 {
    require(raw.length <= 8192)
    val row = workoutJson16.decodeFromString<ComplexPayload16>(raw)
    require(row.version == 1)
    return ComplexWorkoutSet16(ComplexKind16.valueOf(row.kind), row.stages.map {
        StrengthStage16(it.id,it.mass,StageMass16.valueOf(it.unit),it.repetitions,it.restAfterSeconds)
    })
}

fun Effort.link16(): LinkPosition16? = link16Json?.let(::decodeLink16)
fun Effort.complex16(): ComplexWorkoutSet16? = complex16Json?.let(::decodeComplex16)

private fun ComplexKind16.rowKind16():SetKind = when(this) {
    ComplexKind16.DROP_SET -> SetKind.DROP
    ComplexKind16.REST_PAUSE -> SetKind.REST_PAUSE
    ComplexKind16.CLUSTER -> SetKind.CLUSTER
}

/**
 * Versioned wire format for a set's position and ordered stages; payload IDs are stable inside
 * one parent. A complex effort has zero placeholder weight/reps in compatibility columns:
 * all physical values live in stages, never in duplicated child effort rows.
 */
fun Effort.withStructure16(link: LinkPosition16?, complex: ComplexWorkoutSet16?): Effort {
    val linked = link?.let(::encodeLink16)
    if(complex == null) {
        require(complex16Json == null || typedLoadJson != null || reps in 1..999) { "A simple replacement needs a real load" }
        return copy(link16Json=linked,complex16Json=null)
    }
    require(!warmup)
    val staged = encodeComplex16(complex)
    return copy(link16Json=linked,complex16Json=staged,kg=0.0,reps=0,kind=complex.kind.rowKind16(),
        typedLoadJson=null,arms=null)
}

fun Effort.validateStructure16() {
    link16()
    complex16()?.let{
        require(!warmup && kind == it.kind.rowKind16() && kg == 0.0 && reps == 0 &&
            typedLoadJson == null && arms == null)
    }
}

internal fun validateWorkoutLinks16(items:List<Effort>) {
    val exactSlots = hashSetOf<Triple<String,Int,Int>>()
    val groupKinds = mutableMapOf<String,GroupKind16>()
    for (item in items) {
        item.validateStructure16()
        val linked = item.link16() ?: continue
        require(exactSlots.add(Triple(linked.id,linked.round,linked.slot))) { "Duplicate link slot" }
        require(groupKinds.putIfAbsent(linked.id,linked.kind)?.let { it == linked.kind } != false) { "Conflicting link kind" }
    }
}

/** Match repeated slots by stable movement ID and link position, not the displayed exercise name. */
fun Effort.repeatKey16(): PositionKey16 =
    PositionKey16(movementId ?: "legacy:" + muscle.name + ":" + name.trim().lowercase(java.util.Locale.ROOT),link16())

internal fun Effort.sameWorkoutStructure16(other: Effort): Boolean {
    val a = link16()
    val b = other.link16()
    if ((a==null)!=(b==null) || a?.kind!=b?.kind || a?.round!=b?.round || a?.slot!=b?.slot) return false
    val c = complex16()
    val d = other.complex16()
    if ((c==null)!=(d==null) || c?.kind!=d?.kind) return false
    return c?.stages?.map { it.copy(id="_") } == d?.stages?.map { it.copy(id="_") }
}

private data class NoteFingerprint16(val count:Int,val seconds:Int?,val kg:Double?)

/** Lossless original units remain on the record. Duplicate import compares an explicit compatible
 * simple physical value; staged/bilateral/assistance observations are never collapsed into it. */
internal fun sameNoteImport16(a:List<Effort>,b:List<Effort>):Boolean {
    fun row(e:Effort):NoteFingerprint16? {
        if(e.link16Json!=null || e.complex16Json!=null || e.arms!=null || e.warmup || e.assisted ||
            e.techniqueViolation) return null
        val typed=e.typedLoad15()
        if(typed==null) {
            return when {
                e.kind==SetKind.HOLD -> NoteFingerprint16(0,e.holdSeconds15(),null)
                e.kind==SetKind.WORK && e.reps in 1..999 && e.kg in 0.0..2000.0 ->
                    NoteFingerprint16(e.reps,null,e.kg)
                else -> null
            }
        }
        return when(typed.kind) {
            LoadKind15.EXTERNAL -> if(typed.entry==MassEntry15.EQUIPMENT && e.kind==SetKind.WORK)
                NoteFingerprint16(typed.reps!!,null,typed.strengthKg()) else null
            LoadKind15.BODYWEIGHT -> if(e.kind==SetKind.WORK) NoteFingerprint16(typed.reps!!,null,0.0) else null
            LoadKind15.HOLD -> NoteFingerprint16(0,typed.seconds,null)
            else -> null
        }
    }

    return a.size==b.size && a.isNotEmpty() && a.zip(b).all { (x,y) ->
        val same = if(x.movementId!=null && y.movementId!=null) x.movementId==y.movementId
            else x.name.trim().equals(y.name.trim(),true)
        val rx=row(x)
        val ry=row(y)
        same && x.side15==y.side15 && rx!=null && ry!=null &&
            rx.count==ry.count && rx.seconds==ry.seconds &&
            if(rx.kg==null || ry.kg==null) rx.kg==ry.kg else kotlin.math.abs(rx.kg-ry.kg)<1e-7
    }
}
