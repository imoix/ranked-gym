package dev.rankedgym

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// Re-creatable snapshot rows may be invalidated; facts must never be discarded in an upgrade.
internal fun invalidateRankCaches(db: SupportSQLiteDatabase) {
    for (table in listOf("Session","Effort","RankPauseRecord","RankFloorRecord","RankOptionsRecord","RankCalibrationRecord")) {
        for (action in listOf("INSERT","UPDATE","DELETE")) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS rank5_${table}_${action} AFTER $action ON $table BEGIN DELETE FROM RankSnapshotRow; END")
        }
    }
}

internal val RANK_MIGRATION = object : Migration(4,5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val upgradeZone = ZoneId.systemDefault().id
        db.execSQL("ALTER TABLE Session ADD COLUMN diaryZone TEXT")
        db.execSQL("UPDATE Session SET diaryZone=?", arrayOf(upgradeZone))
        db.execSQL("ALTER TABLE Effort ADD COLUMN rankZone TEXT")
        db.execSQL("ALTER TABLE Effort ADD COLUMN rankContext TEXT")
        db.execSQL("ALTER TABLE Effort ADD COLUMN assisted INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Effort ADD COLUMN techniqueViolation INTEGER NOT NULL DEFAULT 0")
        // Old data has a time instant but no original zone. Capture the current display zone once.
        db.execSQL("UPDATE Effort SET rankZone=?", arrayOf(upgradeZone))
        db.execSQL("CREATE TABLE IF NOT EXISTS RankPauseRecord (id TEXT NOT NULL PRIMARY KEY, startDay TEXT NOT NULL, endDay TEXT, groupId TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS RankFloorRecord (groupId TEXT NOT NULL PRIMARY KEY, rp INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS RankOptionsRecord (slot INTEGER NOT NULL PRIMARY KEY, returnCreditPerSession INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS RankCalibrationRecord (id TEXT NOT NULL PRIMARY KEY, movementId TEXT NOT NULL, atMs INTEGER NOT NULL, zoneId TEXT NOT NULL, referenceKg REAL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS RankObservationRecord (id TEXT NOT NULL PRIMARY KEY, day TEXT NOT NULL, groupId TEXT, trainingMonths INTEGER, sleepMinutes INTEGER, selfRating INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS RankSnapshotRow (formulaVersion INTEGER NOT NULL, day TEXT NOT NULL, groupId TEXT NOT NULL, rp INTEGER, reason TEXT NOT NULL, PRIMARY KEY(formulaVersion,day,groupId))")
        invalidateRankCaches(db)
    }
}

internal data class RankInputs(val pauses:List<RankPauseRecord>,val floors:List<RankFloorRecord>,
    val options:RankOptionsRecord?,val calibration:List<RankCalibrationRecord>,val observations:List<RankObservationRecord>)

abstract class RankJournal {
    @Query("SELECT * FROM RankPauseRecord ORDER BY id") abstract fun pauseFlow(): Flow<List<RankPauseRecord>>
    @Query("SELECT * FROM RankFloorRecord ORDER BY groupId") abstract fun floorFlow(): Flow<List<RankFloorRecord>>
    @Query("SELECT * FROM RankOptionsRecord WHERE slot=0") abstract fun rankOptionsFlow(): Flow<RankOptionsRecord?>
    @Query("SELECT * FROM RankCalibrationRecord ORDER BY atMs,id") abstract fun calibrationFlow(): Flow<List<RankCalibrationRecord>>
    @Query("SELECT * FROM RankObservationRecord ORDER BY day,id") abstract fun observationFlow(): Flow<List<RankObservationRecord>>
    internal fun rankInputs() = combine(pauseFlow(),floorFlow(),rankOptionsFlow(),calibrationFlow(),observationFlow(),::RankInputs)

