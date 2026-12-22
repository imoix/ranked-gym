package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

enum class BodyUnit14(val factor: Double = 1.0) {
    KG, LB(0.45359237), CM, IN(2.54), PERCENT,
}

enum class BodySide14 { LEFT, RIGHT }

enum class BodyKind14(val canonicalUnit: BodyUnit14, val supportsSide: Boolean = false) {
    HEIGHT(BodyUnit14.CM),
    WEIGHT(BodyUnit14.KG),
    BODY_FAT(BodyUnit14.PERCENT),
    NECK(BodyUnit14.CM, true),
    SHOULDERS(BodyUnit14.CM, true),
    CHEST(BodyUnit14.CM, true),
    WAIST(BodyUnit14.CM, true),
    HIP(BodyUnit14.CM, true),
    ARM(BodyUnit14.CM, true),
    FOREARM(BodyUnit14.CM, true),
    THIGH(BodyUnit14.CM, true),
    CALF(BodyUnit14.CM, true),
    ;

    fun units() = when (canonicalUnit) {
        BodyUnit14.KG -> listOf(BodyUnit14.KG, BodyUnit14.LB)
        BodyUnit14.CM -> listOf(BodyUnit14.CM, BodyUnit14.IN)
        else -> listOf(BodyUnit14.PERCENT)
    }
}

internal fun parseBodyDate14(text: String): LocalDate? =
    runCatching { LocalDate.parse(text.trim()) }.getOrNull()?.takeIf {
        it.year in 1..9999 && it.toString() == text.trim()
    }

@Serializable
@Entity(tableName = "BodyMeasurement14", indices = [Index(value = ["metric", "side", "day"])])
data class BodyMeasurement14(
    @PrimaryKey val id: String,
    val metric: String,
    val side: String?,
    val day: String,
    val value: Double,
    val unit: String,
    val source: String,
    val method: String,
    val methodVersion: Int,
    val recordedAtMs: Long,
    val deletedAtMs: Long? = null,
) {
    fun validate() {
        require(id.isNotBlank() && id.length <= 128 && parseBodyDate14(day)?.toString() == day)
        val kind = BodyKind14.entries.firstOrNull { it.name == metric }
        require(kind != null)
        require(side == null || kind.supportsSide && BodySide14.entries.any { it.name == side })
        require(kind.units().any { it.name == unit })
        require(value.isFinite() && if (kind == BodyKind14.BODY_FAT) value in 0.0..100.0 else value > 0.0 && value <= 999999.999)
        require(methodVersion > 0 && recordedAtMs >= 0 && (deletedAtMs == null || deletedAtMs >= 0))
        require((method == "MANUAL" && source == "MANUAL") ||
            (kind == BodyKind14.BODY_FAT && source == "CALCULATED" && method in setOf("DEURENBERG", "RFM")))
    }

    fun canonical(): Double = value * BodyUnit14.valueOf(unit).factor
}

