package dev.rankedgym

import androidx.room.withTransaction
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

internal const val MAX_WATER_PORTION_ML21=50_000
internal const val MAX_WATER_GLASS_ML21=2_000
internal const val WATER_GENERATION_SLOT21="water21/restore-generation"
private const val WATER_WIDGET_SLOT21="water21/widget/"
private val WATER_TOKEN21=Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")

internal fun waterDate21(today:LocalDate,picked:String?):LocalDate =
    picked?.takeIf(::validDay20)?.let(LocalDate::parse) ?: today

internal fun waterAmount21(raw:String,minimum:Int,maximum:Int):Int? {
    val clean=raw.trim()
    if(!clean.matches(Regex("[0-9]{1,6}([.,]0{1,3})?"))) return null
    return clean.takeWhile { it in '0'..'9' }.toIntOrNull()?.takeIf { it in minimum..maximum }
}

internal data class Water21Day(val day:LocalDate,val portions:List<Entry>,val amountMl:Long) {
    fun progress(goalMl:Int):Int=amountMl.coerceIn(0,goalMl.coerceAtLeast(0).toLong()).toInt()
}

internal fun waterProjection21(day:LocalDate,entries:List<Entry>):Water21Day {
    val stamp=day.toString()
    val portions=entries.filter { it.day==stamp && it.water>0 }.sortedWith(
        compareByDescending<Entry> { it.stamped }.thenBy { it.id },
    )
    return Water21Day(day,portions,portions.sumOf { it.water.toLong() })
}

internal fun water21HasNonWater(row:Entry):Boolean =
    row.name.isNotBlank() || row.kcal!=0 || row.protein!=0.0 || row.fat!=0.0 || row.carbs!=0.0

internal fun water21KeepForFoodRoute(row:Entry):Boolean = row.water==0 || water21HasNonWater(row)

@Serializable
internal data class Water21Undo(val before:Entry?,val after:Entry?,val generation:String?) {
    val day:String get()=checkNotNull(before ?: after).day
}

/** The shared immutable ml fact is still Entry; profile values are defaults, not portion formulas. */
internal class Water21Commands(private val db:GymDb,private val clock:Clock?=null) {
    private val dao get()=db.journal()
    private fun clockNow()=clock ?: Clock.systemDefaultZone()

    suspend fun add(portionMl:Int,pickedDay:LocalDate?=null):Water21Undo = db.withTransaction {
        val added=addInside21(portionMl,pickedDay)
        Water21Undo(null,added,waterGeneration21())
    }

    private suspend fun addInside21(portionMl:Int,pickedDay:LocalDate?,id:String=uid()):Entry {
        require(portionMl in 1..MAX_WATER_PORTION_ML21)
        val at=clockNow()
        val instant=at.instant()
        val day=pickedDay ?: instant.atZone(at.zone).toLocalDate()
        require(validDay20(day.toString()))
        return Entry(id=id,day=day.toString(),water=portionMl,stamped=instant.toEpochMilli())
            .also { dao.add(it) }
    }

    /** Whole-row compare in the Room transaction prevents overwriting changed mixed legacy data. */
    suspend fun correct(expected:Entry,portionMl:Int):Water21Undo? = db.withTransaction {
        require(expected.water>0 && portionMl in 0..MAX_WATER_PORTION_ML21)
        if(expected.water==portionMl || dao.readEntry21(expected.id)!=expected) {
            return@withTransaction null
        }
        val after=if(portionMl==0 && !water21HasNonWater(expected)) {
            dao.delete(expected)
            null
        } else {
            check(dao.updateWater21(expected.id,portionMl)==1)
            expected.copy(water=portionMl)
        }
        Water21Undo(expected,after,waterGeneration21())
    }

    /** Deleting only the manual nutrition component must not delete water recorded in the same old row. */
    suspend fun dropLegacyFood(expected:Entry):Boolean = db.withTransaction {
        if(!water21KeepForFoodRoute(expected) || dao.readEntry21(expected.id)!=expected) {
            return@withTransaction false
        }
        dao.delete(expected)
        if(expected.water>0) dao.add(expected.copy(name="",kcal=0,protein=0.0,fat=0.0,carbs=0.0))
        true
    }

    suspend fun undo(change:Water21Undo):Boolean = db.withTransaction {
        if(waterGeneration21()!=change.generation) return@withTransaction false
        val before=change.before
        val after=change.after
        val id=(before ?: after ?: return@withTransaction false).id
        if(dao.readEntry21(id)!=after) return@withTransaction false
        when {
            before==null && after!=null -> dao.delete(after)
            before!=null && after==null -> dao.add(before)
            before!=null && after!=null && before.copy(water=after.water)==after ->
                check(dao.updateWater21(id,before.water)==1)
            else -> return@withTransaction false
        }
        true
    }

    private fun slot21(widgetId:Int):String {
        require(widgetId>0)
        return WATER_WIDGET_SLOT21+widgetId
    }

    private suspend fun waterGeneration21():String? =
        dao.slot(WATER_GENERATION_SLOT21)?.decodeToString()

    private suspend fun widgetToken21(slot:String):String? {
        val record=dao.slot(slot)?.decodeToString()?.split('|',limit=2) ?: return null
        return if(record.size==2 && record.first()==waterGeneration21().orEmpty())
            record.last().takeIf(WATER_TOKEN21::matches) else null
    }

    private suspend fun rotateToken21(slot:String):String=UUID.randomUUID().toString().also {
        dao.checkpoint(LocalSnapshot(slot,(waterGeneration21().orEmpty()+"|"+it).encodeToByteArray()))
    }

    /** Exactly one outstanding command per widget; no archive payload or unbounded replay ledger. */
    suspend fun buttonToken(widgetId:Int):String = db.withTransaction {
        val key=slot21(widgetId)
        widgetToken21(key) ?: rotateToken21(key)
    }

    suspend fun forgetButton(widgetId:Int) {
        if(widgetId>0) dao.clearWaterSlot21(slot21(widgetId))
    }

    suspend fun widgetGlass(widgetId:Int,token:String,glassMl:Int):Boolean = db.withTransaction {
        require(glassMl in 1..MAX_WATER_GLASS_ML21)
        val key=slot21(widgetId)
        if(!WATER_TOKEN21.matches(token) || widgetToken21(key)!=token) return@withTransaction false
        val rowId="w21-$token"
        // If an archive already imported this globally unique saved fact, don't count it twice.
        val inserted=dao.readEntry21(rowId)==null
        if(inserted) addInside21(glassMl,null,rowId)
        rotateToken21(key)
        inserted
    }
}