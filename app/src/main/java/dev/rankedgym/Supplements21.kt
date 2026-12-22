package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

private const val MAX_UNITS21 = 1_000_000.0
private const val MAX_SUPPLEMENT_TIME21 = 253402300799999L
private val supplementIdPattern21 = Regex("[A-Za-z0-9_:-]{1,120}")
private fun supplementText21(text: String, max: Int) =
    text.length in 1..max && text == text.trim() && text.none(Char::isISOControl)

internal fun parseSupplementDay21(day: String): LocalDate? =
    runCatching { LocalDate.parse(day) }.getOrNull()?.takeIf { it.year in 1..9999 && it.toString() == day }

data class SupplementSlot21(val daysMask: Int, val minute: Int)

fun encodeSupplementSchedule21(slots: List<SupplementSlot21>): String {
    require(slots.size <= 28 && slots.all { it.daysMask in 1..127 && it.minute in 0..1439 })
    return slots.groupBy { it.minute }.toSortedMap().map { (minute, same) ->
        "${same.fold(0) { acc, slot -> acc or slot.daysMask }}@$minute"
    }.joinToString(",")
}

fun decodeSupplementSchedule21(raw: String): List<SupplementSlot21> {
    if (raw.isEmpty()) return emptyList()
    require(raw.length <= 280)
    val parsed = raw.split(',').map { pair ->
        val parts = pair.split('@')
        require(parts.size == 2)
        SupplementSlot21(parts[0].toInt(),parts[1].toInt())
    }
    require(encodeSupplementSchedule21(parsed) == raw)
    return parsed
}

@Serializable
@Entity(tableName = "SupplementCard21")
data class SupplementCard21(
    @PrimaryKey val id: String,
    val label: String,
    val unitLabel: String,
    val openingUnits: Double,
    val energyPerUnitKcal: Double? = null,
    val scheduleRaw: String = "",
    val remind: Boolean = false,
    val archived: Boolean = false,
    val createdAtMs: Long = now(),
) {
    fun validate() {
        require(supplementIdPattern21.matches(id) && supplementText21(label,120) && supplementText21(unitLabel,40))
        require(openingUnits.isFinite() && openingUnits in 0.0..MAX_UNITS21)
        require(energyPerUnitKcal == null || energyPerUnitKcal.isFinite() && energyPerUnitKcal in 0.0..MAX_UNITS21)
        val schedule = decodeSupplementSchedule21(scheduleRaw)
        require(!remind || schedule.isNotEmpty())
        require(createdAtMs in 0..MAX_SUPPLEMENT_TIME21)
    }
}

fun supplementSlots21(card: SupplementCard21, date: LocalDate): List<Int> {
    val mask = 1 shl (date.dayOfWeek.value - 1)
    return decodeSupplementSchedule21(card.scheduleRaw).filter { (it.daysMask and mask) != 0 }.map { it.minute }
}

@Serializable
@Entity(tableName = "SupplementEvent21",
    foreignKeys = [ForeignKey(entity = SupplementCard21::class, parentColumns = ["id"], childColumns = ["cardId"])],
    indices = [Index(value = ["cardId","day","slotMinute"])])
data class SupplementEvent21(
    @PrimaryKey val id: String,
    val cardId: String,
    val day: String,
    val kind: String,
    val units: Double?,
    val slotMinute: Int?,
    val energyKcal: Double?,
    val labelSnapshot: String,
    val unitSnapshot: String,
    val recordedAtMs: Long,
    val undoneAtMs: Long? = null,
) {
    fun validate() {
        require(supplementIdPattern21.matches(id) && supplementIdPattern21.matches(cardId) && parseSupplementDay21(day) != null)
        require(supplementText21(labelSnapshot,120) && supplementText21(unitSnapshot,40))
        require(slotMinute == null || slotMinute in 0..1439)
        require(recordedAtMs in 0..MAX_SUPPLEMENT_TIME21 &&
            (undoneAtMs == null || undoneAtMs in recordedAtMs..MAX_SUPPLEMENT_TIME21))
        when (kind) {
            "TAKEN" -> {
                require(units != null && units > 0.0 && units <= MAX_UNITS21)
                require(energyKcal == null || energyKcal.isFinite() && energyKcal in 0.0..(MAX_UNITS21 * MAX_UNITS21))
            }
            "SKIPPED" -> require(units == null && energyKcal == null)
            "STOCK" -> require(units != null && units != 0.0 && units in -MAX_UNITS21..MAX_UNITS21 &&
                energyKcal == null && slotMinute == null)
            else -> error("Unknown supplement record")
        }
    }
}

