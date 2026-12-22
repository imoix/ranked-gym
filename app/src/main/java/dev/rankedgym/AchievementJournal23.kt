package dev.rankedgym

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val MAX_ACHIEVEMENT_TIME23 = 253402300799999L
private const val MAX_ACHIEVEMENT_PAYLOAD23 = 64_000

@Serializable
data class AchievementUnlock23(
    val id: String,
    val unlockedAtMs: Long,
    val ruleVersion: Int = Achievements23.RULE_VERSION,
    val acknowledged: Boolean = false,
) {
    val eventKey get() = "unlock:$id:$unlockedAtMs"
}

@Serializable
data class AchievementArchive23(
    val initialized: Boolean = false,
    val unlocked: List<AchievementUnlock23> = emptyList(),
    val favorites: List<String> = emptyList(),
    val cosmeticId: String? = null,
    val format: Int = 1,
) {
    val pending get() = unlocked.filterNot(AchievementUnlock23::acknowledged)
    fun checked(): AchievementArchive23 {
        require(format == 1)
        require(initialized || (unlocked.isEmpty() && favorites.isEmpty() && cosmeticId == null))
        require(unlocked.size <= Achievements23.catalogue.size)
        require(unlocked.all {
            Achievements23.definition(it.id) != null && it.ruleVersion == Achievements23.RULE_VERSION &&
                it.unlockedAtMs in 0..MAX_ACHIEVEMENT_TIME23
        })
        val unlockedIds = unlocked.mapTo(hashSetOf(), AchievementUnlock23::id)
        require(unlockedIds.size == unlocked.size)
        require(favorites.size <= 3 && favorites.distinct().size == favorites.size && favorites.all { it in unlockedIds })
        require(cosmeticId == null || Achievements23.forCosmetic(cosmeticId)?.id in unlockedIds)
        return this
    }

    /** Keep already-earned cosmetics through later corrections. A replay never adds a second award for the same ID. */
    fun reconcile(stats: AchievementStats23, atMs: Long, announce: Boolean = true): AchievementArchive23 {
        checked()
        require(atMs in 0..MAX_ACHIEVEMENT_TIME23)
        val earned = unlocked.mapTo(hashSetOf(), AchievementUnlock23::id)
        val additions = Achievements23.progress(stats).mapNotNull {
            if (!it.complete || it.definition.id in earned) null
            else AchievementUnlock23(it.definition.id, atMs, acknowledged = !initialized || !announce)
        }
        return if (initialized && additions.isEmpty()) this
        else copy(initialized = true, unlocked = unlocked + additions)
    }

    fun withFavorites(ids: List<String>) = copy(favorites = ids.toList()).checked()
    fun withCosmetic(id: String?) = copy(cosmeticId = id).checked()

    /** Read/ack can race an archive restore. Ignore a stale event key instead of dismissing the new event. */
    fun withAcknowledged(eventKey: String): AchievementArchive23 {
        if (unlocked.none { it.eventKey == eventKey && !it.acknowledged }) return this
        return copy(unlocked = unlocked.map { if (it.eventKey == eventKey) it.copy(acknowledged = true) else it })
    }
}

internal val achievementJson23 = Json { ignoreUnknownKeys = false; encodeDefaults = true }

@Entity
data class AchievementStateRow23(@PrimaryKey val slot: Int = 0, val payload: String) {
    fun archive(): AchievementArchive23 {
        require(slot == 0 && payload.length <= MAX_ACHIEVEMENT_PAYLOAD23)
        return achievementJson23.decodeFromString<AchievementArchive23>(payload).checked()
    }

    companion object {
        fun from(value: AchievementArchive23): AchievementStateRow23 {
            value.checked()
            return AchievementStateRow23(payload = achievementJson23.encodeToString(
                AchievementArchive23.serializer(), value,
            )).also { require(it.payload.length <= MAX_ACHIEVEMENT_PAYLOAD23) }
        }
    }
}