internal fun createBodyMeasurements14(db: SupportSQLiteDatabase) {
    db.execSQL(
        "CREATE TABLE IF NOT EXISTS BodyMeasurement14 (id TEXT NOT NULL PRIMARY KEY, " +
        "metric TEXT NOT NULL, side TEXT, day TEXT NOT NULL, value REAL NOT NULL, unit TEXT NOT NULL, " +
        "source TEXT NOT NULL, method TEXT NOT NULL, methodVersion INTEGER NOT NULL, " +
        "recordedAtMs INTEGER NOT NULL, deletedAtMs INTEGER)",
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS index_BodyMeasurement14_metric_side_day ON BodyMeasurement14(metric,side,day)")
}

@Dao
abstract class BodyJournal14 : RankJournal() {
    @Query("SELECT * FROM BodyMeasurement14 ORDER BY day DESC, recordedAtMs DESC, id")
    abstract fun bodyFlow14(): Flow<List<BodyMeasurement14>>

    @Query("SELECT * FROM BodyMeasurement14 ORDER BY day DESC, recordedAtMs DESC, id")
    abstract suspend fun readBody14(): List<BodyMeasurement14>

    @Query("SELECT * FROM BodyMeasurement14 WHERE id=:id")
    protected abstract suspend fun bodyById14(id: String): BodyMeasurement14?

    @Insert
    protected abstract suspend fun insertBodyRow14(row: BodyMeasurement14)

    @Insert
    protected abstract suspend fun insertBodyRows14(rows: List<BodyMeasurement14>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertInitialBodyRow14(row: BodyMeasurement14)

    @Query("SELECT EXISTS(SELECT 1 FROM BodyMeasurement14 WHERE metric=:metric AND side IS :side AND day=:day)")
    protected abstract suspend fun bodyDayExists14(metric: String, side: String?, day: String): Boolean

    @Update
    protected abstract suspend fun updateBodyRow14(row: BodyMeasurement14): Int

    @Query("UPDATE BodyMeasurement14 SET deletedAtMs=:atMs WHERE id=:id AND deletedAtMs IS NULL")
    protected abstract suspend fun markBodyTrash14(id: String, atMs: Long): Int

    @Query("UPDATE BodyMeasurement14 SET deletedAtMs=NULL WHERE id=:id AND deletedAtMs IS NOT NULL")
    protected abstract suspend fun clearBodyTrash14(id: String): Int

    @Query("DELETE FROM BodyMeasurement14")
    protected abstract suspend fun clearBody14()

    suspend fun insertBody14(row: BodyMeasurement14) {
        row.validate()
        require(row.deletedAtMs == null)
        insertBodyRow14(row)
    }

    /** Explicitly entered onboarding measurements only. Never changes an existing fact. */
    @Transaction
    open suspend fun recordInitialBody14(rows: List<BodyMeasurement14>) {
        rows.forEach {
            it.validate()
            require(it.id == "onboarding:${it.day}:${it.metric}" && it.source == "MANUAL" &&
                it.deletedAtMs == null && it.side == null && BodyKind14.valueOf(it.metric).supportsSide)
        }
        require(rows.map { it.id }.toSet().size == rows.size)
        rows.forEach {
            if (!bodyDayExists14(it.metric, it.side, it.day)) insertInitialBodyRow14(it)
        }
    }

    @Transaction
    open suspend fun editBody14(row: BodyMeasurement14): Boolean {
        row.validate()
        val previous = bodyById14(row.id) ?: return false
        if (previous.deletedAtMs != null) return false
        return updateBodyRow14(row.copy(recordedAtMs = previous.recordedAtMs, deletedAtMs = null)) == 1
    }

    suspend fun trashBody14(id: String, atMs: Long = now()): Boolean {
        require(atMs >= 0)
        return markBodyTrash14(id, atMs) == 1
    }

    suspend fun restoreBody14(id: String): Boolean = clearBodyTrash14(id) == 1

    /** Caller supplies the encompassing archive transaction. */
    protected suspend fun replaceBody14(rows: List<BodyMeasurement14>) {
        require(rows.map { it.id }.toSet().size == rows.size)
        rows.forEach { it.validate() }
        clearBody14()
        if (rows.isNotEmpty()) insertBodyRows14(rows)
    }
}

internal data class BodyPoint14(val day: LocalDate, val canonical: Double, val id: String)
internal data class BodySeries14(val method: String, val version: Int, val points: List<BodyPoint14>)

internal fun bodyRows14(
    rows: List<BodyMeasurement14>,
    kind: BodyKind14,
    side: BodySide14?,
    from: LocalDate?,
    through: LocalDate,
    trashed: Boolean,
): List<BodyMeasurement14> =
    rows.filter {
        it.metric == kind.name && it.side == side?.name && (it.deletedAtMs != null) == trashed &&
            parseBodyDate14(it.day)?.let { d -> (from == null || d >= from) && d <= through } == true
    }.sortedWith(compareByDescending<BodyMeasurement14> { it.day }.thenByDescending { it.recordedAtMs }.thenBy { it.id })

internal fun bodySeries14(
    rows: List<BodyMeasurement14>,
    kind: BodyKind14,
    side: BodySide14?,
    from: LocalDate?,
    through: LocalDate,
): List<BodySeries14> =
    bodyRows14(rows, kind, side, from, through, false).asReversed()
        .groupBy { it.method to it.methodVersion }
        .map { (key, group) ->
            BodySeries14(key.first, key.second, group.map { BodyPoint14(LocalDate.parse(it.day), it.canonical(), it.id) })
        }.sortedWith(compareBy({ it.method }, { it.version }))

