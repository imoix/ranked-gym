package dev.rankedgym

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

private const val HEALTH_PERMISSION_PREFIX24 = "android.permission.health."

/** EXERCISE is a write-only opt-in. No history, route, or background access. */
enum class HealthKind24(read: String? = null, write: String? = null) {
    SLEEP("READ_SLEEP"),
    HEART_RATE("READ_HEART_RATE"),
    HRV("READ_HEART_RATE_VARIABILITY"),
    STEPS("READ_STEPS"),
    WEIGHT("READ_WEIGHT"),
    BODY_FAT("READ_BODY_FAT"),
    LEAN_BODY_MASS("READ_LEAN_BODY_MASS"),
    EXERCISE(write = "WRITE_EXERCISE");

    val readPermission: String? = read?.let { HEALTH_PERMISSION_PREFIX24 + it }
    val writePermission: String? = write?.let { HEALTH_PERMISSION_PREFIX24 + it }
}

enum class HealthAvailability24 { AVAILABLE, MISSING, UNSUPPORTED }
enum class HealthFailure24 { UNAVAILABLE, PERMISSION, TOKEN_EXPIRED, TRANSIENT, INVALID, UNSUPPORTED }

/** Do not retain platform exception text, tokens, origins, or measurements in logs. */
class HealthProviderException24(val failure: HealthFailure24) : RuntimeException(failure.name)

data class HealthSample24(val time: Instant, val value: Double)
data class HealthStage24(val start: Instant, val end: Instant, val type: Int)

/** Units: interval duration in minutes, count, beats/minute samples, HRV milliseconds,
 * mass kg, body fat percent. Offsets are the source data, not the reading device's current zone. */
data class HealthFact24(
    val kind: HealthKind24,
    val id: String,
    val origin: String,
    val start: Instant,
    val end: Instant?,
    val startOffset: ZoneOffset?,
    val endOffset: ZoneOffset?,
    val value: Double?,
    val samples: List<HealthSample24> = emptyList(),
    val stages: List<HealthStage24> = emptyList(),
    val modified: Instant,
)

data class HealthPage24(val facts: List<HealthFact24>, val nextPageToken: Long?)
data class HealthDeletion24(val id: String, val modified: Instant)
data class HealthChanges24(
    val upserts: List<HealthFact24>,
    val deletions: List<HealthDeletion24>,
    val nextToken: String,
    val hasMore: Boolean,
)

/** Null value means no available measure. Zero means a reported zero. */
data class HealthTotal24(val value: Double?, val origins: Set<String>)

interface HealthProvider24 {
    val localOrigin: String
    fun availability(): HealthAvailability24
    fun grants(): Set<String>
    suspend fun page(kind: HealthKind24, start: Instant, end: Instant, pageToken: Long? = null): HealthPage24
    suspend fun token(kind: HealthKind24): String
    suspend fun changes(kind: HealthKind24, token: String): HealthChanges24
    suspend fun totals(kind: HealthKind24, start: Instant, end: Instant): HealthTotal24
}

internal fun requestedHealthPermissions24(kinds: Set<HealthKind24>) =
    HealthKind24.entries.filter(kinds::contains)
        .flatMap { listOfNotNull(it.readPermission, it.writePermission) }
        .toSet()

internal fun healthAvailability24(sdk: Int, isProfile: Boolean, hasManager: Boolean): HealthAvailability24 =
    when {
        sdk < 34 || isProfile -> HealthAvailability24.UNSUPPORTED
        !hasManager -> HealthAvailability24.MISSING
        else -> HealthAvailability24.AVAILABLE
    }

internal fun readGrant24(availability: HealthAvailability24, kind: HealthKind24, grants: Set<String>) {
    when (availability) {
        HealthAvailability24.MISSING -> throw HealthProviderException24(HealthFailure24.UNAVAILABLE)
        HealthAvailability24.UNSUPPORTED -> throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
        HealthAvailability24.AVAILABLE -> Unit
    }
    val permission = kind.readPermission ?: throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
    if (permission !in grants) throw HealthProviderException24(HealthFailure24.PERMISSION)
}

internal fun checkedHealthPageToken24(token: Long): Long? = token.takeUnless { it == -1L }

internal fun minutesHealth24(start: Instant, end: Instant): Double {
    if (end < start) throw HealthProviderException24(HealthFailure24.INVALID)
    return Duration.between(start, end).toMillis() / 60_000.0
}

internal fun totalHealth24(kind: HealthKind24, raw: Long?, origins: Set<String>): HealthTotal24 {
    if (kind != HealthKind24.SLEEP && kind != HealthKind24.STEPS) {
        throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
    }
    if (raw != null && raw < 0L) throw HealthProviderException24(HealthFailure24.INVALID)
    return HealthTotal24(
        if (kind == HealthKind24.SLEEP) raw?.div(60_000.0) else raw?.toDouble(),
        if (raw != null) origins else emptySet(),
    )
}
