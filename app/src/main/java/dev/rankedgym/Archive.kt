package dev.rankedgym

import android.content.SharedPreferences
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import java.time.LocalDate
import javax.crypto.*
import javax.crypto.spec.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

private val strings =
    setOf(
        "name",
        "height",
        "weight",
        "restSession",
        "plan",
        "priorPlan",
        "library",
        "programShelf",
        "schedule",
        "rack",
        "growth",
        "block",
        "missChoice",
    )
private val ints = setOf("goal", "prestige", "glass", "kcal", "water", "restSeconds")
private val bools = setOf("ready", "en", "useRpe", "restAlerts")

private val transientLegacy26=setOf("restSession","restUntil","pausedRest")
internal fun portableKey26(key:String):Boolean =
    key !in transientLegacy26 && (key in strings || key in ints || key in bools ||
        key==PROGRAM_WORKSPACE_KEY17 || key==PROGRAM_EXCHANGE_MAP_KEY25 ||
        key.startsWith("target:") && key.length in 8..87 && key.none(Char::isISOControl))

/** Do not export credentials, active timers, local permissions or future keys by default. */
internal fun portableSettings26(raw:Map<String,String>):Map<String,String> = raw.filterKeys(::portableKey26)

fun SharedPreferences.portable():Map<String,String> = all.mapNotNull { (key,value) ->
    if(!portableKey26(key)) null else when {
        key in bools && value is Boolean -> key to value.toString()
        key in ints && value is Int -> key to value.toString()
        key !in bools && key !in ints && value is String -> key to value
        else -> null
    }
}.toMap()

