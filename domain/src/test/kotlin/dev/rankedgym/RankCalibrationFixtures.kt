package dev.rankedgym

import java.time.LocalDate

/** Test-only synthetic facts, never packaged in the app or written to a diary/Room. */
internal object RankCalibrationFixtures {
    val start: LocalDate = LocalDate.of(2025, 1, 1)

    data class Sample(
        val day: Int, val setNo: Int, val movement: String, val kg: Double,
        val reps: Int, val rir: Int?, val manualKg: Double? = null,
    ) {
        val date: LocalDate get() = start.plusDays(day.toLong())
        val factId: String get() = "$day/$movement/$setNo"
        fun legacy() = Work(movement, date, kg, reps, rir, mapOf(Muscle.CHEST to 1.0), manualKg)
    }

    data class History(val id: String, val samples: List<Sample>, val checkDays: List<Int>)
    // Every case is an independent diary; set count, not duplicated IDs, supplies work volume.
    private fun sets(d: Int, ex: String, kg: Double, n: Int, reps: Int, rir: Int?, target: Double? = null) =
        List(n) { Sample(d, it + 1, ex, kg, reps, rir, target) }

    private val novice = sets(0, "bench", 25.0, 2, 8, null) +
        sets(4, "bench", 25.0, 2, 8, 3) + sets(8, "bench", 27.5, 2, 8, 2)
    private val experienced = (0..8).flatMap { week ->
        val day = week * 7
        sets(day, "bench", 80.0 + 2 * week, 3, 5, 2, 140.0) +
            sets(day + 2, "incline", 55.0 + week, 2, 8, 2, 100.0) +
            sets(day + 4, "fly", 20.0 + week, 2, 12, 3, 48.0)
    }
    private val beforeBreak = listOf(0, 7, 14, 21).flatMap {
        sets(it, "bench", 60.0 + it / 7 * 2.5, 3, 8, 2)
    }
    val histories = listOf(
        History("novice", novice, listOf(-1, 0, 4, 8, 15)),
        History("experienced", experienced, listOf(0, 28, 56, 60)),
        // Last load day 21. Observe matching idle boundaries 7,14,15,21,22,30,31,60,61.
        History("absence", beforeBreak, listOf(21, 28, 35, 36, 42, 43, 51, 52, 81, 82)),
        History("return", beforeBreak + sets(53, "bench", 60.0, 2, 8, 3) +
                sets(57, "bench", 65.0, 3, 8, 2), listOf(21, 52, 53, 57)),
        // Deliberately different movement ID and scale: loads must not carry between exercises.
        History("replacement", sets(0, "bench", 60.0, 3, 8, 2) +
                sets(7, "bench", 65.0, 3, 8, 2) + sets(14, "fly", 15.0, 3, 12, 2) +
                sets(21, "fly", 17.5, 3, 12, 2) + sets(36, "fly", 20.0, 3, 12, 2),
            listOf(0, 7, 14, 21, 36)),
    )
}

/** To remeasure the old version, copy just this file into the pinned alpha12 worktree. */
class RankCalibrationFixtureReplayTest {
    @org.junit.Test fun recordCalculatorOnSyntheticFacts() {
        for (h in RankCalibrationFixtures.histories) {
            val inputs = h.samples.map { it.legacy() }
            for (day in h.checkDays) {
                val scores = Ranks.calculate(inputs, RankCalibrationFixtures.start.plusDays(day.toLong()))
                val rp = scores.groups[Muscle.CHEST]?.rp
                org.junit.Assert.assertEquals(rp, scores.body)
                println("A13.07-replay|${h.id}|$day|$rp|${scores.body}")
            }
        }
    }
}