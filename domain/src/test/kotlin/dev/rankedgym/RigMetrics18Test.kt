package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class RigMetrics18Test {
    @Test fun reportsNearestRankCpuPercentilesAndFirstSubmissionSeparateFromFrameWork() {
        val times = (1L..20L).reversed().map { it * 1_000_000L } + listOf(-2L, 0L)
        assertEquals(RigFrameStats18(20, 10.0, 19.0, 20.0, 5.0),
            RigMetrics18.summarize(times, -3_000_000L, 2_000_000L))
    }
    @Test fun missingAndInvalidSamplesDoNotClaimZeroTimedRuns() {
        assertNull(RigMetrics18.summarize(emptyList()))
        assertEquals(RigFrameStats18(1, 3.0, 3.0, 3.0, null),
            RigMetrics18.summarize(listOf(3_000_000L), 2_000_000L, 1_000_000L))
    }
}