@Serializable
data class Archive(
    val created: Long = now(),
    val sessions: List<Session> = emptyList(),
    val sets: List<Effort> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val rankPauses: List<RankPauseRecord> = emptyList(),
    val rankFloors: List<RankFloorRecord> = emptyList(),
    val rankOptions: RankOptionsRecord? = null,
    val rankCalibration: List<RankCalibrationRecord> = emptyList(),
    val rankObservations: List<RankObservationRecord> = emptyList(),
    val profile14: ProfileState14? = null,
    val bodyMeasurements: List<BodyMeasurement14> = emptyList(),
    val workoutNotes16: List<WorkoutNote16> = emptyList(),
    val food20: FoodArchive20? = null,
    val recipes21: RecipeArchive21? = null,
    val supplements21: SupplementsArchive21? = null,
    val goals22: GoalArchive22? = null,
    val xp23: XpArchive23? = null,
    val achievements23: AchievementArchive23? = null,
    val series23: SeriesPortable23? = null,
    val rankPromotions23: List<RankPromotionRow23>? = null,
) {
    fun validate() {
        require(created in 0..253402300799999L)
        profile14?.validate()
        food20?.validate()
        recipes21?.validate()
        supplements21?.validate()
        goals22?.validate()
        xp23?.career()
        achievements23?.checked()
        series23?.validate()
        rankPromotions23?.let(::checkedPromotions23)
        require(workoutNotes16.distinctBy { it.scope to it.ownerId }.size == workoutNotes16.size)
        workoutNotes16.forEach { it.validate() }
        sets.groupBy { it.session }.values.forEach(::validateWorkoutLinks16)
        require(bodyMeasurements.distinctBy { it.id }.size == bodyMeasurements.size)
        bodyMeasurements.forEach { it.validate() }
        require(rankPauses.distinctBy { it.id }.size == rankPauses.size)
        require(rankFloors.distinctBy { it.groupId }.size == rankFloors.size)
        require(rankCalibration.distinctBy { it.id }.size == rankCalibration.size)
        require(rankObservations.distinctBy { it.id }.size == rankObservations.size)
        rankPauses.forEach { it.validate() }; rankFloors.forEach { it.validate() }
        rankCalibration.forEach { it.validate() }; rankObservations.forEach { it.validate() }
        rankOptions?.validate()
        sets.forEach { it.validateRank() }
        val book = decodeBook(settings["library"])
        val ids = sessions.mapTo(hashSetOf()) { it.id }
        require(ids.size == sessions.size && sessions.count { it.ended == null } <= 1)
        require(
            sessions.all {
                it.id.isNotBlank() &&
                    (it.diaryZone == null || runCatching { java.time.ZoneId.of(it.diaryZone) }.isSuccess) &&
                    it.title.isNotBlank() &&
                    it.title.length <= 80 &&
                    it.note.orEmpty().length <= 1000 &&
                    (it.wellbeing16 == null || it.wellbeing16 in 1..5) &&
                    it.started in 0..253402300799999L &&
                    (it.ended == null && it.deletedAt == null ||
                        it.ended != null && it.ended in it.started..253402300799999L)
            }
        )
        sessions.forEach { s -> s.frozenProgram17?.let {
            require(s.repeatId==null)
            decodeFrozenProgramDay17(it)
        } }
        require(sets.mapTo(hashSetOf()) { it.id }.size == sets.size)
        require(
            sets.all {
                it.session in ids &&
                    it.id.isNotEmpty() &&
                    it.name.isNotBlank() &&
                    it.name.length <= 80 &&
                    it.kg in 0.0..2000.0 &&
                    (it.typedLoadJson != null || it.complex16Json != null || it.reps in 1..999) &&
                    (it.movementId == null || it.movement() != null ||
                        book.revision(it.movementId,it.movementRevision) != null) &&
                    (it.movementRevision == null || it.movementId?.let { id ->
                        book.revision(id,it.movementRevision)
                    } != null) &&
                    (it.typedLoadJson != null || it.arms == null || it.movement()?.paired == true ||
                        it.movementId?.let { id -> book.revision(id,it.movementRevision)?.asMovement()?.paired } == true) &&
                    it.warmup == (it.kind == SetKind.WARMUP) &&
                    JournalRules.valid(it.rir, it.rpe) &&
                    it.note.orEmpty().length <= 1000 &&
                    (it.restSec == null || it.restSec >= 0)
            }
        )
        require(entries.mapTo(hashSetOf()) { it.id }.size == entries.size)
        entries.forEach { e ->
            LocalDate.parse(e.day)
            require(
                e.id.isNotEmpty() &&
                    e.kcal in 0..50000 &&
                    e.water in 0..50000 &&
                    listOf(e.protein, e.fat, e.carbs).all { it in 0.0..10000.0 }
            )
        }
        for ((k, v) in settings) {
            when {
                k in bools -> v.toBooleanStrict()
                k == "goal" -> require(v.toInt() in 0..4)
                k == "restSeconds" -> require(v.toInt() in 1..3600)
                k == "glass" -> require(v.toInt() in 1..2000)
                k == "prestige" -> require(v.toInt() in 0..80000)
                k in ints -> require(v.toInt() in 0..50000)
                k == "restUntil" || k == "pausedRest" -> v.toLong()
                k == "rack" -> decodeRack(v)
                k == "growth" -> decodeRules(v)
                k == "missChoice" -> require(v == "skip" || v == "move")
                k == "block" -> readBlock(v, book)
                k == "schedule" -> decodeCalendar(v)
                k == "programShelf" -> readShelf(v, book)
                k == PROGRAM_WORKSPACE_KEY17 -> decodeProgramWorkspace17(v)
                k == PROGRAM_EXCHANGE_MAP_KEY25 -> decodeProgramExchangeMap25(v)
                k == "library" -> Unit
                k == "plan" || k == "priorPlan" -> parsePlan(v, book)
                k in strings || portableKey26(k) -> require(v.length <= 128)
                else -> error("Unsupported preference")
            }
        }
    }
}

/** RGYM02 writes; RGYM01 remains readable. Authenticate the actual wire magic in both. */
object ArchiveCodec {
    // Frozen rank metadata grows legacy payloads. Read older RGYM01 files unchanged;
    // size-check rollback before clearing any authoritative rows, with a separate local budget.
    const val LIMIT = 48 * 1024 * 1024
    const val CHECKPOINT_LIMIT = 64 * 1024 * 1024
    private val header1 = "RGYM01".encodeToByteArray()
    private val header2 = "RGYM02".encodeToByteArray()
    private val json = Json { encodeDefaults = true }
    private val random = SecureRandom()

    private fun encodeBounded(data:Archive, limit:Int):ByteArray {
        data.validate()
        return json.encodeToString(data).encodeToByteArray().also { require(it.size <= limit) }
    }
    fun encode(data: Archive):ByteArray = encodeBounded(data, LIMIT - 50)
    fun encodeCheckpoint(data: Archive):ByteArray = encodeBounded(data, CHECKPOINT_LIMIT)

