package dev.rankedgym

import java.time.LocalDate
import kotlinx.serialization.json.*

/** Commit exchange along with the imported snapshot. A17 has no column for set intensity
 * or original display units; the validated wire is the lossless source for re-export. */
data class ProgramParts25(
    val program:ProgramSnapshot17,val block:NamedProgramBlock17?,
    val rules:List<ProgramSlotRule17>,val exchange:ExchangeDoc25,
)

fun ExchangeDoc25.toProgramImport25(book:ExerciseBook,mapping:Map<String,String>,localId:String):ProgramParts25 {
    ExchangeCodec25.encode(this) // Public data class may have been constructed manually.
    require(kind=="program" && localId.length in 1..80 && localId.all { it.isLetterOrDigit() || it in "._:-" })
    val catalog=book.all.associateBy { it.id }
    fun actual(key:String,nameOnly:Boolean):Movement {
        val explicit=mapping[key]
        val result=if(explicit!=null) catalog[explicit] else if(nameOnly) book.find(key) else catalog[key]
        return requireNotNull(result?.takeIf { it.id !in book.hidden }) { "Unresolved exercise" }
    }
    if(version==1) {
        val days=payload.arr25("days",1..31).map { d->
            val day=d.obj25()
            val items=day.arr25("items",1..30).map { e->
                val item=e.obj25();val name=item.text25("exercise",80,true)
                val key=if(item.present25("movementId")) item.text25("movementId",120,true) else null
                val resolved=actual(key ?: name,key==null)
                JsonObject(item+("movementId" to JsonPrimitive(resolved.id)))
            }
            JsonObject(day+("items" to JsonArray(items)))
        }
        val wire=copy(payload=JsonObject(mapOf("days" to JsonArray(days))))
        val legacy=parsePlan(ExchangeCodec25.encode(wire),book)
        return ProgramParts25(migratePlan17(localId,"Import v1",legacy) { book.find(it)?.id },null,emptyList(),wire)
    }
    val src=payload
    val kg=src.text25("unit",2)=="kg"
    fun mappedDay(d:JsonObject):JsonObject {
        val slots=d.arr25("slots",1..30).map { e->
            val s=e.obj25();val old=s.id25("exerciseId");val target=actual(old,false)
            JsonObject(s+("exerciseId" to JsonPrimitive(target.id))+
                ("name" to JsonPrimitive(if(old==target.id) s.text25("name",80) else target.name)))
        }
        return JsonObject(d+("slots" to JsonArray(slots)))
    }
    val mapped=src.toMutableMap()
    mapped["id"]=JsonPrimitive(localId)
    mapped["days"]=JsonArray(src.arr25("days",1..31).map { mappedDay(it.obj25()) })
    if("weeks" in src) mapped["weeks"]=JsonArray(src.arr25("weeks",0..12).map { e->
        val week=e.obj25()
        JsonObject(week+("days" to JsonArray(week.arr25("days",0..31).map { mappedDay(it.obj25()) })))
    })
    val wire=copy(payload=JsonObject(mapped))
    ExchangeCodec25.encode(wire) // includes collisions between resolved exercise IDs
    fun day(d:JsonObject)=ProgramDay17(d.id25("id"), d.text25("title",40),d.arr25("slots",1..30).map { e->
        val s=e.obj25();ProgramSlot17(s.id25("id"),s.id25("exerciseId"),s.text25("name",80),s.arr25("sets",1..28).map { item->
            val row=item.obj25();val load=if(row.present25("load"))row.getValue("load").jsonPrimitive.double else null
            ProgramStep17(row.id25("id"),SetGoal(row.int25("reps",1..200),load?.let { if(kg) it else it*0.45359237 },row.bool25("warmup")))
        },if(s.present25("supersetId"))s.id25("supersetId") else null)
    })
    val p=wire.payload
    val program=ProgramSnapshot17(localId,1,p.text25("title",40),p.arr25("days",1..31).map { day(it.obj25()) })
    val weeks=p.arr25("weeks",0..12,true).map { e->
        val x=e.obj25();val days=x.arr25("days",0..31).map { day(it.obj25()) }
        val fixed=if(x.present25("fixed")) x.getValue("fixed").obj25().map { (k,v)->k.toInt() to v.jsonPrimitive.content }.toMap() else null
        ProgramWeek17(x.id25("id"),days.associateBy { it.id },fixed,x.bool25("deload"))
    }
    val block=if(weeks.isEmpty()) null else NamedProgramBlock17(program.name,ProgramBlock17("$localId:block",1,localId,weeks).also { require(it.compatible(program)) })
    val rules=p.arr25("progression",0..1000,true).map { e->
        val r=e.obj25();ProgramSlotRule17(localId,r.id25("slotId"),ProgramProgressRule17(
            ProgramProgressMode17.valueOf(r.text25("mode",12)),r.num25("stepKg",0.001..20.0),r.int25("minReps",1..200),
            r.int25("maxReps",1..200),r.int25("reserve",0..5),r.arr25("percentages",1..12).map { it.jsonPrimitive.int },
            if(r.present25("cycleStart")) LocalDate.parse(r.text25("cycleStart",10)) else null))
    }
    return ProgramParts25(program,block,rules,wire)
}

/** A recipe uses weighed, inert custom-source snapshots. It does not create catalogue products,
 * diary entries, nutrition goals, or supplement doses. Imported source facts are not verified. */
fun ExchangeDoc25.toRecipeImport25(localId:String):RecipeVersion21 {
    ExchangeCodec25.encode(this)
    require(version==2 && kind=="recipe" && localId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,79}")))
    val p=payload
    return RecipeVersion21(recipeId=localId,title=p.text25("title",120),ingredients=p.arr25("ingredients",1..100).map { e->
        val i=e.obj25();val g=i.num25("grams",0.001..1_000_000.0)
        fun macro(k:String):Double?=if(i.present25(k))i.num25(k,0.0..1_000_000.0) else null
        val id=i.id25("id")
        MealPortionSnapshot20(id=id,name=i.text25("name",120),source="CUSTOM",productKey="custom:exchange-"+foodKey25(localId,id),
            sourceRelease="exchange-v2",basis=FoodBasis20.PER_100_GRAMS,amount=g,unit=FoodUnit20.GRAM,grams=g,
            macros=FoodMacrosSnapshot20(macro("energyKcal"),macro("proteinG"),macro("fatG"),macro("carbsG")))
    },cookedGrams=p.num25("cookedGrams",0.001..1_000_000.0),servingCount=p.int25("servings",1..1000)).validated()
}
private fun foodKey25(recipe:String,ingredient:String):String =
    java.util.UUID.nameUUIDFromBytes((recipe+":"+ingredient).toByteArray(Charsets.UTF_8)).toString()
