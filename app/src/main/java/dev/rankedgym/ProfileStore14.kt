package dev.rankedgym

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class ProfileDisk14(
    val value: ProfileState14,
    val pendingLegacy: Map<String,String?> = emptyMap(),
    val replaceLegacy: Boolean = false,
)

private val profileKey14 = stringPreferencesKey("profile_settings_v1")
private val profileJson14 = Json { encodeDefaults = true }
private fun Preferences.readProfileDisk14(): ProfileDisk14 =
    profileJson14.decodeFromString<ProfileDisk14>(
        checkNotNull(this[profileKey14]) { "Profile migration did not create a record" },
    ).also { it.value.validate() }

private fun writeProfileDisk14(data:ProfileDisk14) = profileJson14.encodeToString(data)

/**
 * Settings owner for the migrated keys. Existing modules still own plan/rack/schedule and timer
 * runtime preferences. Writes across the boundary record a replayable patch first; the old
 * preferences are not deleted. read() drains a pending patch before the legacy UI opens.
 */
class ProfileStore14 private constructor(
    private val data: DataStore<Preferences>,
    private val legacy: SharedPreferences,
    scope: CoroutineScope,
) {
    private val lock = Mutex()
    private val legacyState = MutableStateFlow(legacy.portable())
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "restSeconds" || key == "useRpe") legacyState.value = legacy.portable()
    }

    init {
        legacy.registerOnSharedPreferenceChangeListener(listener)
        scope.coroutineContext[Job]?.invokeOnCompletion {
            legacy.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    val state: Flow<ProfileState14> = combine(data.data, legacyState) { prefs, old ->
        val record = prefs.readProfileDisk14()
        val values = if (record.replaceLegacy) emptyMap() else old
        record.value.liveLegacySettings(values + record.pendingLegacy.mapNotNull { (k,v) -> v?.let { k to it } }.toMap())
    }.distinctUntilChanged()

    suspend fun read(): ProfileState14 = withContext(Dispatchers.IO) { lock.withLock { readLocked() } }

    private suspend fun readLocked(): ProfileState14 = portableLocked().second

    /** Capture both archive views in one lock after replaying any saved compatibility patch. */
    internal suspend fun portableSnapshot(): Pair<Map<String,String>,ProfileState14> =
        withContext(Dispatchers.IO) { lock.withLock { portableLocked() } }

    private suspend fun portableLocked(): Pair<Map<String,String>,ProfileState14> {
        val disk = data.data.first().readProfileDisk14()
        if (disk.replaceLegacy || disk.pendingLegacy.isNotEmpty()) flushLocked(disk)
        val raw = legacy.portable()
        val typed = disk.value.liveLegacySettings(raw)
        return raw.withMirroredProfile14(typed) to typed
    }

    private suspend fun flushLocked(disk:ProfileDisk14,onLegacyWritten:()->Unit={}) {
        legacy.writeLegacy14(disk.pendingLegacy,clear=disk.replaceLegacy)
        onLegacyWritten()
        legacyState.value = legacy.portable()
        data.edit { it[profileKey14] = writeProfileDisk14(ProfileDisk14(disk.value)) }
    }

    suspend fun update(transform:(ProfileState14)->ProfileState14):ProfileState14 =
        updateLegacyAndProfile(emptyMap(),transform)

    /**
     * The plan + priorPlan + schedule/rack patch is committed in one legacy editor, after the
     * durable typed state and an intent to apply it are stored together.
     */
    suspend fun updateLegacyAndProfile(
        settings: Map<String,String>,
        transform:(ProfileState14)->ProfileState14,
    ):ProfileState14 = withContext(Dispatchers.IO) {
        lock.withLock {
            require(settings.keys.all { it in onboardingLegacyPatchKeys14 })
            val prior = readLocked()
            val next = transform(prior).validate()
            val mirror = next.mirrors().filter { (key,value) -> prior.mirrors()[key] != value }
            val patch = mirror + settings
            if (settings.isNotEmpty()) {
                val merged = legacy.portable().toMutableMap()
                patch.forEach { (k,v) -> if (v == null) merged.remove(k) else merged[k] = v }
                Archive(settings=merged,profile14=next).validate()
            }
            if (patch.isNotEmpty() || next != prior) {
                val disk = ProfileDisk14(next,patch)
                data.edit { it[profileKey14] = writeProfileDisk14(disk) }
                if(patch.isNotEmpty()) flushLocked(disk)
            }
            next
        }
    }

    /** The Room pending restore remains until both stores durably finish. Safe after a crash. */
    internal suspend fun restore(settings:Map<String,String>,value:ProfileState14?,boundary:(RestorePhase26)->Unit={}) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val next = value?.validate() ?: ProfileState14.fromLegacy(settings)
                val compatible = if (value == null) settings else settings.withMirroredProfile14(next)
                val disk = ProfileDisk14(next,compatible,replaceLegacy=true)
                data.edit { it[profileKey14] = writeProfileDisk14(disk) }
                boundary(RestorePhase26.PROFILE_INTENT)
                flushLocked(disk) { boundary(RestorePhase26.LEGACY_MIRROR) }
            }
        }

    companion object {
        private fun create(file:File,legacy:SharedPreferences,scope:CoroutineScope):ProfileStore14 {
            val migration = object : DataMigration<Preferences> {
                override suspend fun shouldMigrate(currentData:Preferences) = currentData[profileKey14] == null
                override suspend fun migrate(currentData:Preferences):Preferences {
                    val state = ProfileState14.fromLegacy(legacy.portable())
                    return currentData.toMutablePreferences().also {
                        it[profileKey14] = writeProfileDisk14(ProfileDisk14(state))
                    }
                }
                override suspend fun cleanUp() = Unit // Other modules and previous APKs still read legacy keys.
            }
            val fileStore = PreferenceDataStoreFactory.create(migrations=listOf(migration),scope=scope) { file }
            return ProfileStore14(fileStore,legacy,scope)
        }

        fun forTest(file:File,legacy:SharedPreferences,scope:CoroutineScope) = create(file,legacy,scope)

        @Volatile private var instance:ProfileStore14? = null
        internal fun get(context:Context):ProfileStore14 = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                create(app.preferencesDataStoreFile("ranked_profile14"), app.prefs(),
                    CoroutineScope(SupervisorJob() + Dispatchers.IO))
            }.also { instance = it }
        }
    }
}

fun Context.profileStore14(): ProfileStore14 = ProfileStore14.get(this)

/** The typed archive, when present, owns migrated keys, including absent/explicitly cleared
 * values. Non-profile facts (plans, equipment, targets, etc.) remain in the legacy map. */
internal fun Map<String,String>.withMirroredProfile14(value:ProfileState14):Map<String,String> =
    toMutableMap().apply {
        for ((key, mirror) in value.validate().mirrors()) {
            if (mirror == null) remove(key) else put(key, mirror)
        }
    }