data class SupplementRequest21(
    val id:String, val cardId:String, val day:String, val kind:String, val units:Double?,
    val slotMinute:Int? = null, val recordedAtMs:Long = now(),
)

enum class SupplementResult21 {
    RECORDED, UNDONE, ALREADY_RECORDED, ALREADY_UNDONE, SLOT_RESOLVED, INVALID_SLOT,
    INVENTORY, CONFLICT, NOT_FOUND, ARCHIVED,
}

data class SupplementPlan21(val result:SupplementResult21, val row:SupplementEvent21? = null)

private fun supplementBalance21(card: SupplementCard21, rows: List<SupplementEvent21>): BigDecimal =
    rows.asSequence().filter { it.cardId == card.id && it.undoneAtMs == null }
        .fold(card.openingUnits.toBigDecimal()) { balance, row ->
            val amount = row.units?.toBigDecimal() ?: BigDecimal.ZERO
            when (row.kind) { "TAKEN" -> balance - amount; "STOCK" -> balance + amount; else -> balance }
        }

fun supplementRemaining21(card: SupplementCard21, rows: List<SupplementEvent21>): Double =
    supplementBalance21(card, rows).toDouble()

fun planSupplementEvent21(
    card: SupplementCard21, history: List<SupplementEvent21>, request: SupplementRequest21,
): SupplementPlan21 {
    if (request.cardId != card.id) return SupplementPlan21(SupplementResult21.CONFLICT)
    val prior = history.firstOrNull { it.id == request.id }
    if (prior != null) return SupplementPlan21(
        if (prior.cardId == request.cardId && prior.day == request.day && prior.kind == request.kind &&
            prior.units == request.units && prior.slotMinute == request.slotMinute) SupplementResult21.ALREADY_RECORDED
        else SupplementResult21.CONFLICT)
    if (card.archived) return SupplementPlan21(SupplementResult21.ARCHIVED)
    val row = SupplementEvent21(request.id,card.id,request.day,request.kind,request.units,request.slotMinute,
        if (request.kind == "TAKEN") request.units?.let { units -> card.energyPerUnitKcal?.let { energy -> units * energy } } else null,
        card.label,card.unitLabel,request.recordedAtMs)
    row.validate()
    request.slotMinute?.let { minute ->
        if (history.any { it.cardId == card.id && it.day == request.day && it.slotMinute == minute && it.undoneAtMs == null })
            return SupplementPlan21(SupplementResult21.SLOT_RESOLVED)
        if (minute !in supplementSlots21(card,requireNotNull(parseSupplementDay21(request.day))))
            return SupplementPlan21(SupplementResult21.INVALID_SLOT)
    }
    val remaining = supplementBalance21(card,history + row)
    if (remaining < BigDecimal.ZERO || remaining > MAX_UNITS21.toBigDecimal())
        return SupplementPlan21(SupplementResult21.INVENTORY)
    return SupplementPlan21(SupplementResult21.RECORDED,row)
}

