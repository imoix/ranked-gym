package dev.rankedgym

import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.WeightRecord
import android.health.connect.datatypes.units.Mass
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

/** Native object mapping only. Does not grant permissions, start Android settings, or read/write
 * the system Health Connect datastore. */
class NativeHealthMapping24AndroidTest {
    private val origin = "example.synthetic.watch"
    private val id = "b8ad9b4d-709e-4822-82be-38c3d0928c86"
    private val start = Instant.parse("2026-10-24T22:30:00Z")
    private val end = Instant.parse("2026-10-25T05:30:00Z")
    private val modified = end.plusSeconds(120)
    private fun metadata() = Metadata.Builder().setId(id)
        .setDataOrigin(DataOrigin.Builder().setPackageName(origin).build())
        .setLastModifiedTime(modified)
        .build()

    @Test fun sessionPreservesBothOffsetsAndStagesWithoutPrivateTitleOrNotes() {
        val record = SleepSessionRecord.Builder(metadata(), start, end)
            .setStartZoneOffset(ZoneOffset.ofHours(2)).setEndZoneOffset(ZoneOffset.ofHours(1))
            .setStages(listOf(SleepSessionRecord.Stage(start, start.plusSeconds(60), SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING)))
            .setTitle("synthetic private title").setNotes("synthetic private note").build()
        val result = requireNotNull(recordToHealthFact24(record, HealthKind24.SLEEP, "dev.rankedgym"))
        assertEquals(id, result.id)
        assertEquals(origin, result.origin)
        assertEquals(modified, result.modified)
        assertEquals(ZoneOffset.ofHours(2), result.startOffset)
        assertEquals(ZoneOffset.ofHours(1), result.endOffset)
        assertEquals(420.0, result.value!!, 0.0)
        assertEquals(1, result.stages.size)
        assertFalse(result.toString().contains("synthetic private"))
        assertNull(recordToHealthFact24(record, HealthKind24.SLEEP, origin))
    }

    @Test fun kilogramsAndHeartSamplesDoNotInventAValue() {
        val weight = WeightRecord.Builder(metadata(), start, Mass.fromGrams(68_400.0))
            .setZoneOffset(ZoneOffset.UTC).build()
        val weightFact = requireNotNull(recordToHealthFact24(weight, HealthKind24.WEIGHT, "dev.rankedgym"))
        assertEquals(68.4, weightFact.value!!, 0.0)
        assertNull(weightFact.end)
        val beat = HeartRateRecord.Builder(metadata(), start, start.plusSeconds(120), listOf(
            HeartRateRecord.HeartRateSample(81L, start.plusSeconds(5)),
            HeartRateRecord.HeartRateSample(84L, start.plusSeconds(15)),
        )).build()
        val heart = requireNotNull(recordToHealthFact24(beat, HealthKind24.HEART_RATE, "dev.rankedgym"))
        assertNull(heart.value)
        assertEquals(listOf(81.0, 84.0), heart.samples.map(HealthSample24::value))
        assertEquals(HealthFailure24.INVALID, assertThrows(HealthProviderException24::class.java) {
            recordToHealthFact24(beat, HealthKind24.WEIGHT, "dev.rankedgym")
        }.failure)
    }
}
