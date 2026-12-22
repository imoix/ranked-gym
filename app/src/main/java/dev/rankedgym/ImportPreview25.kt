package dev.rankedgym

import kotlinx.serialization.json.*
import java.util.UUID

/** Values only. There is no Context, DAO, preference editor or workout journal in this layer. */
sealed interface PreparedImport25 {
    data class Program(
        val expectedGeneration: Long?,
        val draft: ProgramWorkspace17,
        val exchange: ExchangeDoc25,
    ) : PreparedImport25
    data class Recipe(val recipe: RecipeVersion21) : PreparedImport25
}

data class ImportDiffRow25(val op: Char, val ru: String, val en: String = ru)
data class ImportPreview25(val action: PreparedImport25, val changes: List<ImportDiffRow25>)

private fun JsonObject.list25(k:String) = (this[k] as? JsonArray).orEmpty().map { it.jsonObject }
private fun JsonObject.str25(k:String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()

/** Only legacy documents with no stable movementId may resolve by name. A claimed but
 * unknown ID never becomes trusted merely because its accompanying label looks familiar. */
fun unresolvedImports25(doc:ExchangeDoc25,book:ExerciseBook):Map<String,String> {
    if(doc.kind!="program") return emptyMap()
    val missing=linkedMapOf<String,String>()
    val known=book.visible().mapTo(hashSetOf()) { it.id }
    val days=doc.payload.list25("days")+doc.payload.list25("weeks").flatMap { it.list25("days") }
    for(day in days) for(slot in day.list25(if(doc.version==1) "items" else "slots")) {
        val name=requireNotNull(slot.str25(if(doc.version==1) "exercise" else "name"))
        val id=slot.str25(if(doc.version==1) "movementId" else "exerciseId")
        val key=id ?: name
        val unresolved=if(id!=null) id !in known else book.find(name)?.id !in known
        if(unresolved) missing.putIfAbsent(key,name)
    }
    return missing.toMap()
}

private fun slotText25(slot:ProgramSlot17,en:Boolean):String {
    val steps=slot.steps.joinToString(", ") { (_,s) ->
        val load=s.kg?.let { " × $it " + if(en) "kg" else "кг" } ?: ""
        (if(s.warm) (if(en) "warm-up " else "разм. ") else "") + s.reps + load
    }
    return "${slot.recordedName} [${slot.movementId}]: $steps" + (slot.linkId?.let {
        (if(en) " · superset " else " · связка ") + it
    } ?: "")
}

internal fun programImportDiff25(old:ProgramSnapshot17?,next:ProgramSnapshot17):List<ImportDiffRow25> = buildList {
    fun row(op:Char,ru:String,en:String=ru){add(ImportDiffRow25(op,ru,en))}
    fun slot(op:Char,day:String,s:ProgramSlot17){row(op,"$day / "+slotText25(s,false),"$day / "+slotText25(s,true))}
    if(old==null) row('+',next.name)
    else row('↔',"Активный план: ${old.name} → ${next.name}","Active plan: ${old.name} → ${next.name}")
    val priorDays=old?.days.orEmpty()
    val oldDays=priorDays.toMutableList()
    fun ProgramDay17.match(d:ProgramDay17):Boolean=id==d.id || title==d.title
    val paired=next.days.map { n ->
        val o=oldDays.firstOrNull { it.id==n.id } ?: oldDays.firstOrNull { it.match(n) && next.days.none { d->d.id==it.id } }
        if(o!=null) oldDays.remove(o)
        o to n
    }
    for((o,n) in paired) {
        if(o==null) {
            row('+',"День: ${n.title}","Day: ${n.title}")
            n.slots.forEach { slot('+',n.title,it) }
            continue
        }
        if(o.title!=n.title)row('↔',"${o.title} → ${n.title}")
        val remaining=o.slots.toMutableList()
        val oldOrder=mutableListOf<String>()
        for(s in n.slots){
            val t=remaining.firstOrNull { it.id==s.id } ?: remaining.firstOrNull { it.movementId==s.movementId && n.slots.none { ns->ns.id==it.id } }
            if(t==null)slot('+',n.title,s)
            else {
                remaining.remove(t);oldOrder.add(t.id)
                if(t.movementId!=s.movementId || t.steps.map { it.goal }!=s.steps.map { it.goal } || t.linkId!=s.linkId || t.recordedName!=s.recordedName)
                    row('↔',"${n.title} / ${slotText25(t,false)} → ${slotText25(s,false)}","${n.title} / ${slotText25(t,true)} → ${slotText25(s,true)}")
            }
        }
        remaining.forEach { slot('−',o.title,it) }
        if(oldOrder!=o.slots.map { it.id }.filter { it in oldOrder })
            row('↔',"Порядок в дне ${n.title}: ${n.slots.joinToString { it.recordedName }}","Order in ${n.title}: ${n.slots.joinToString { it.recordedName }}")
    }
    oldDays.forEach { d -> row('−',"День: ${d.title}","Day: ${d.title}");d.slots.forEach { slot('−',d.title,it) } }
    val order=paired.mapNotNull { it.first?.id }
    if(order!=priorDays.map { it.id }.filter { it in order })
        row('↔',"Порядок дней: ${next.days.joinToString { it.title }}","Day order: ${next.days.joinToString { it.title }}")
}

private fun programDetails25(doc:ExchangeDoc25):List<ImportDiffRow25> = buildList {
    if(doc.version!=2)return@buildList
    val p=doc.payload
    fun addDetail(ru:String,en:String){add(ImportDiffRow25('+',ru,en))}
    addDetail("Единицы файла: ${p.str25("unit")}","File units: ${p.str25("unit")}")
    fun intensities(prefix:String,day:JsonObject) {
        day.list25("slots").forEach { s -> s.list25("sets").forEachIndexed { i,t ->
            val intensity=t["intensity"] as? JsonObject
            if(intensity!=null) {
                val detail="$prefix${day.str25("title")} / ${s.str25("name")} #${i+1}: ${intensity.str25("type")?.uppercase()} ${intensity.str25("value")}"
                addDetail(detail,detail)
            }
        } }
    }
    p.list25("days").forEach { intensities("",it) }
    for(w in p.list25("weeks")) {
        val id=w.str25("id").orEmpty()
        val ru=if(w.str25("deload")=="true") " (разгрузка)" else ""
        val en=if(ru.isNotEmpty()) " (deload)" else ""
        addDetail("Шаблон недели $id$ru","Week template $id$en")
        (w["fixed"] as? JsonObject)?.forEach { (key,day) -> addDetail("Неделя $id · день $key: ${day.jsonPrimitive.content}","Week $id · day $key: ${day.jsonPrimitive.content}") }
        w.list25("days").forEach { day->
            day.list25("slots").forEach { s->
                val sets=s.list25("sets").joinToString { t ->
                    val warm=if(t.str25("warmup")=="true") "*" else ""
                    "$warm${t.str25("reps")} × ${t.str25("load") ?: "?"} ${p.str25("unit")}"
                }
                val detail="$id / ${day.str25("title")} / ${s.str25("name")}: $sets"
                addDetail(detail,detail)
            }
            intensities("$id / ",day)
        }
    }
    p.list25("progression").forEach { r->
        val detail=r.entries.joinToString { (k,v)->"$k=$v" }
        addDetail("Прогрессия: $detail","Progression: $detail")
    }
}

/** The incoming IDs cannot overwrite a stored object or make a recipe append to an existing
 * version. Alternate and archived programs, workout receipts and dated calendars survive. */
fun prepareExchangeImport25(doc:ExchangeDoc25,book:ExerciseBook,mapping:Map<String,String>,
    workspace:ProgramWorkspace17,expectedGeneration:Long?,localId:String=UUID.randomUUID().toString()
):ImportPreview25 {
    require(expectedGeneration==null || expectedGeneration==workspace.generation)
    val required=unresolvedImports25(doc,book)
    val known=book.visible().mapTo(hashSetOf()){ it.id }
    require(required.keys==mapping.keys && mapping.values.all { it in known }) { "mapping" }
    if(doc.kind=="recipe"){
        val recipe=doc.toRecipeImport25(localId)
        val changes=buildList {
            add(ImportDiffRow25('+',"Новый рецепт: ${recipe.title}","New recipe: ${recipe.title}"))
            for(s in recipe.ingredients) {
                val n=s.macros
                val ru="${s.name}: ${s.grams} г · ${n.energyKcal ?: "?"} ккал · Б ${n.proteinG ?: "?"} / Ж ${n.fatG ?: "?"} / У ${n.carbsG ?: "?"}"
                val en="${s.name}: ${s.grams} g · ${n.energyKcal ?: "?"} kcal · P ${n.proteinG ?: "?"} / F ${n.fatG ?: "?"} / C ${n.carbsG ?: "?"}"
                add(ImportDiffRow25('+',ru,en))
            }
            add(ImportDiffRow25('+',"Выход: ${recipe.cookedGrams} г · порций: ${recipe.servingCount}","Cooked yield: ${recipe.cookedGrams} g · servings: ${recipe.servingCount}"))
        }
        return ImportPreview25(PreparedImport25.Recipe(recipe),changes)
    }
    require(doc.kind=="program" && localId !in workspace.ledgers)
    val parts=doc.toProgramImport25(book,mapping,localId)
    val ledger=ProgramLedger17(listOf(parts.program))
    require(parts.program.programId==localId && parts.program.revision==1L)
    val draft=workspace.copy(
        ledgers=workspace.ledgers + (localId to ledger),activeId=localId,
        blocks=workspace.blocks + listOfNotNull(parts.block),
        rules=workspace.rules + parts.rules,
    )
    val diff=buildList {
        for((key,to) in mapping) {
            val m=requireNotNull(book.resolve(to))
            add(ImportDiffRow25('↔',"Сопоставление: ${required[key]} [$key] → ${m.name} [$to]",
                "Mapping: ${required[key]} [$key] → ${m.en} [$to]"))
        }
        addAll(programImportDiff25(workspace.active,parts.program))
        val oldId=workspace.activeId
        if(oldId!=null){
            val calendar=workspace.calendars[oldId]
            if(calendar!=null && calendar!=ProgramCalendar17(ProgramSequence17()))
                add(ImportDiffRow25('−',"Расписание прежнего плана остаётся у него и не переносится на новую копию.",
                    "The previous schedule stays with its original plan, not the new copy."))
            for(rule in workspace.rules.filter { it.programId==oldId })
                add(ImportDiffRow25('−',"Прежнее правило остаётся у старого плана: ${rule.slotId} / ${rule.selected.mode}",
                    "Rule retained only by the old plan: ${rule.slotId} / ${rule.selected.mode}"))
        }
        addAll(programDetails25(parts.exchange))
    }
    return ImportPreview25(PreparedImport25.Program(expectedGeneration,draft,parts.exchange),diff)
}
