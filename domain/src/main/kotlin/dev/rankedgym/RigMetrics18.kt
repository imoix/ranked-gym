package dev.rankedgym

/** Local renderer measurements; these values describe sampled CPU work, not GPU time or FPS.
 * The caller should feed a real, monotonic timestamp for the start and first submitted frame.
 * Retain max/max percentile and count separately so an empty sample does not report a false zero. */
data class RigFrameStats18(
    val count: Int,
    val p50Ms: Double,
    val p95Ms: Double,
    val maxMs: Double,
    val firstSubmissionMs: Double?,
)

object RigMetrics18 {
    fun summarize(frameWorkNs: List<Long>, startedNs: Long? = null, firstSubmissionNs: Long? = null): RigFrameStats18? {
        val sorted = frameWorkNs.filter { it > 0 }.sorted()
        if (sorted.isEmpty()) return null
        val n = sorted.size
        fun rank(pct: Int) = ((n.toLong() * pct + 99) / 100).toInt() - 1
        fun ms(nanos: Long) = nanos / 1_000_000.0
        val submission = if (startedNs != null && firstSubmissionNs != null) {
            // System.nanoTime() can be negative. The difference is the relevant quantity.
            (firstSubmissionNs - startedNs).takeIf { it >= 0L }?.let(::ms)
        } else null
        return RigFrameStats18(n, ms(sorted[rank(50)]), ms(sorted[rank(95)]), ms(sorted.last()), submission)
    }
}
