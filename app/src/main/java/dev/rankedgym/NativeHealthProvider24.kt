package dev.rankedgym

import android.content.Context
import android.content.pm.PackageManager
import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.changelog.ChangeLogTokenRequest
import android.health.connect.changelog.ChangeLogTokenResponse
import android.health.connect.changelog.ChangeLogsRequest
import android.health.connect.changelog.ChangeLogsResponse
import android.health.connect.datatypes.BodyFatRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord
import android.health.connect.datatypes.InstantRecord
import android.health.connect.datatypes.IntervalRecord
import android.health.connect.datatypes.LeanBodyMassRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.WeightRecord
import android.os.Build
import android.os.OutcomeReceiver
import android.os.UserManager
import java.time.Instant
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

internal val healthExecutor24 = Executor { it.run() }

private fun sanitizedHealthFailure24(e: RuntimeException, changes: Boolean): HealthFailure24 =
    when (e) {
        is SecurityException -> HealthFailure24.PERMISSION
        is HealthConnectException -> when (e.errorCode) {
            HealthConnectException.ERROR_SECURITY -> HealthFailure24.PERMISSION
            HealthConnectException.ERROR_UNSUPPORTED_OPERATION -> HealthFailure24.UNSUPPORTED
            HealthConnectException.ERROR_INVALID_ARGUMENT ->
                if (changes) HealthFailure24.TOKEN_EXPIRED else HealthFailure24.INVALID
            else -> HealthFailure24.TRANSIENT
        }
        is UnsupportedOperationException -> HealthFailure24.UNSUPPORTED
        is IllegalArgumentException -> if (changes) HealthFailure24.TOKEN_EXPIRED else HealthFailure24.INVALID
        else -> HealthFailure24.TRANSIENT
    }

/** A late Android callback after timeout/cancellation is discarded; it cannot update Room. */
internal suspend fun <R : Any> awaitHealth24(
    changes: Boolean = false,
    block: (OutcomeReceiver<R, HealthConnectException>) -> Unit,
): R = withTimeoutOrNull(30_000) {
    suspendCancellableCoroutine<R> { continuation ->
        val handled = AtomicBoolean(false)
        if (!continuation.isActive) return@suspendCancellableCoroutine
        try {
            block(object : OutcomeReceiver<R, HealthConnectException> {
                override fun onResult(result: R) {
                    if (handled.compareAndSet(false, true)) continuation.resume(result)
                }
                override fun onError(error: HealthConnectException) {
                    if (handled.compareAndSet(false, true)) {
                        continuation.resumeWithException(HealthProviderException24(sanitizedHealthFailure24(error, changes)))
                    }
                }
            })
        } catch (e: CancellationException) {
            if (handled.compareAndSet(false, true)) continuation.cancel(e)
        } catch (e: RuntimeException) {
            if (handled.compareAndSet(false, true)) {
                continuation.resumeWithException(HealthProviderException24(sanitizedHealthFailure24(e, changes)))
            }
        }
    }
} ?: throw HealthProviderException24(HealthFailure24.TRANSIENT)

private fun rangeHealth24(start: Instant, end: Instant): TimeInstantRangeFilter {
    if (start >= end) throw HealthProviderException24(HealthFailure24.INVALID)
    return TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build()
}

private fun readTypeHealth24(kind: HealthKind24): Class<out Record> =
    when (kind) {
        HealthKind24.SLEEP -> SleepSessionRecord::class.java
        HealthKind24.HEART_RATE -> HeartRateRecord::class.java
        HealthKind24.HRV -> HeartRateVariabilityRmssdRecord::class.java
        HealthKind24.STEPS -> StepsRecord::class.java
        HealthKind24.WEIGHT -> WeightRecord::class.java
        HealthKind24.BODY_FAT -> BodyFatRecord::class.java
        HealthKind24.LEAN_BODY_MASS -> LeanBodyMassRecord::class.java
        HealthKind24.EXERCISE -> throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
    }

internal fun recordToHealthFact24(r: Record, kind: HealthKind24, ownOrigin: String): HealthFact24? {
    val origin = r.metadata.dataOrigin.packageName
    if (origin == ownOrigin) return null
    val id = r.metadata.id
    if (!readTypeHealth24(kind).isInstance(r) || origin.isBlank() || id.isBlank()) {
        throw HealthProviderException24(HealthFailure24.INVALID)
    }
    val interval = r as? IntervalRecord
    val instant = r as? InstantRecord
    val start = interval?.startTime ?: instant?.time
        ?: throw HealthProviderException24(HealthFailure24.INVALID)
    val value = when (r) {
        is SleepSessionRecord -> minutesHealth24(r.startTime, r.endTime)
        is StepsRecord -> r.count.toDouble()
        is WeightRecord -> r.weight.inGrams / 1000.0
        is BodyFatRecord -> r.percentage.value
        is LeanBodyMassRecord -> r.mass.inGrams / 1000.0
        is HeartRateVariabilityRmssdRecord -> r.heartRateVariabilityMillis
        is HeartRateRecord -> null
        else -> throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
    }
    if (value != null && (!value.isFinite() || value < 0)) {
        throw HealthProviderException24(HealthFailure24.INVALID)
    }
    return HealthFact24(
        kind = kind, id = id, origin = origin,
        start = start, end = interval?.endTime,
        startOffset = interval?.startZoneOffset ?: instant?.zoneOffset, endOffset = interval?.endZoneOffset,
        value = value,
        samples = (r as? HeartRateRecord)?.samples.orEmpty().map {
            HealthSample24(it.time, it.beatsPerMinute.toDouble())
        },
        stages = (r as? SleepSessionRecord)?.stages.orEmpty().map {
            HealthStage24(it.startTime, it.endTime, it.type)
        },
        modified = r.metadata.lastModifiedTime,
    )
}

