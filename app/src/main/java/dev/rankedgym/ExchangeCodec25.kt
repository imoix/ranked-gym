package dev.rankedgym

import java.time.LocalDate
import kotlinx.serialization.json.*

/** A neutral, inert transport tree. Preserve optional/null distinctions and array order. */
data class ExchangeDoc25(val version:Int, val kind:String, val payload:JsonObject)

object ExchangeCodec25 {
    const val MAX_BYTES = 256_000
    fun decode(raw:String):ExchangeDoc25 {
        require(raw.length<=MAX_BYTES && raw.toByteArray(Charsets.UTF_8).size<=MAX_BYTES) { "Exchange exceeds 256000 bytes" }
        val trimmed=raw.trim(' ','\r','\n','\t')
        val fenced=trimmed.startsWith("```")
        val text=if(fenced) {
            require(trimmed.endsWith("```") && trimmed.length>=6)
            trimmed.removeSuffix("```").removePrefix("```").removePrefix("json").trim(' ','\r','\n','\t')
        } else trimmed
        try {
            LexicalGuard25(text).check()
            val root=Json.parseToJsonElement(text).obj25()
            return when(val version=root.int25("version",1..2)) {
                1 -> {
                    require(raw.length<=50000)
                    root.fields25("version days")
                    validateLegacy25(root)
                    ExchangeDoc25(version,"program",JsonObject(root-"version"))
                }
                2 -> {
                    root.fields25("version type payload")
                    val kind=root.text25("type",7)
                    val payload=root.getValue("payload").obj25()
                    when(kind) { "program" -> validateProgram25(payload); "recipe" -> validateRecipe25(payload); else -> error("Unknown type") }
                    ExchangeDoc25(version,kind,payload)
                }
                else -> error("Unknown version")
            }
        } catch(e:RuntimeException) {
            // Never echo untrusted source text into error UI or telemetry.
            throw IllegalArgumentException("Invalid exchange document",e)
        }
    }

    fun encode(doc:ExchangeDoc25):String {
        val raw=buildJsonObject {
            put("version",doc.version)
            if(doc.version==1) {
                require(doc.kind=="program" && doc.payload.keys==setOf("days"))
                put("days",doc.payload.getValue("days"))
            } else { put("type",doc.kind);put("payload",doc.payload) }
        }.toString()
        require(decode(raw)==doc)
        return raw
    }
}

internal fun JsonElement.obj25():JsonObject = this as? JsonObject ?: throw IllegalArgumentException("Expected object")
internal fun JsonObject.fields25(required:String,optional:String="") {
    val req=required.split(' ').filter(String::isNotEmpty).toSet()
    val allowed=req+optional.split(' ').filter(String::isNotEmpty)
    require(keys.containsAll(req) && allowed.containsAll(keys))
}
internal fun JsonObject.arr25(key:String,bounds:IntRange,optional:Boolean=false):List<JsonElement> {
    if(key !in this && optional) return emptyList()
    val a=get(key) as? JsonArray ?: throw IllegalArgumentException("Expected array")
    require(a.size in bounds);return a
}
internal fun JsonObject.text25(key:String,max:Int,trim:Boolean=false):String {
    val v=get(key) as? JsonPrimitive ?: throw IllegalArgumentException("Expected text")
    require(v.isString);val s=if(trim) v.content.trim() else v.content
    require(s.isNotBlank() && s.length<=max && s.none(Char::isISOControl));return s
}
private fun validId25(s:String)=s.isNotEmpty() && s.length<=120 && s.all { it.isLetterOrDigit() || it in "._:-" }
internal fun JsonObject.id25(key:String):String=text25(key,120).also { require(validId25(it)) }
internal fun JsonObject.num25(key:String,range:ClosedFloatingPointRange<Double>):Double {
    val v=get(key) as? JsonPrimitive ?: throw IllegalArgumentException("Expected number")
    require(!v.isString && v!=JsonNull)
    val n=v.doubleOrNull ?: throw IllegalArgumentException("Invalid number")
    require(n.isFinite() && n in range)
    // Do not silently collapse an out-of-range tiny negative or positive to zero.
    require(n!=0.0 || java.math.BigDecimal(v.content).signum()==0)
    return n
}
internal fun JsonObject.int25(key:String,range:IntRange):Int {
    val v=get(key) as? JsonPrimitive ?: throw IllegalArgumentException("Expected integer")
    require(!v.isString && v!=JsonNull);val n=v.intOrNull ?: throw IllegalArgumentException("Invalid integer")
    require(n in range);return n
}
internal fun JsonObject.bool25(key:String):Boolean {
    val v=get(key) as? JsonPrimitive ?: throw IllegalArgumentException("Expected boolean")
    require(!v.isString);return requireNotNull(v.booleanOrNull)
}
internal fun JsonObject.present25(key:String)=key in this && get(key)!=JsonNull
private fun JsonObject.title25(max:Int)=text25("title",max).also { require(it==it.trim()) }
private fun validateLegacy25(root:JsonObject) {
    val titles=mutableSetOf<String>()
    root.arr25("days",1..31).forEach { d ->
        val day=d.obj25();day.fields25("title items");require(titles.add(day.text25("title",40,true)))
        val seen=mutableSetOf<String>()
        day.arr25("items",1..30).forEach { e ->
            val s=e.obj25();s.fields25("exercise sets reps","movementId kg steps")
            val name=s.text25("exercise",80,true)
            val id=if(s.present25("movementId")) s.text25("movementId",120,true).also { require(validId25(it)) } else name
            require(seen.add(id))
            val work=s.int25("sets",1..20);s.int25("reps",1..200)
            if(s.present25("kg")) s.num25("kg",0.0..2000.0)
            if("steps" in s) {
                val warm=s.arr25("steps",1..28).map {
                    val t=it.obj25();t.fields25("reps","kg warmup");t.int25("reps",1..200)
                    if(t.present25("kg")) t.num25("kg",0.0..2000.0)
                    if("warmup" in t) t.bool25("warmup") else false
                }
                require(warm.count { !it }==work);warmSequence25(warm)
            }
        }
    }
}
private fun warmSequence25(flags:List<Boolean>) {
    val first=flags.takeWhile { it }.size
    require(first<=8 && flags.size-first in 1..20 && flags.drop(first).none { it })
}

