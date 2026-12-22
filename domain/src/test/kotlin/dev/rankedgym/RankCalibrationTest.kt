package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

/** A13.07. Pinned *observed* alpha12 RP, not an implementation of alpha12 in the candidate. */
class RankCalibrationTest {
    private val old: Map<String, List<Int?>> = mapOf(
        "novice" to listOf(null, 449, 519, 703, 563),
        "experienced" to listOf(684, 1177, 1199, 1247),
        "absence" to listOf(851, 667, 589, 588, 503, 501, 406, 403, 316, 312),
        "return" to listOf(851, 403, 486, 591),
        "replacement" to listOf(484, 650, 688, 854, 838),
    )

    private fun flag(a: Int?, b: Int?): String = when {
        a == null && b == null -> "unrated"
        a == null -> "first"
        b == null -> "lost-rating"
        kotlin.math.abs(b - a) >= 100 && a / 300 != b / 300 -> "100+;rank"
        kotlin.math.abs(b - a) >= 100 -> "100+"
        a / 300 != b / 300 -> "rank"
        else -> "-"
    }

    @Test fun compareWithFrozenAlpha12() {
        val cases = RankCalibrationFixtures.histories
        assertEquals(old.keys, cases.map { it.id }.toSet())
        assertEquals(28, cases.sumOf { it.checkDays.size })
        for (h in cases) {
            val inputs = h.samples.map { it.legacy().copy(eventId = it.factId, sessionId = "s/${it.day}") }
            assertEquals(inputs.size, h.samples.map { it.factId }.toSet().size)
            val dates = h.checkDays.map { RankCalibrationFixtures.start.plusDays(it.toLong()) }
            // This API exists in the new version only: a legacy-only run cannot report alpha13.
            val byDate = Ranks.history(inputs, dates)
            val oldPoints = old.getValue(h.id)
            assertEquals(oldPoints.size, dates.size)
            var previous: Int? = null
            for ((i, date) in dates.withIndex()) {
                val snapshot = byDate.getValue(date)
                val prefix = inputs.filter { !it.date.isAfter(date) }
                val grade = snapshot.groups[Muscle.CHEST]
                val rp = grade?.rp
                val key = h.id + "/" + date
                val previousVersion = oldPoints[i]
                assertEquals("full rebuild $key", Ranks.calculate(inputs, date), snapshot)
                assertEquals("future facts changed $key", Ranks.calculate(prefix, date), snapshot)
                assertEquals("duplicate replay $key", Ranks.calculate(prefix + prefix, date), snapshot)
                assertEquals("unrated is not zero $key", prefix.isEmpty(), rp == null)
                assertTrue("range $key", rp == null || rp in 0..2099)
                assertEquals("single rated muscle $key", rp, snapshot.body)
                assertNull("unstimulated $key", snapshot.groups[Muscle.NECK])
                val delta = if (previousVersion != null && rp != null) rp - previousVersion else null
                val trend = if (i > 0 && previous != null && rp != null) rp - previous else null
                println("A13.07|${h.id}|${h.checkDays[i]}|$previousVersion|$rp|$delta|" +
                    "${flag(previousVersion, rp)}|$trend|${if (i == 0) "-" else flag(previous, rp)}|" +
                    "${grade?.strength}|${grade?.volume}|${grade?.consistency}|${grade?.progress}")
                previous = rp
            }
        }
    }

    @Test fun recoveryIsNotAnIdlePenalty() {
        // One stimulus, no closed week, change in score inputs or inactivity penalty overnight.
        val first = RankCalibrationFixtures.histories.first().samples.filter { it.day == 0 }.map { it.legacy() }
        val date = RankCalibrationFixtures.start
        val then = Ranks.calculate(first, date).groups.getValue(Muscle.CHEST)
        val next = Ranks.calculate(first, date.plusDays(1)).groups.getValue(Muscle.CHEST)
        assertEquals(then.rp, next.rp)
        assertTrue("two working sets recover overnight without an RP award", next.recovery > then.recovery)
        val withContext = Ranks.calculate(first, date, RankPolicy13(recoveryByDate = mapOf(
            date to RecoveryContext13(trainingMonths = 3, sleepMinutes = 360, selfRating = 40)
        ))).groups.getValue(Muscle.CHEST)
        assertEquals("recovery observations do not change RP", then.rp, withContext.rp)
    }
}