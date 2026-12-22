package dev.rankedgym

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable

fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

fun Double.fmt(): String =
    if (this == toInt().toDouble()) toInt().toString() else "%.1f".format(this)

fun clock(s: Long) = "%02d:%02d".format(s / 60, s % 60)

fun uid() = UUID.randomUUID().toString()

fun now() = System.currentTimeMillis()

@Serializable
@Entity
data class Session(
    @PrimaryKey val id: String = uid(),
    val title: String,
    val started: Long = now(),
    val ended: Long? = null,
    val deletedAt: Long? = null,
    val note: String? = null,
    val repeatId: String? = null,
    val diaryZone: String? = null,
    @ColumnInfo(defaultValue="0") val focus16: Boolean = false,
    @ColumnInfo(defaultValue="0") val touchLock16: Boolean = false,
    val wellbeing16: Int? = null,
    val frozenProgram17: String? = null,
)

@Serializable
@Entity(
    indices = [Index("session")],
    foreignKeys =
        [
            ForeignKey(
                entity = Session::class,
                parentColumns = ["id"],
                childColumns = ["session"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
)
data class Effort(
    @PrimaryKey val id: String = uid(),
    val session: String,
    val name: String,
    val muscle: Muscle,
    val kg: Double,
    val reps: Int,
    val rir: Int? = null,
    val warmup: Boolean = false,
    val recorded: Long = now(),
    val note: String? = null,
    val restSec: Long? = null,
    val rpe: Int? = null,
    val movementId: String? = legacyCode(name),
    @ColumnInfo(defaultValue = "'WORK'")
    val kind: SetKind = if (warmup) SetKind.WARMUP else SetKind.WORK,
    val arms: Arms? = null,
    val rankZone: String? = null,
    val rankContext: String? = null,
    @ColumnInfo(defaultValue="0") val assisted: Boolean = false,
    @ColumnInfo(defaultValue="0") val techniqueViolation: Boolean = false,
    val typedLoadJson: String? = null,
    val movementRevision: Int? = null,
    val side15: TrainingSide15? = null,
    val link16Json: String? = null,
    val complex16Json: String? = null,
) {
    fun movement(): Movement? = movementId?.let { byCode[it] ?: personalMovement(it, name, muscle) }

    fun repCount(): Int = complex16()?.repetitions ?: rankReps15()

    fun eligible(): Boolean = complex16Json == null && kind.strength && movementId != "rg117" && !assisted &&
        !techniqueViolation && loadStrength15()

    fun estimate(): Double? = if (warmup || !eligible()) null else Metrics.maxKg(rankKg15(), repCount())
}

@Serializable
@Entity
data class Entry(
    @PrimaryKey val id: String = uid(),
    val day: String = LocalDate.now().toString(),
    val name: String = "",
    val kcal: Int = 0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val water: Int = 0,
    val stamped: Long = now(),
)

@Entity data class LocalSnapshot(@PrimaryKey val slot: String, val content: ByteArray)

fun matchingSets(a: List<Effort>, b: List<Effort>): Boolean =
    a.size == b.size &&
        a.zip(b).all { (x, y) ->
            val sameMovement = if (x.movementId != null && y.movementId != null)
                x.movementId == y.movementId else x.name.trim().equals(y.name.trim(), true)
            sameMovement && x.kg == y.kg && x.reps == y.reps && x.warmup == y.warmup &&
                x.typedLoad15() == y.typedLoad15() && x.side15 == y.side15 && x.sameWorkoutStructure16(y)
        }

@Dao
abstract class Journal : WorkoutNotesDao16() {
    var profileStore:ProfileStore14? = null
    internal var promotionJournal23: RankPromotionDao23? = null
    internal var healthStore24: HealthImportDao24? = null
    internal var exchangeStore25: ExchangeHistoryDao25? = null
    internal lateinit var foodStorage20:FoodJournal20
    internal lateinit var recipeStorage21:RecipeDao21
    internal lateinit var supplementStorage21:SupplementDao21
    internal lateinit var goalStorage22:GoalDao22
    internal lateinit var xpStore23:XpJournal23
    internal lateinit var achievementStore23:AchievementJournal23
    internal lateinit var seriesStore23:SeriesDao23
    internal val profileRestoreLock = Mutex()
    internal var clearLocalRemindersAfterRestore: () -> Unit = {}
    // Failure-injection hook only. Production and wire data do not set it.
    internal var restoreTestBoundary26:(RestorePhase26)->Unit={}
    // Installed once on the application DAO. Isolated Room tests have no device preferences.
    var readRankSettings: () -> Map<String,String> = { emptyMap() }

    @Query("SELECT * FROM Effort WHERE rankContext IS NULL ORDER BY id")
    protected abstract suspend fun missingRankFacts(): List<Effort>

    @Transaction
    open suspend fun freezeLegacyRankFacts(settings:Map<String,String>, zoneId:String) {
        ZoneId.of(zoneId)
        for (row in missingRankFacts()) upsertEffort(row.freezeRank(settings,zoneId,true))
    }

    @Transaction
    open suspend fun rebuildRankDay(date:LocalDate, reason:String):List<RankSnapshotRow> {
        require(reason.isNotBlank() && reason.length <= 80)
        freezeLegacyRankFacts(readRankSettings(),ZoneId.systemDefault().id)
        val state = State(readSessions(),readSets(), emptyList(), readRankPauses(),readRankFloors(),
            readRankOptions() ?: RankOptionsRecord(),readRankCalibration(),readRankObservations())
        val expected = Ranks.calculate(state.rankWork(),date,state.rankPolicy13()).rows(date,reason)
            .sortedBy { it.groupId }
        val cached = cachedRankDay(date.toString(),RANK_FORMULA_VERSION)
        if (expected.size == cached.size && expected.zip(cached).all { (a,b) ->
            a.groupId == b.groupId && a.rp == b.rp
        }) return cached
        storeRankRows(expected)
        return expected
    }

    @Query("SELECT * FROM Session ORDER BY started DESC")
    abstract fun sessions(): Flow<List<Session>>

    @Query("SELECT * FROM Effort ORDER BY recorded, rowid")
    abstract fun efforts(): Flow<List<Effort>>

    @Query("SELECT * FROM Entry ORDER BY stamped DESC") abstract fun entries(): Flow<List<Entry>>

    @Insert protected abstract suspend fun insertPreparedSession(s: Session)
    suspend fun insert(s: Session) {
        s.frozenProgram17?.let {
            require(s.repeatId==null)
            decodeFrozenProgramDay17(it)
        }
        insertPreparedSession(if(s.diaryZone == null) s.copy(diaryZone=ZoneId.systemDefault().id) else s)
    }

    @Query("SELECT COUNT(*) FROM Session WHERE ended IS NULL") abstract suspend fun openCount(): Int

    @Transaction
    open suspend fun start(session: Session) {
        if (openCount() == 0) insert(session)
    }

    @Query("UPDATE Session SET ended=:time WHERE id=:id AND ended IS NULL")
    abstract suspend fun finish(id: String, time: Long)

    @Query("SELECT * FROM Session WHERE id=:id")
    protected abstract suspend fun sessionById16(id:String):Session?

    @Query("UPDATE Session SET ended=:end, deletedAt=:trashedAt, focus16=0, touchLock16=0 WHERE id=:id AND ended IS NULL")
    protected abstract suspend fun closeSession16(id:String,end:Long,trashedAt:Long?):Int

    @Transaction
    open suspend fun finishWorkout16(id:String,mode:FinishMode16,requestedAt:Long=now(),
        manualEnd:Long?=null,confirmDiscard:Boolean=false):FinishResult16 {
        val session = sessionById16(id) ?: return FinishResult16.NOT_FOUND
        if (session.ended != null) return FinishResult16.ALREADY_CLOSED
        val rows = forSession(id)
        val decision = WorkoutFinish16.decide(Instant.ofEpochMilli(session.started),
            rows.map { Instant.ofEpochMilli(it.recorded) },mode,Instant.ofEpochMilli(requestedAt),
            manualEnd?.let(Instant::ofEpochMilli),confirmDiscard) ?: return FinishResult16.INVALID
        // Confirmed discard is reversible: preserve the row and all sets in Trash.
        val end = decision.end?.toEpochMilli() ?: (rows.maxOfOrNull { it.recorded } ?: session.started)
        val changed = closeSession16(id,end,requestedAt.takeIf { decision.discard })
        if (changed != 0 && !decision.discard) promotionJournal23?.captureFinished23(this,id)
        return if (changed == 0) FinishResult16.ALREADY_CLOSED
            else if (decision.discard) FinishResult16.DISCARDED else FinishResult16.FINISHED
    }

    @Query("UPDATE Session SET focus16=:focus, touchLock16=:touchLock WHERE id=:id AND ended IS NULL")
    abstract suspend fun setSessionModes16(id:String,focus:Boolean,touchLock:Boolean)

    @Query("UPDATE Session SET wellbeing16=:value WHERE id=:id AND ended IS NULL")
    protected abstract suspend fun updateWellbeing16(id:String,value:Int?)

    suspend fun setWellbeing16(id:String,value:Int?) {
        require(value == null || value in 1..5)
        updateWellbeing16(id,value)
    }

    @Query("DELETE FROM Session WHERE id=:id") abstract suspend fun remove(id: String)

    @Query("UPDATE Session SET note=:value WHERE id=:id AND ended IS NULL")
    abstract suspend fun annotate(id: String, value: String?)

    @Query("UPDATE Effort SET restSec=:seconds WHERE id=:id AND restSec IS NULL")
    abstract suspend fun measure(id: String, seconds: Long)

    @Upsert protected abstract suspend fun upsertEffort(effort: Effort)

    @Query("SELECT * FROM Effort WHERE id=:id")
    protected abstract suspend fun effortById(id:String): Effort?

    @Transaction
    open suspend fun save(effort: Effort) {
        val prefs = readRankSettings()
        val zone = ZoneId.systemDefault().id
        val previous = effortById(effort.id)
        val prepared = effort.prepareRank15(previous,prefs,zone)
        validateWorkoutLinks16(forSession(effort.session).filterNot { it.id == effort.id } + prepared)
        upsertEffort(prepared)
    }

    @Transaction
    open suspend fun reviseStage16(effortId:String,stageId:String,changed:StrengthStage16):Boolean {
        val row = effortById(effortId) ?: return false
        val composite = row.complex16() ?: return false
        if(composite.stages.none { it.id == stageId }) return false
        val revised = row.withStructure16(row.link16(),composite.revise(stageId,changed))
        revised.validateRank()
        upsertEffort(revised)
        return true
    }

    @Delete abstract suspend fun delete(effort: Effort)

    @Query("SELECT * FROM Session ORDER BY started DESC")
    abstract suspend fun readSessions(): List<Session>

    @Query("SELECT * FROM Effort ORDER BY recorded, rowid")
    abstract suspend fun readSets(): List<Effort>

    @Query("SELECT * FROM Entry ORDER BY stamped DESC")
    abstract suspend fun readEntries(): List<Entry>

    @Query("SELECT * FROM Effort WHERE session=:id ORDER BY recorded, rowid")
    abstract suspend fun forSession(id: String): List<Effort>

    @Query("UPDATE Session SET deletedAt=:whenMs WHERE id=:id AND ended IS NOT NULL")
    abstract suspend fun trash(id: String, whenMs: Long?)

    @Update abstract suspend fun update(s: Session): Int

    @Query("DELETE FROM Effort WHERE session=:id") abstract suspend fun removeSets(id: String)

    @Insert protected abstract suspend fun insertPreparedSets(rows: List<Effort>)

    @Transaction
    open suspend fun insertSets(rows: List<Effort>) {
        val settings = readRankSettings()
        val zone = ZoneId.systemDefault().id
        val prepared = rows.map { it.prepareRank15(null,settings,zone) }
        for ((session, added) in prepared.groupBy { it.session }) validateWorkoutLinks16(forSession(session) + added)
        insertPreparedSets(prepared)
    }

    @Insert protected abstract suspend fun insertPreparedSessions(rows: List<Session>)
    suspend fun insertSessions(rows:List<Session>) {
        val zone=ZoneId.systemDefault().id
        insertPreparedSessions(rows.map { if(it.diaryZone == null) it.copy(diaryZone=zone) else it })
    }

    @Insert abstract suspend fun insertEntries(rows: List<Entry>)

    @Query("DELETE FROM Session") abstract suspend fun clearSessions()

    @Query("DELETE FROM Entry") abstract suspend fun clearEntries()

    @Query("SELECT length(content) FROM LocalSnapshot WHERE slot=:name")
    abstract suspend fun slotLength(name: String): Int?

    @Query("SELECT substr(content,:start,524288) FROM LocalSnapshot WHERE slot=:name")
    abstract suspend fun readChunk(name: String, start: Int): ByteArray

    @Transaction
    open suspend fun slot(name: String): ByteArray? {
        val size = slotLength(name) ?: return null
        require(size in 0..ArchiveCodec.CHECKPOINT_LIMIT)
        val data = ByteArray(size)
        for (i in 0 until size step 524288) readChunk(name, i + 1).copyInto(data, i)
        return data
    }

    @Query("SELECT EXISTS(SELECT 1 FROM LocalSnapshot WHERE slot='rollback')")
    abstract fun canUndo(): Flow<Boolean>

    @Query("DELETE FROM LocalSnapshot WHERE slot='pending'") abstract suspend fun applied()

    @Upsert abstract suspend fun checkpoint(save: LocalSnapshot)

    @Transaction
    open suspend fun snapshot(prefs: Map<String, String>): Archive {
        check(slotLength("pending")==null) { "Restore pending" }
        val portable = profileStore?.portableSnapshot()
        val settings = portableSettings26(portable?.first ?: prefs)
        freezeLegacyRankFacts(settings,ZoneId.systemDefault().id)
        return Archive(
            sessions = readSessions(),
            sets = readSets(),
            entries = readEntries(),
            settings = settings,
            rankPauses = readRankPauses(), rankFloors = readRankFloors(), rankOptions = readRankOptions(),
            rankCalibration = readRankCalibration(), rankObservations = readRankObservations(),
            profile14 = portable?.second, bodyMeasurements = readBody14(), workoutNotes16 = readNotes16(),
            food20 = foodStorage20.snapshotFood20().takeUnless { it == FoodArchive20() },
            recipes21 = recipeStorage21.snapshotRecipes21().takeUnless { it.versions.isEmpty() },
            supplements21 = supplementStorage21.snapshotSupplements21().takeUnless { it.cards.isEmpty() && it.events.isEmpty() },
            goals22 = goalStorage22.snapshotGoals22().takeUnless { it.versions.isEmpty() },
            xp23 = xpStore23.exportPortable23(settings["prestige"]?.toIntOrNull() ?: 0),
            achievements23 = achievementStore23.exportAchievements23(),
            series23 = seriesStore23.snapshotSeries23().takeUnless { it.rows.isEmpty() },
            rankPromotions23 = promotionJournal23?.export23()?.takeUnless { it.isEmpty() },
        )
    }

    @Transaction
    open suspend fun replaceAll(next: Archive, prefs: Map<String, String>) {
        next.validate()
        check(openCount() == 0 && slotLength("pending") == null)
        val previous = ArchiveCodec.encodeCheckpoint(snapshot(prefs))
        checkpoint(LocalSnapshot("rollback", previous))
        checkpoint(LocalSnapshot("pending",ArchiveCodec.encodeCheckpoint(Archive(
            settings=portableSettings26(next.settings),profile14=next.profile14))))
        restoreTestBoundary26(RestorePhase26.ROOM_PENDING_WRITTEN)
        clearSessions()
        clearEntries()
        // Invalidate local-only water undo and widget commands created before this archive restore.
        checkpoint(LocalSnapshot(WATER_GENERATION_SLOT21,uid().encodeToByteArray()))
        insertSessions(next.sessions)
        val zone = ZoneId.systemDefault().id
        insertPreparedSets(next.sets.map { it.freezeRank(next.settings,zone,true) })
        insertEntries(next.entries)
        replaceRankFacts(next)
        replaceBody14(next.bodyMeasurements)
        replaceNotes16(next.workoutNotes16)
        // Same Room database and coroutine transaction as the legacy diary, rollback and pending prefs.
        foodStorage20.replaceFood20(next.food20 ?: FoodArchive20())
        recipeStorage21.replaceRecipes21(next.recipes21 ?: RecipeArchive21())
        supplementStorage21.replaceSupplements21(next.supplements21 ?: SupplementsArchive21())
        goalStorage22.replaceGoals22(next.goals22 ?: GoalArchive22())
        xpStore23.replacePortable23(next.xp23,next.settings["prestige"]?.toIntOrNull() ?: 0)
        achievementStore23.replaceAchievements23(next.achievements23)
        seriesStore23.replaceSeries23(next.series23 ?: SeriesPortable23())
        promotionJournal23?.replace23(next.rankPromotions23)
        healthStore24?.forgetAll24()
        exchangeStore25?.clearProgramLinks26()
        restoreTestBoundary26(RestorePhase26.ROOM_BEFORE_COMMIT)
    }

    @Transaction
    open suspend fun revise(session: Session, items: List<Effort>) {
        require(session.ended != null && session.deletedAt == null && items.isNotEmpty())
        val previous = forSession(session.id).associateBy { it.id }
        val settings = readRankSettings()
        val zone = ZoneId.systemDefault().id
        val prepared = items.map { it.prepareRank15(previous[it.id],settings,zone) }
        Archive(sessions=listOf(session),sets=prepared,settings=settings).validate()
        check(update(session) == 1)
        removeSets(session.id)
        insertPreparedSets(prepared)
    }

    @Transaction
    open suspend fun importHistory(s: Session, items: List<Effort>): Boolean {
        val sameDay =
            readSessions().filter { it.ended != null && Instant.ofEpochMilli(it.started).atZone(it.rankDiaryZone()).toLocalDate() == Instant.ofEpochMilli(s.started).atZone(s.rankDiaryZone()).toLocalDate() }
        if (sameDay.any { prior -> forSession(prior.id).let { matchingSets(it,items) || sameNoteImport16(it,items) } }) return false
        insert(s)
        insertSets(items)
        return true
    }

    @Query("SELECT * FROM Entry WHERE day=:day ORDER BY stamped DESC")
    abstract suspend fun readEntriesForDay20(day:String):List<Entry>

    @Query("SELECT * FROM Entry WHERE id=:id LIMIT 1")
    abstract suspend fun readEntry21(id: String): Entry?

    @Query("UPDATE Entry SET water=:waterMl WHERE id=:id")
    abstract suspend fun updateWater21(id: String, waterMl: Int): Int

    @Query("DELETE FROM LocalSnapshot WHERE slot=:name")
    abstract suspend fun clearWaterSlot21(name: String)

    @Insert abstract suspend fun add(entry: Entry)

    @Delete abstract suspend fun delete(entry: Entry)
}

@Database(
    entities = [Session::class, Effort::class, Entry::class, LocalSnapshot::class,
        RankPauseRecord::class, RankFloorRecord::class, RankOptionsRecord::class,
        RankCalibrationRecord::class, RankObservationRecord::class, RankSnapshotRow::class,
        BodyMeasurement14::class, WorkoutNote16::class,
        FoodMealRow20::class, FoodTemplateRow20::class, FoodGoalRow20::class,
        FoodOperation20::class, FoodShelfRow20::class,
        RecipeRow21::class, SupplementCard21::class, SupplementEvent21::class, GoalRow22::class, XpStateRow23::class, AchievementStateRow23::class, SeriesStateRow23::class, RankPromotionRow23::class, HealthLink24::class, HealthRow24::class, HealthDay24::class, HealthExportRow24::class, ExchangeHistoryRow25::class],
    version = GymDb.SCHEMA_VERSION,
    exportSchema = true,
)
abstract class GymDb : RoomDatabase() {
    protected abstract fun generatedJournal(): Journal
    abstract fun foodJournal20(): FoodJournal20

    abstract fun recipeDao21(): RecipeDao21
    abstract fun supplements21(): SupplementDao21
    abstract fun goals22(): GoalDao22
    abstract fun xpJournal23(): XpJournal23
    abstract fun achievements23(): AchievementJournal23
    abstract fun series23(): SeriesDao23
    abstract fun promotions23(): RankPromotionDao23
    abstract fun healthImport24(): HealthImportDao24
    abstract fun healthExports24(): HealthExerciseExportDao24
    abstract fun exchangeHistory25(): ExchangeHistoryDao25

    fun journal(): Journal = generatedJournal().also {
        it.foodStorage20 = foodJournal20()
        it.recipeStorage21 = recipeDao21()
        it.supplementStorage21 = supplements21()
        it.goalStorage22 = goals22()
        it.xpStore23 = xpJournal23()
        it.achievementStore23 = achievements23()
        it.seriesStore23 = series23()
        it.promotionJournal23 = promotions23()
        it.healthStore24 = healthImport24()
        it.exchangeStore25 = exchangeHistory25()
    }

    companion object {
        const val SCHEMA_VERSION=15
        val EXCHANGE25: Migration = object : Migration(14,15) {
            override fun migrate(db:SupportSQLiteDatabase) = createExchangeHistory25(db)
        }
        val HEALTH24: Migration = object : Migration(13,14) {
            override fun migrate(db:SupportSQLiteDatabase) {
                createHealthImport24(db)
                createHealthExerciseExport24(db)
            }
        }
        val AWARDS23: Migration = object : Migration(12,13) {
            override fun migrate(db:SupportSQLiteDatabase) {
                createXpJournal23(db)
                createAchievementJournal23(db)
                createSeriesStorage23(db)
                createRankPromotions23(db)
            }
        }
        val GOALS22: Migration = object : Migration(11,12) {
            override fun migrate(db:SupportSQLiteDatabase) = createGoalStorage22(db)
        }
        val FOOD20: Migration = object : Migration(9,10) {
            override fun migrate(db:SupportSQLiteDatabase) = createFoodJournal20(db)
        }
        val NUTRITION21: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createRecipeStorage21(db)
                createSupplements21(db)
            }
        }
        fun allMigrations():Array<Migration> = arrayOf(UPGRADE,JOURNAL,CATALOGUE,RANKS,BODY,EFFORT_CONTEXT,WORKOUT_JOURNAL,PROGRAM_HISTORY,FOOD20,NUTRITION21,GOALS22,AWARDS23,HEALTH24,EXCHANGE25)
        val UPGRADE =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Session ADD COLUMN deletedAt INTEGER")
                    db.execSQL(
                        "CREATE TABLE LocalSnapshot (slot TEXT NOT NULL PRIMARY KEY, content BLOB NOT NULL)"
                    )
                }
            }
        val JOURNAL =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Session ADD COLUMN note TEXT")
                    db.execSQL("ALTER TABLE Session ADD COLUMN repeatId TEXT")
                    db.execSQL("ALTER TABLE Effort ADD COLUMN note TEXT")
                    db.execSQL("ALTER TABLE Effort ADD COLUMN restSec INTEGER")
                    db.execSQL("ALTER TABLE Effort ADD COLUMN rpe INTEGER")
                }
            }
        val CATALOGUE =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE Effort ADD COLUMN movementId TEXT")
                    db.execSQL("ALTER TABLE Effort ADD COLUMN arms TEXT")
                    db.execSQL("ALTER TABLE Effort ADD COLUMN kind TEXT NOT NULL DEFAULT 'WORK'")
                    db.execSQL("UPDATE Effort SET kind='WARMUP' WHERE warmup=1")
                    originalLibrary.forEach { m ->
                        db.execSQL(
                            "UPDATE Effort SET movementId=? WHERE name=? OR name=? COLLATE NOCASE",
                            arrayOf(m.id, m.name, m.en),
                        )
                    }
                }
            }
        val RANKS: Migration = RANK_MIGRATION
        val BODY: Migration = object : Migration(5,6) {
            override fun migrate(db:SupportSQLiteDatabase) = createBodyMeasurements14(db)
        }
        val EFFORT_CONTEXT: Migration = object : Migration(6,7) {
            override fun migrate(db:SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Effort ADD COLUMN typedLoadJson TEXT")
                db.execSQL("ALTER TABLE Effort ADD COLUMN movementRevision INTEGER")
                db.execSQL("ALTER TABLE Effort ADD COLUMN side15 TEXT")
            }
        }
        val WORKOUT_JOURNAL: Migration = object : Migration(7,8) {
            override fun migrate(db:SupportSQLiteDatabase) = createWorkoutJournal16(db)
        }
        val PROGRAM_HISTORY: Migration = object : Migration(8,9) {
            override fun migrate(db:SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Session ADD COLUMN frozenProgram17 TEXT")
            }
        }
        private val RANK_CACHE_CALLBACK = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) { invalidateRankCaches(db) }
        }
        @Volatile private var db: GymDb? = null

        fun get(c: Context) =
            db
                ?: synchronized(this) {
                    db
                        ?: Room.databaseBuilder(c.applicationContext, GymDb::class.java, "gym.db")
                            .addMigrations(*allMigrations())
                            .addCallback(RANK_CACHE_CALLBACK)
                            .build()
                            .also { built ->
                                val profile = c.applicationContext.prefs()
                                val app = c.applicationContext
                                built.journal().profileStore = app.profileStore14()
                                built.journal().clearLocalRemindersAfterRestore = { SupplementReminders21.disableAfterRestore21(app); Motivation23.disableAfterRestore(app); disableHealthSleep24(app); disableHealthExport24(app) }
                                built.journal().readRankSettings = {
                                    profile.all.filterKeys { key -> key == "weight" || key == "library" || key.startsWith("target:") }
                                        .mapValues { it.value.toString() }
                                }
                                db = built
                            }
                }
    }
}