private data class Ids25(val slots:MutableSet<String> = mutableSetOf(),val sets:MutableSet<String> = mutableSetOf(),
    val groups:MutableSet<String> = mutableSetOf(),val days:MutableSet<String> = mutableSetOf())
private fun validateDay25(d:JsonObject,unit:String,ids:Ids25) {
    d.fields25("id title slots");require(ids.days.add(d.id25("id")));d.title25(40)
    val moves=mutableSetOf<String>()
    val groups=mutableMapOf<String,MutableList<Int>>()
    d.arr25("slots",1..30).forEachIndexed { index,slot ->
        val s=slot.obj25();s.fields25("id exerciseId name sets","supersetId")
        require(ids.slots.add(s.id25("id")) && moves.add(s.id25("exerciseId")));s.text25("name",80)
        if(s.present25("supersetId")) groups.getOrPut(s.id25("supersetId")) { mutableListOf() }.add(index)
        warmSequence25(s.arr25("sets",1..28).map {
            val row=it.obj25();row.fields25("id reps warmup","load intensity")
            require(ids.sets.add(row.id25("id")));row.int25("reps",1..200)
            if(row.present25("load")) {
                val weight=row.num25("load",0.0..(if(unit=="kg") 2000.0 else 2000.0/0.45359237))
                require((if(unit=="kg") weight else weight*0.45359237)<=2000.0)
            }
            if(row.present25("intensity")) {
                val pct=row.getValue("intensity").obj25();pct.fields25("type value")
                when(pct.text25("type",3)) {
                    "rir" -> pct.int25("value",0..10)
                    "rpe" -> pct.num25("value",1.0..10.0)
                    else -> error("Unsupported intensity")
                }
            }
            row.bool25("warmup")
        })
    }
    groups.forEach { (k,p)->require(ids.groups.add(k) && p.size>=2 && p.last()-p.first()+1==p.size) }
}
private fun validateProgram25(p:JsonObject) {
    p.fields25("id title unit days","weeks progression");p.id25("id");p.title25(40)
    val unit=p.text25("unit",2);require(unit=="kg" || unit=="lb")
    val base=p.arr25("days",1..31).map { it.obj25() };val ids=Ids25()
    base.forEach { validateDay25(it,unit,ids) }
    val wids=mutableSetOf<String>();val allSlots=ids.slots.toMutableSet()
    p.arr25("weeks",0..12,true).forEach { e ->
        val w=e.obj25();w.fields25("id deload days","fixed");require(wids.add(w.id25("id")));w.bool25("deload")
        val overrides=w.arr25("days",0..31).map { it.obj25() }
        val byId=overrides.associateBy { it.id25("id") }
        require(byId.size==overrides.size && ids.days.containsAll(byId.keys))
        val effectiveIds=Ids25()
        base.forEach { day-> validateDay25(byId[day.id25("id")] ?: day,unit,effectiveIds) }
        allSlots+=effectiveIds.slots
        if(w.present25("fixed")) {
            val f=w.getValue("fixed").obj25()
            f.keys.forEach { require(it in setOf("1","2","3","4","5","6","7") && f.id25(it) in ids.days) }
        }
    }
    val rules=mutableSetOf<String>()
    p.arr25("progression",0..1000,true).forEach {
        val r=it.obj25();r.fields25("slotId mode stepKg minReps maxReps reserve percentages","cycleStart")
        val id=r.id25("slotId");require(id in allSlots && rules.add(id))
        val mode=r.text25("mode",12);require(mode in setOf("MANUAL","LINEAR","DOUBLE","PERCENT","RIR_RPE"))
        r.num25("stepKg",0.001..20.0);require(r.int25("minReps",1..200)<r.int25("maxReps",1..200))
        r.int25("reserve",0..5)
        val pc=r.arr25("percentages",1..12);pc.forEach { el->JsonObject(mapOf("n" to el)).int25("n",1..100) }
        if(r.present25("cycleStart")) { val date=r.text25("cycleStart",10);val d=LocalDate.parse(date)
            require(d.year in 1970..9999 && d.toString()==date) }
        require(mode!="PERCENT" || pc.size==1 || r.present25("cycleStart"))
    }
}
private fun validateRecipe25(p:JsonObject) {
    val id=Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")
    p.fields25("id title cookedGrams servings ingredients");require(id.matches(p.id25("id")));p.title25(120)
    p.int25("servings",1..1000);p.num25("cookedGrams",0.001..1_000_000.0)
    val seen=mutableSetOf<String>()
    p.arr25("ingredients",1..100).forEach { e->
        val i=e.obj25();i.fields25("id name grams","energyKcal proteinG fatG carbsG")
        require(id.matches(i.id25("id")) && seen.add(i.id25("id")))
        i.text25("name",120);i.num25("grams",0.001..1_000_000.0)
        listOf("energyKcal","proteinG","fatG","carbsG").forEach { k -> if(i.present25(k)) i.num25(k,0.0..1_000_000.0) }
    }
}