    @Query("SELECT * FROM RankPauseRecord ORDER BY id") abstract suspend fun readRankPauses():List<RankPauseRecord>
    @Query("SELECT * FROM RankFloorRecord ORDER BY groupId") abstract suspend fun readRankFloors():List<RankFloorRecord>
    @Query("SELECT * FROM RankOptionsRecord WHERE slot=0") abstract suspend fun readRankOptions():RankOptionsRecord?
    @Query("SELECT * FROM RankCalibrationRecord ORDER BY atMs,id") abstract suspend fun readRankCalibration():List<RankCalibrationRecord>
    @Query("SELECT * FROM RankObservationRecord ORDER BY day,id") abstract suspend fun readRankObservations():List<RankObservationRecord>

    @Upsert protected abstract suspend fun upsertPause(row:RankPauseRecord)
    @Upsert protected abstract suspend fun upsertFloor(row:RankFloorRecord)
    @Upsert protected abstract suspend fun upsertRankOptions(row:RankOptionsRecord)
    @Upsert protected abstract suspend fun upsertCalibration(row:RankCalibrationRecord)
    @Upsert protected abstract suspend fun upsertObservation(row:RankObservationRecord)
    suspend fun savePause(row:RankPauseRecord) { row.validate(); upsertPause(row) }
    suspend fun saveFloor(row:RankFloorRecord) { row.validate(); upsertFloor(row) }
    suspend fun saveRankOptions(row:RankOptionsRecord) { row.validate(); upsertRankOptions(row) }
    suspend fun saveCalibration(row:RankCalibrationRecord) { row.validate(); upsertCalibration(row) }
    suspend fun saveObservation(row:RankObservationRecord) { row.validate(); upsertObservation(row) }

    /** An imported personal target batch is all-or-nothing and cannot create journal facts. */
    @Transaction
    open suspend fun saveCalibrationBatch(rows: List<RankCalibrationRecord>) {
        require(rows.size in 1..MAX_IMPORTED_TARGETS14)
        require(rows.map { it.id }.distinct().size == rows.size)
        require(rows.map { it.movementId }.distinct().size == rows.size)
        rows.forEach { it.validate() }
        val latest = readRankCalibration().associateBy { it.movementId }
        rows.forEach { row ->
            if (latest[row.movementId]?.referenceKg != row.referenceKg) saveCalibration(row)
        }
    }
    @Query("DELETE FROM RankPauseRecord WHERE id=:id") abstract suspend fun removePause(id:String)
    @Query("DELETE FROM RankFloorRecord WHERE groupId=:groupId") abstract suspend fun removeFloor(groupId:String)
    @Query("DELETE FROM RankObservationRecord WHERE id=:id") abstract suspend fun removeObservation(id:String)

    @Query("DELETE FROM RankPauseRecord") protected abstract suspend fun clearPauses()
    @Query("DELETE FROM RankFloorRecord") protected abstract suspend fun clearFloors()
    @Query("DELETE FROM RankOptionsRecord") protected abstract suspend fun clearRankOptions()
    @Query("DELETE FROM RankCalibrationRecord") protected abstract suspend fun clearCalibration()
    @Query("DELETE FROM RankObservationRecord") protected abstract suspend fun clearObservations()
    @Query("DELETE FROM RankSnapshotRow") protected abstract suspend fun clearRankCache()
    protected suspend fun replaceRankFacts(a:Archive) {
        clearPauses(); clearFloors(); clearRankOptions(); clearCalibration(); clearObservations(); clearRankCache()
        a.rankPauses.forEach { savePause(it) };a.rankFloors.forEach {saveFloor(it)}
        a.rankOptions?.let {saveRankOptions(it)};a.rankCalibration.forEach {saveCalibration(it)}
        a.rankObservations.forEach {saveObservation(it)}
    }
    @Query("SELECT * FROM RankSnapshotRow WHERE day=:day AND formulaVersion=:version ORDER BY groupId")
    protected abstract suspend fun cachedRankDay(day:String,version:Int):List<RankSnapshotRow>
    @Upsert protected abstract suspend fun storeRankRows(rows:List<RankSnapshotRow>)
}
