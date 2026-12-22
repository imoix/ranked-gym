package dev.rankedgym

import kotlinx.serialization.json.*

/** Export one selected program/block; never include ledgers, history, or calendar changes.
 * Optional original is the validated local import associated with this program, not another
 * user's plan. Reuse an exact lb spelling/unknown sentinel only when its projection matches. */
fun programExchange25(
    program:ProgramSnapshot17,block:ProgramBlock17?=null,rules:List<ProgramSlotRule17> = emptyList(),
    original:ExchangeDoc25?=null,
):ExchangeDoc25 {
    require(block==null || block.compatible(program))
    val source=original?.also { ExchangeCodec25.encode(it) }?.takeIf {
        it.kind=="program" && it.version==2 && it.payload.id25("id")==program.programId }?.payload
    val unit=source?.text25("unit",2) ?: "kg"
    fun children(obj:JsonObject?,key:String)= (obj?.get(key) as? JsonArray).orEmpty().associate { e->
        val c=e.obj25();c.id25("id") to c
    }
    fun day(d:ProgramDay17,oldDay:JsonObject?):JsonObject=buildJsonObject {
        put("id",d.id);put("title",d.title)
        val bySlot=children(oldDay,"slots")
        putJsonArray("slots"){ d.slots.forEach { s -> add(buildJsonObject {
            val oldSlot=bySlot[s.id]?.takeIf { it.id25("exerciseId")==s.movementId }
            put("id",s.id);put("exerciseId",s.movementId);put("name",s.recordedName)
            if(s.linkId!=null) put("supersetId",s.linkId) else if(oldSlot?.containsKey("supersetId")==true) put("supersetId",JsonNull)
            val rows=children(oldSlot,"sets")
            putJsonArray("sets") { s.steps.forEach { row->add(buildJsonObject {
                val g=row.goal;val old=rows[row.id]
                put("id",row.id);put("reps",g.reps);put("warmup",g.warm)
                val exact=old?.get("load");val oldAmount=(exact as? JsonPrimitive)?.doubleOrNull
                val oldKg=if(unit=="lb") oldAmount?.times(0.45359237) else oldAmount
                when {
                    old!=null && oldKg==g.kg -> if(exact!=null) put("load",exact)
                    g.kg!=null -> put("load",if(unit=="lb") requireNotNull(g.kg)/0.45359237 else requireNotNull(g.kg))
                    else -> put("load",JsonNull)
                }
                old?.get("intensity")?.let { put("intensity",it) }
            }) } }
        }) } }
    }
    val payload=buildJsonObject {
        put("id",program.programId);put("title",program.name);put("unit",unit)
        val base=children(source,"days")
        putJsonArray("days"){ program.days.forEach { add(day(it,base[it.id])) } }
        val oldWeeks=children(source,"weeks")
        if(block!=null || source?.containsKey("weeks")==true) putJsonArray("weeks"){
            block?.weeks?.forEach { w->add(buildJsonObject {
                val old=oldWeeks[w.id]
                put("id",w.id);put("deload",w.deload)
                val oldDays=children(old,"days")
                putJsonArray("days"){ w.days.values.forEach { add(day(it,oldDays[it.id] ?: base[it.id])) } }
                if(w.fixed!=null) putJsonObject("fixed"){ w.fixed.orEmpty().forEach { (k,v)->put(k.toString(),v) } }
                else if(old?.containsKey("fixed")==true) put("fixed",JsonNull)
            }) }
        }
        val activeRules=rules.filter { it.programId==program.programId }
        if(activeRules.isNotEmpty() || source?.containsKey("progression")==true) putJsonArray("progression") {
            activeRules.forEach { a->val r=a.selected;add(buildJsonObject {
                put("slotId",a.slotId);put("mode",r.mode.name);put("stepKg",r.stepKg);put("minReps",r.minReps)
                put("maxReps",r.maxReps);put("reserve",r.reserve);putJsonArray("percentages"){r.percentages.forEach(::add)}
                r.cycleStart?.let { put("cycleStart",it.toString()) }
            }) }
        }
    }
    return ExchangeDoc25(2,"program",payload).also { ExchangeCodec25.encode(it) }
}

/** Export measured quantities and known nutrient totals only. Other private/local source and
 * revision metadata deliberately stays in the recipe store. Unsupported magnitudes fail rather
 * than being clamped; absence of nutrients never becomes zero. */
fun recipeExchange25(recipe:RecipeVersion21):ExchangeDoc25 {
    recipe.validated()
    return ExchangeDoc25(2,"recipe", buildJsonObject {
        put("id",recipe.recipeId);put("title",recipe.title);put("cookedGrams",recipe.cookedGrams);put("servings",recipe.servingCount)
        putJsonArray("ingredients"){recipe.ingredients.forEach { i->add(buildJsonObject {
            put("id",i.id);put("name",i.name);put("grams",requireNotNull(i.grams))
            i.macros.energyKcal?.let { put("energyKcal",it) };i.macros.proteinG?.let { put("proteinG",it) }
            i.macros.fatG?.let { put("fatG",it) };i.macros.carbsG?.let { put("carbsG",it) }
        }) } }
    }).also { ExchangeCodec25.encode(it) }
}