    fun decode(bytes: ByteArray) =
        json.decodeFromString<Archive>(bytes.also { require(it.size <= CHECKPOINT_LIMIT) }.decodeToString(throwOnInvalidSequence = true)).also {
            it.validate()
        }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray, header:ByteArray): Cipher {
        require(password.length in 8..256)
        val spec = PBEKeySpec(password.toCharArray(), salt, 600000, 256)
        val key =
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                updateAAD(header)
            }
        } finally {
            key.fill(0)
        }
    }

    fun encrypt(data: Archive, password: String): ByteArray {
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val plain=encode(data.copy(settings=portableSettings26(data.settings)))
        return try {
            header2 + salt + iv + cipher(Cipher.ENCRYPT_MODE,password,salt,iv,header2).doFinal(plain)
        } finally { plain.fill(0) }
    }

    fun decrypt(file: ByteArray, password: String): Archive {
        require(file.size in 50..LIMIT)
        val header=file.copyOfRange(0,6)
        require(header.contentEquals(header1) || header.contentEquals(header2)) { "Unsupported archive version" }
        val cipher=cipher(Cipher.DECRYPT_MODE,password,file.copyOfRange(6,22),file.copyOfRange(22,34),header)
        val plain=cipher.doFinal(file,34,file.size-34)
        return try { decode(plain) } finally { plain.fill(0) }
    }

    fun read(input: InputStream): ByteArray {
        val buf = ByteArray(8192)
        val out = ByteArrayOutputStream()
        while (true) {
            val count = input.read(buf)
            if (count < 0) break
            if(count==0) {
                val byte=input.read()
                if(byte<0) break
                require(out.size()<LIMIT)
                out.write(byte)
                continue
            }
            require(out.size() + count <= LIMIT)
            out.write(buf, 0, count)
        }
        return out.toByteArray()
    }
}

/** One editor commit for compatibility readers. Caller uses Dispatchers.IO. */
internal fun SharedPreferences.writeLegacy14(settings:Map<String,String?>, clear:Boolean) {
    val editor = edit()
    if(clear) for(key in all.keys) if(portableKey26(key) || key in transientLegacy26) editor.remove(key)
    for ((k, v) in settings) {
        if(!portableKey26(k)) continue
        when {
            v == null -> editor.remove(k)
            k in bools -> editor.putBoolean(k,v.toBooleanStrict())
            k in ints -> editor.putInt(k,v.toInt())
            else -> editor.putString(k,v)
        }
    }
    check(editor.commit()) { "Could not save compatible profile settings" }
}

// Room stores the pending settings in the same transaction as the journal and body events.
// Both profile writes are replayable; only clear this pending marker after all commits succeed.
internal enum class RestorePhase26 { ROOM_PENDING_WRITTEN, ROOM_BEFORE_COMMIT, PROFILE_INTENT, LEGACY_MIRROR, BEFORE_APPLIED }

private suspend fun Journal.finishRestoreLocked26(prefs:SharedPreferences,store:ProfileStore14?) {
    val bytes=slot("pending") ?: return
    val pending=ArchiveCodec.decode(bytes)
    val settings=portableSettings26(pending.settings)
    clearLocalRemindersAfterRestore()
    if(store==null) {
        prefs.writeLegacy14(settings,clear=true)
        restoreTestBoundary26(RestorePhase26.LEGACY_MIRROR)
    } else store.restore(settings,pending.profile14,restoreTestBoundary26)
    restoreTestBoundary26(RestorePhase26.BEFORE_APPLIED)
    applied()
}

suspend fun Journal.finishRestore(prefs:SharedPreferences,store:ProfileStore14? = profileStore) =
    withContext(Dispatchers.IO) {
        profileRestoreLock.withLock { finishRestoreLocked26(prefs,store) }
    }

/** Hold the same gate across Room substitution and durable profile/mirror application. */
suspend fun Journal.replaceAndFinish26(archive:Archive,prefs:SharedPreferences) =
    withContext(Dispatchers.IO+kotlinx.coroutines.NonCancellable) {
        profileRestoreLock.withLock {
            replaceAll(archive,prefs.portable())
            finishRestoreLocked26(prefs,profileStore)
        }
    }