/** Framework-only backend for API 34+. No package visibility query, Google account, work
 * scheduling, or implicit download. Prompting and consent are kept out of the data adapter. */
class NativeHealthProvider24(context: Context) : HealthProvider24 {
    private val app = context.applicationContext
    override val localOrigin = app.packageName

    private fun managerOrNull24(): HealthConnectManager? =
        if (Build.VERSION.SDK_INT < 34) null
        else runCatching { app.getSystemService(HealthConnectManager::class.java) }.getOrNull()

    override fun availability(): HealthAvailability24 {
        val isProfile = runCatching { app.getSystemService(UserManager::class.java)?.let { it.isProfile || !it.isSystemUser } != false }
            .getOrDefault(false)
        return healthAvailability24(Build.VERSION.SDK_INT, isProfile, managerOrNull24() != null)
    }

    override fun grants(): Set<String> =
        if (availability() != HealthAvailability24.AVAILABLE) emptySet()
        else requestedHealthPermissions24(HealthKind24.entries.toSet()).filterTo(linkedSetOf()) {
            runCatching { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        }

    private fun readManager24(kind: HealthKind24): HealthConnectManager {
        readGrant24(availability(), kind, grants())
        return managerOrNull24() ?: throw HealthProviderException24(HealthFailure24.UNAVAILABLE)
    }

    override suspend fun page(kind: HealthKind24, start: Instant, end: Instant, pageToken: Long?): HealthPage24 {
        val manager = readManager24(kind)
        return readPage24(manager, kind, readTypeHealth24(kind), rangeHealth24(start, end), pageToken)
    }

    private suspend fun <T : Record> readPage24(
        manager: HealthConnectManager, kind: HealthKind24, type: Class<T>,
        range: TimeInstantRangeFilter, pageToken: Long?,
    ): HealthPage24 {
        val request = ReadRecordsRequestUsingFilters.Builder(type).setPageSize(128).setTimeRangeFilter(range)
        if (pageToken != null) {
            if (pageToken == -1L) throw HealthProviderException24(HealthFailure24.INVALID)
            request.setPageToken(pageToken)
        }
        val result: ReadRecordsResponse<T> = awaitHealth24 {
            manager.readRecords(request.build(), healthExecutor24, it)
        }
        readManager24(kind)
        return HealthPage24(
            result.records.mapNotNull { recordToHealthFact24(it, kind, localOrigin) },
            checkedHealthPageToken24(result.nextPageToken),
        )
    }

    override suspend fun token(kind: HealthKind24): String {
        val manager = readManager24(kind)
        val request = ChangeLogTokenRequest.Builder().addRecordType(readTypeHealth24(kind)).build()
        val response: ChangeLogTokenResponse = awaitHealth24 {
            manager.getChangeLogToken(request, healthExecutor24, it)
        }
        readManager24(kind)
        return response.token.takeIf { it.isNotBlank() } ?: throw HealthProviderException24(HealthFailure24.INVALID)
    }

    override suspend fun changes(kind: HealthKind24, token: String): HealthChanges24 {
        val manager = readManager24(kind)
        if (token.isBlank()) throw HealthProviderException24(HealthFailure24.INVALID)
        val request = ChangeLogsRequest.Builder(token).setPageSize(128).build()
        val result: ChangeLogsResponse = awaitHealth24(changes = true) {
            manager.getChangeLogs(request, healthExecutor24, it)
        }
        readManager24(kind)
        val next = result.nextChangesToken
        if (next.isBlank() || (next == token && result.hasMorePages())) {
            throw HealthProviderException24(HealthFailure24.INVALID)
        }
        return HealthChanges24(
            result.upsertedRecords.mapNotNull { recordToHealthFact24(it, kind, localOrigin) },
            result.deletedLogs.map {
                val id = it.deletedRecordId.takeIf(String::isNotBlank)
                    ?: throw HealthProviderException24(HealthFailure24.INVALID)
                HealthDeletion24(id, it.deletedTime)
            },
            next, result.hasMorePages(),
        )
    }

    override suspend fun totals(kind: HealthKind24, start: Instant, end: Instant): HealthTotal24 {
        val metric = when (kind) {
            HealthKind24.SLEEP -> SleepSessionRecord.SLEEP_DURATION_TOTAL
            HealthKind24.STEPS -> StepsRecord.STEPS_COUNT_TOTAL
            else -> throw HealthProviderException24(HealthFailure24.UNSUPPORTED)
        }
        val manager = readManager24(kind)
        val request = AggregateRecordsRequest.Builder<Long>(rangeHealth24(start, end))
            .addAggregationType(metric).build()
        val result: AggregateRecordsResponse<Long> = awaitHealth24 {
            manager.aggregate(request, healthExecutor24, it)
        }
        readManager24(kind)
        val raw = result.get(metric)
        val origins = if (raw == null) emptySet() else result.getDataOrigins(metric)
            .mapTo(linkedSetOf()) { it.packageName }
        // Ranked-gym never writes these types. Refuse an ambiguous aggregate if an older or
        // unrelated installation nevertheless left records with the same package origin.
        if (localOrigin in origins) return HealthTotal24(null, emptySet())
        return totalHealth24(kind, raw, origins)
    }
}
