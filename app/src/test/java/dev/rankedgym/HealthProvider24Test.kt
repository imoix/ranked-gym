package dev.rankedgym

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class HealthProvider24Test {
    @Test fun permissionsAreSpecificNoImplicitExerciseReadOrBackground() {
        assertEquals(setOf("android.permission.health.READ_SLEEP"), requestedHealthPermissions24(setOf(HealthKind24.SLEEP)))
        assertEquals(setOf("android.permission.health.WRITE_EXERCISE"), requestedHealthPermissions24(setOf(HealthKind24.EXERCISE)))
        assertEquals(emptySet<String>(), requestedHealthPermissions24(emptySet()))
        val all = requestedHealthPermissions24(HealthKind24.entries.toSet())
        assertEquals(8, all.size)
        assertFalse(all.any { "BACKGROUND" in it || "HISTORY" in it || "ROUTE" in it || it.endsWith("READ_EXERCISE") })
    }

    @Test fun olderApiManagedProfileAndMissingServiceAreDistinct() {
        assertEquals(HealthAvailability24.UNSUPPORTED, healthAvailability24(33, false, true))
        assertEquals(HealthAvailability24.UNSUPPORTED, healthAvailability24(36, true, true))
        assertEquals(HealthAvailability24.MISSING, healthAvailability24(36, false, false))
        for (sdk in 34..36) assertEquals(HealthAvailability24.AVAILABLE, healthAvailability24(sdk, false, true))
    }

    @Test fun partialPermissionDoesNotAuthorizeAnotherTypeAndRevocationBlocksRead() {
        val mode = HealthAvailability24.AVAILABLE
        val sleepOnly = requestedHealthPermissions24(setOf(HealthKind24.SLEEP))
        readGrant24(mode, HealthKind24.SLEEP, sleepOnly)
        assertEquals(HealthFailure24.PERMISSION, assertThrows(HealthProviderException24::class.java) {
            readGrant24(mode, HealthKind24.STEPS, sleepOnly)
        }.failure)
        assertEquals(HealthFailure24.PERMISSION, assertThrows(HealthProviderException24::class.java) {
            readGrant24(mode, HealthKind24.SLEEP, emptySet())
        }.failure)
        assertEquals(HealthFailure24.UNSUPPORTED, assertThrows(HealthProviderException24::class.java) {
            readGrant24(mode, HealthKind24.EXERCISE, requestedHealthPermissions24(HealthKind24.entries.toSet()))
        }.failure)
    }

    @Test fun paginationDoesNotTreatOpaqueLongAsIndexOrNull() {
        assertNull(checkedHealthPageToken24(-1L))
        assertEquals(0L, checkedHealthPageToken24(0L))
        assertEquals(Long.MAX_VALUE, checkedHealthPageToken24(Long.MAX_VALUE))
        assertEquals(Long.MIN_VALUE, checkedHealthPageToken24(Long.MIN_VALUE))
    }

    @Test fun totalsKeepUnknownSeparateFromZeroAndConvertExactSleepMillis() {
        val source = setOf("test.clock.provider")
        val unknown = totalHealth24(HealthKind24.SLEEP, null, source)
        val zero = totalHealth24(HealthKind24.STEPS, 0L, source)
        assertNull(unknown.value)
        assertTrue(unknown.origins.isEmpty())
        assertEquals(0.0, zero.value!!, 0.0)
        assertEquals(source, zero.origins)
        assertEquals(1.5, totalHealth24(HealthKind24.SLEEP, 90_000, source).value!!, 0.0)
        assertEquals(250.0, totalHealth24(HealthKind24.STEPS, 250, source).value!!, 0.0)
    }

    @Test fun sessionDurationUsesInstantsRatherThanLocalClockSubtraction() {
        val evening = Instant.parse("2026-10-24T22:30:00Z")
        val morning = Instant.parse("2026-10-25T05:30:00Z")
        assertEquals(420.0, minutesHealth24(evening, morning), 0.0)
        assertEquals(HealthFailure24.INVALID, assertThrows(HealthProviderException24::class.java) {
            minutesHealth24(morning, evening)
        }.failure)
    }
}