data class State(val sessions:List<Session>,val sets:List<Effort>,val entries:List<Entry>,
    val pauseFacts:List<RankPauseRecord> = emptyList(), val floorFacts:List<RankFloorRecord> = emptyList(),
    val rankOptions:RankOptionsRecord = RankOptionsRecord(), val calibrationFacts:List<RankCalibrationRecord> = emptyList(),
    val observations:List<RankObservationRecord> = emptyList(),
    val bodyMeasurements:List<BodyMeasurement14> = emptyList(),
    val workoutNotes16:List<WorkoutNote16> = emptyList()) {
    val active = sessions.find { it.ended == null }
    val trash = sessions.filter { it.deletedAt != null }.sortedByDescending { it.deletedAt }
    val history = sessions.filter { it.ended != null && it.deletedAt == null }
    private val finished = history.mapTo(hashSetOf()) { it.id }
    val complete = sets.filter { it.session in finished && !it.warmup }
    val xp = complete.groupBy { it.session }.values.sumOf { 50 + it.size.coerceAtMost(20) * 5 }

    fun level(prestige: Int) = (1 + xp / 250 - prestige * 100).coerceIn(1, 100)

    fun weekly(date: LocalDate): Map<Muscle, Double> {
        val ids =
            history.filter { Instant.ofEpochMilli(it.started).atZone(it.rankDiaryZone()).toLocalDate() in date.minusDays(6)..date }.map { it.id }.toSet()
        val map = mutableMapOf<Muscle, Double>()
        for (e in complete.filter { it.session in ids }) {
            e.frozenImpact15().groups.forEach { (m,k) -> map[m] = (map[m] ?: 0.0) + k }
        }
        return map
    }
}

