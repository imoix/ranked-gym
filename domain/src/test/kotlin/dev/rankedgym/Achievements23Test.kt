package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Achievements23Test {
    @Test fun catalogueHasStableBilingualIdsSevenTiersAndOnlyCosmeticRewards() {
        val all = Achievements23.catalogue
        assertEquals(112, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.cosmetic.id }.toSet().size)
        assertEquals(all.size, all.map { it.cosmetic.motif to it.cosmetic.rgb }.toSet().size)
        assertEquals(7, all.map { it.rarity }.toSet().size)
        assertEquals("achievement.workouts.i", all.first().id)
        assertEquals("achievement.varied-diary-days.vii", all.last().id)
        all.groupBy { it.metric }.values.forEach { track ->
            assertEquals(AchievementRarity23.entries, track.map { it.rarity })
            assertTrue(track.zipWithNext().all { (a, b) -> b.threshold > a.threshold })
        }
        for (a in all) {
            assertTrue(a.name(true).isNotBlank() && a.details(true).isNotBlank())
            assertTrue(a.name(false).any { it in 'А'..'я' } && a.details(false).any { it in 'А'..'я' })
            assertEquals(a, Achievements23.forCosmetic(a.cosmetic.id))
            val before = AchievementProgress23(a, a.threshold - 1)
            assertFalse(before.complete)
            assertTrue(before.fraction < 1f)
            val completed = AchievementProgress23(a, a.threshold)
            assertTrue(completed.complete)
            assertEquals(1f, completed.fraction, 0f)
        }
    }

    @Test fun everyTierIsReachableFromOrdinaryPersistableFacts() {
        val first = LocalDate.of(2022, 1, 3)
        val workouts = (0 until 220).map {
            AchievementWorkout23("w$it", first.plusWeeks(it.toLong()), true, fromProgram = true, hasNote = true)
        }
        val efforts = workouts.flatMapIndexed { index, session ->
            (0 until 5).map {
                AchievementEffort23("${session.id}-$it", session.id, "m${(index + it) % 35}", "",
                    Muscle.entries[(index + it) % 12].name, structured = it == 0)
            }
        }
        val food = workouts.take(60).mapTo(hashSetOf()) { it.day }
        val water = workouts.take(60).mapTo(hashSetOf()) { it.day.plusDays(1) }
        val body = workouts.take(12).mapTo(hashSetOf()) { it.day }
        val progress = Achievements23.progress(Achievements23.measure(workouts, efforts, food, water, body))
        assertEquals(emptyList<AchievementProgress23>(), progress.filterNot { it.complete })
        assertTrue(Achievements23.progress(AchievementStats23()).none { it.complete })
    }

    @Test fun duplicateUnfinishedWarmupAndDeletedRowsNeverInflateProgress() {
        val day = LocalDate.of(2026, 12, 20)
        val present = AchievementWorkout23("w1", day, true, fromProgram = true, hasNote = true)
        val duplicateDay = AchievementWorkout23("w2", day, true)
        val removed = AchievementWorkout23("w3", day.plusDays(1), true, trashed = true)
        val unfinished = AchievementWorkout23("w4", day.plusDays(1), false)
        val warmupOnly = AchievementWorkout23("w5", day.plusDays(1), true)
        fun effort(id: String, session: String, label: String, warmup: Boolean = false) =
            AchievementEffort23(id, session, null, label, "BACK", warmup)
        val row = effort("set-1", "w1", " Row ")
        val rows = listOf(row, row, effort("s2", "w2", "row"), effort("s3", "w3", "Deadlift"),
            effort("s4", "w4", "Squat"), effort("s5", "w5", "Press", warmup = true))
        val stats = Achievements23.measure(listOf(present, present, duplicateDay, removed, unfinished, warmupOnly),
            rows, foodDays = setOf(day), waterDays = setOf(day, day.plusDays(1)), bodyDays = setOf(day))
        assertEquals(2, stats[AchievementMetric23.WORKOUTS])
        assertEquals(2, stats[AchievementMetric23.SETS])
        assertEquals(1, stats[AchievementMetric23.MOVEMENTS])
        assertEquals(1, stats[AchievementMetric23.TRAINING_DAYS])
        assertEquals(1, stats[AchievementMetric23.TRAINING_WEEKS])
        assertEquals(1, stats[AchievementMetric23.PROGRAM_WORKOUTS])
        assertEquals(1, stats[AchievementMetric23.NOTES])
        assertEquals(0, stats[AchievementMetric23.MIXED_EXERCISE_DAYS])
        assertEquals(1, stats[AchievementMetric23.TRAINING_AND_FOOD])
        assertEquals(1, stats[AchievementMetric23.CROSS_JOURNAL_DAYS])
        assertEquals(2, stats[AchievementMetric23.WATER_DAYS])
    }

    @Test fun conflictingIdentityIsRejectedInsteadOfChoosingAnImportWinner() {
        val row = AchievementWorkout23("w", LocalDate.of(2026, 1, 1), true)
        assertThrows(IllegalArgumentException::class.java) {
            Achievements23.measure(listOf(row, row.copy(trashed = true)), emptyList())
        }
    }
}