fun createAchievementJournal23(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE IF NOT EXISTS AchievementStateRow23 (slot INTEGER NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
}

data class AchievementWorkoutRow23(
    val id: String, val startMs: Long, val zoneName: String?, val fromProgram: Boolean, val hasNote: Boolean,
) {
    internal fun fact(): AchievementWorkout23 {
        // Never re-date old achievements just because the phone moves to another time zone.
        val zone = zoneName?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        return AchievementWorkout23(id, Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate(),
            finished = true, fromProgram = fromProgram, hasNote = hasNote)
    }
}

data class AchievementEffortRow23(
    val id: String, val workoutId: String, val movementId: String?, val legacyName: String,
    val primaryGroup: String, val structured: Boolean,
) {
    internal fun fact() = AchievementEffort23(id, workoutId, movementId, legacyName, primaryGroup, structured = structured)
}

internal fun activeAchievementMealDays23(rows: List<FoodMealRow20>): Set<String> = rows.asSequence()
    .map(FoodMealRow20::meal).filter { it.deletedAtMs == null }.map { it.day }.toSet()

@Dao
abstract class AchievementJournal23 {
    @Query("SELECT * FROM AchievementStateRow23 WHERE slot=0")
    protected abstract suspend fun readStateRow23(): AchievementStateRow23?

    @Query("SELECT * FROM AchievementStateRow23 WHERE slot=0")
    protected abstract fun stateRows23(): Flow<AchievementStateRow23?>

    @Upsert
    protected abstract suspend fun saveStateRow23(row: AchievementStateRow23)

    @Query("""
        SELECT s.id, s.started AS startMs,
          COALESCE(s.diaryZone, (SELECT e.rankZone FROM Effort e WHERE e.session=s.id
            AND e.rankZone IS NOT NULL ORDER BY e.recorded,e.id LIMIT 1)) AS zoneName,
          (s.frozenProgram17 IS NOT NULL) AS fromProgram,
          (COALESCE(LENGTH(TRIM(s.note)),0)>0) AS hasNote
        FROM Session s WHERE s.ended IS NOT NULL AND s.deletedAt IS NULL
    """)
    protected abstract suspend fun workoutFacts23(): List<AchievementWorkoutRow23>

    @Query("""
        SELECT e.id, e.session AS workoutId, e.movementId, e.name AS legacyName, e.muscle AS primaryGroup,
          (e.link16Json IS NOT NULL OR e.complex16Json IS NOT NULL) AS structured
        FROM Effort e JOIN Session s ON e.session=s.id
        WHERE s.ended IS NOT NULL AND s.deletedAt IS NULL AND e.warmup=0
    """)
    protected abstract suspend fun effortFacts23(): List<AchievementEffortRow23>

    @Query("SELECT DISTINCT day FROM Entry WHERE kcal>0 OR protein>0 OR fat>0 OR carbs>0")
    protected abstract suspend fun legacyFoodDays23(): List<String>

    // Meal deletion is encoded in the canonical payload rather than a separate SQLite column.
    @Query("SELECT * FROM FoodMealRow20")
    protected abstract suspend fun foodMeals23(): List<FoodMealRow20>

    @Query("SELECT DISTINCT day FROM Entry WHERE water>0")
    protected abstract suspend fun waterDays23(): List<String>

    @Query("SELECT DISTINCT day FROM BodyMeasurement14 WHERE deletedAtMs IS NULL")
    protected abstract suspend fun bodyDays23(): List<String>

    /** Room invalidates for all five source tables even if the returned sentinel value is unchanged.
     * Collect directly, without distinctUntilChanged or StateFlow, after any restore has settled. */
    @Query("""
        SELECT EXISTS(SELECT 1 FROM Session) OR EXISTS(SELECT 1 FROM Effort) OR
          EXISTS(SELECT 1 FROM Entry) OR EXISTS(SELECT 1 FROM FoodMealRow20) OR
          EXISTS(SELECT 1 FROM BodyMeasurement14)
    """)
    abstract fun observeUnlockInputs23(): Flow<Boolean>

    fun stateFlow23(): Flow<AchievementArchive23> = stateRows23().map { it?.archive() ?: AchievementArchive23() }
    private suspend fun read23() = readStateRow23()?.archive() ?: AchievementArchive23()

    private fun dates(values: List<String>) = values.mapNotNullTo(hashSetOf()) {
        runCatching { LocalDate.parse(it) }.getOrNull()?.takeIf { day -> day.year in 1..9999 }
    }

    private suspend fun foodDays23(): List<String> = legacyFoodDays23() + activeAchievementMealDays23(foodMeals23())

    private suspend fun measure23(): AchievementStats23 = Achievements23.measure(
        workoutFacts23().map(AchievementWorkoutRow23::fact), effortFacts23().map(AchievementEffortRow23::fact),
        dates(foodDays23()), dates(waterDays23()), dates(bodyDays23()),
    )

    @Transaction
    open suspend fun progress23(): List<AchievementProgress23> = Achievements23.progress(measure23())

    /** Read source rows and store unlocks in one Room transaction. Concurrent observers cannot double-award. */
    @Transaction
    open suspend fun reconcileFromJournal23(atMs: Long, announce: Boolean = true): AchievementArchive23 {
        val old = read23()
        return old.reconcile(measure23(), atMs, announce).also { if (it != old) saveStateRow23(AchievementStateRow23.from(it)) }
    }

    @Transaction
    open suspend fun setFavorites23(ids: List<String>) {
        val old = read23()
        val next = old.withFavorites(ids)
        if (next != old) saveStateRow23(AchievementStateRow23.from(next))
    }

    @Transaction
    open suspend fun selectCosmetic23(id: String?) {
        val old = read23()
        val next = old.withCosmetic(id)
        if (next != old) saveStateRow23(AchievementStateRow23.from(next))
    }

    @Transaction
    open suspend fun acknowledgeAchievement23(eventKey: String) {
        val old = read23()
        val next = old.withAcknowledged(eventKey)
        if (next != old) saveStateRow23(AchievementStateRow23.from(next))
    }

    @Transaction
    open suspend fun exportAchievements23(): AchievementArchive23 = read23()

    /** Call inside the existing whole-archive restore transaction. Missing payload is a pre-A23 backup,
     * so recompute eligible history silently after restore instead of inventing award events. */
    @Transaction
    open suspend fun replaceAchievements23(payload: AchievementArchive23?) {
        val old = read23()
        val restored = (payload ?: AchievementArchive23()).checked()
        val consumed = old.unlocked.filter(AchievementUnlock23::acknowledged).mapTo(hashSetOf()) { it.eventKey }
        val next = restored.copy(unlocked = restored.unlocked.map {
            if (it.eventKey in consumed) it.copy(acknowledged = true) else it
        })
        if (next != old) saveStateRow23(AchievementStateRow23.from(next))
    }
}