class GymVM(application: Application) : AndroidViewModel(application) {
    var outgoing: ByteArray? = null
    private val db=GymDb.get(application)
    val data = db.journal()
    val food20 = db.foodJournal20()
    val state =
        combine(data.sessions(), data.efforts(), data.entries(), data.rankInputs(),
            combine(data.bodyFlow14(),data.notesFlow16(),::Pair)) { sessions, sets, entries, facts, other ->
            State(sessions, sets, entries, facts.pauses, facts.floors, facts.options ?: RankOptionsRecord(),
                facts.calibration,facts.observations,other.first,other.second)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun writeFood20(action:suspend FoodJournal20.() -> Unit) {
        viewModelScope.launch {
            food20.action()
            refreshWidgets(getApplication<Application>())
        }
    }

    fun write(action: suspend Journal.() -> Unit) {
        viewModelScope.launch {
            data.action()
            refreshWidgets(getApplication<Application>())
        }
    }
}

data class Movement(
    val name: String,
    val en: String,
    val muscle: Muscle,
    val extra: Map<Muscle, Double>,
    val id: String,
    val equipment: String,
) {
    val paired
        get() = equipment == "D"

    val dumbbell
        get() = equipment in listOf("D", "S", "P")
}

fun exercise(name: String) = catalogue.find {
    it.name.equals(name, true) || it.en.equals(name, true)
}