fun planSupplementUndo21(
    card: SupplementCard21, history: List<SupplementEvent21>, eventId:String, atMs:Long,
): SupplementPlan21 {
    val old = history.firstOrNull { it.id == eventId && it.cardId == card.id }
        ?: return SupplementPlan21(SupplementResult21.NOT_FOUND)
    if (old.undoneAtMs != null) return SupplementPlan21(SupplementResult21.ALREADY_UNDONE)
    val undone = old.copy(undoneAtMs=maxOf(atMs,old.recordedAtMs))
    undone.validate()
    val remaining=supplementBalance21(card,history.map { if(it.id==eventId)undone else it })
    if (remaining < BigDecimal.ZERO || remaining > MAX_UNITS21.toBigDecimal())
        return SupplementPlan21(SupplementResult21.INVENTORY)
    return SupplementPlan21(SupplementResult21.UNDONE,undone)
}

fun supplementEnergy21(rows:List<SupplementEvent21>, day:String):FoodNutrientTotal20 {
    val taken = rows.filter { it.day == day && it.kind == "TAKEN" && it.undoneAtMs == null }.distinctBy { it.id }
    return FoodNutrientTotal20(taken.sumOf { it.energyKcal ?: 0.0 },taken.count { it.energyKcal == null })
}

/** Ledger is the only calorie source. Do not also insert an Entry or Meal20. Macros are unchanged. */
fun FoodDayTotals20.withSupplements21(rows:List<SupplementEvent21>,day:String):FoodDayTotals20 {
    val extra = supplementEnergy21(rows,day)
    return copy(energyKcal = FoodNutrientTotal20(energyKcal.known + extra.known,energyKcal.unknownCount + extra.unknownCount))
}

@Serializable
data class SupplementsArchive21(
    val cards:List<SupplementCard21> = emptyList(),
    val events:List<SupplementEvent21> = emptyList(),
    val format:Int = 1,
) {
    fun validate():SupplementsArchive21 {
        require(format == 1 && cards.size <= 2_000 && events.size <= 100_000)
        require(cards.distinctBy { it.id }.size == cards.size && events.distinctBy { it.id }.size == events.size)
        cards.forEach { it.validate() }
        val byId=cards.associateBy { it.id }
        events.forEach {
            it.validate()
            require(it.unitSnapshot == byId[it.cardId]?.unitLabel)
        }
        val activeSlots=events.filter { it.undoneAtMs == null && it.slotMinute != null }
        require(activeSlots.distinctBy { Triple(it.cardId,it.day,it.slotMinute) }.size == activeSlots.size)
        val byCard=events.groupBy { it.cardId }
        cards.forEach {
            val stock=supplementBalance21(it,byCard[it.id].orEmpty())
            require(stock >= BigDecimal.ZERO && stock <= MAX_UNITS21.toBigDecimal())
        }
        return this
    }
}

internal fun createSupplements21(db:SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS SupplementCard21 (id TEXT NOT NULL PRIMARY KEY, label TEXT NOT NULL, " +
        "unitLabel TEXT NOT NULL, openingUnits REAL NOT NULL, energyPerUnitKcal REAL, scheduleRaw TEXT NOT NULL, " +
        "remind INTEGER NOT NULL, archived INTEGER NOT NULL, createdAtMs INTEGER NOT NULL)")
    db.execSQL("CREATE TABLE IF NOT EXISTS SupplementEvent21 (id TEXT NOT NULL PRIMARY KEY, cardId TEXT NOT NULL, " +
        "day TEXT NOT NULL, kind TEXT NOT NULL, units REAL, slotMinute INTEGER, energyKcal REAL, labelSnapshot TEXT NOT NULL, " +
        "unitSnapshot TEXT NOT NULL, recordedAtMs INTEGER NOT NULL, undoneAtMs INTEGER, " +
        "FOREIGN KEY(cardId) REFERENCES SupplementCard21(id) ON UPDATE NO ACTION ON DELETE NO ACTION)")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_SupplementEvent21_cardId_day_slotMinute ON SupplementEvent21(cardId,day,slotMinute)")
}

@Dao
abstract class SupplementDao21 {
    @Query("SELECT * FROM SupplementCard21 ORDER BY archived,label,id") abstract fun supplementCards21():Flow<List<SupplementCard21>>
    @Query("SELECT * FROM SupplementEvent21 ORDER BY day DESC,recordedAtMs DESC,id") abstract fun supplementEvents21():Flow<List<SupplementEvent21>>
    @Query("SELECT * FROM SupplementEvent21 WHERE day=:day AND kind='TAKEN' AND undoneAtMs IS NULL")
    abstract suspend fun takenSupplementEvents21(day:String):List<SupplementEvent21>

    @Query("SELECT * FROM SupplementCard21 ORDER BY id") protected abstract suspend fun readCards21():List<SupplementCard21>
    @Query("SELECT * FROM SupplementEvent21 ORDER BY id") protected abstract suspend fun readEvents21():List<SupplementEvent21>
    @Query("SELECT * FROM SupplementCard21 WHERE id=:id") protected abstract suspend fun card21(id:String):SupplementCard21?
    @Query("SELECT * FROM SupplementEvent21 WHERE id=:id") protected abstract suspend fun event21(id:String):SupplementEvent21?
    @Query("SELECT * FROM SupplementEvent21 WHERE cardId=:id") protected abstract suspend fun forCard21(id:String):List<SupplementEvent21>
    @Insert protected abstract suspend fun insertCard21(card:SupplementCard21)
    @Insert protected abstract suspend fun insertCards21(cards:List<SupplementCard21>)
    @Insert protected abstract suspend fun insertEvent21(event:SupplementEvent21)
    @Insert protected abstract suspend fun insertEvents21(events:List<SupplementEvent21>)
    @Update protected abstract suspend fun updateCard21(card:SupplementCard21):Int
    @Update protected abstract suspend fun updateEvent21(event:SupplementEvent21):Int
    @Query("DELETE FROM SupplementEvent21") protected abstract suspend fun clearEvents21()
    @Query("DELETE FROM SupplementCard21") protected abstract suspend fun clearCards21()

    @Transaction
    open suspend fun saveSupplementCard21(card:SupplementCard21) {
        card.validate()
        val old=card21(card.id)
        if (old==null) insertCard21(card) else {
            require(old.openingUnits==card.openingUnits && old.unitLabel==card.unitLabel && old.createdAtMs==card.createdAtMs)
            check(updateCard21(card)==1)
        }
    }

    @Transaction
    open suspend fun writeSupplement21(request:SupplementRequest21):SupplementResult21 {
        val card=card21(request.cardId) ?: return SupplementResult21.NOT_FOUND
        val rows=forCard21(card.id)
        val other=event21(request.id)
        if (other!=null && other.cardId!=card.id) return SupplementResult21.CONFLICT
        val plan=planSupplementEvent21(card,rows,request)
        plan.row?.let { insertEvent21(it) }
        return plan.result
    }

    @Transaction
    open suspend fun undoSupplement21(id:String,atMs:Long=now()):SupplementResult21 {
        val old=event21(id) ?: return SupplementResult21.NOT_FOUND
        val card=card21(old.cardId) ?: return SupplementResult21.NOT_FOUND
        val plan=planSupplementUndo21(card,forCard21(card.id),id,atMs)
        plan.row?.let { check(updateEvent21(it)==1) }
        return plan.result
    }

    @Transaction
    open suspend fun snapshotSupplements21():SupplementsArchive21 =
        SupplementsArchive21(readCards21(),readEvents21()).validate()

    @Transaction
    open suspend fun replaceSupplements21(section:SupplementsArchive21) {
        section.validate()
        clearEvents21()
        clearCards21()
        if(section.cards.isNotEmpty()) insertCards21(section.cards)
        if(section.events.isNotEmpty()) insertEvents21(section.events)
    }
}
