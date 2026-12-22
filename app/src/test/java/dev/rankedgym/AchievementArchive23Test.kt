package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AchievementArchive23Test {
    private val stamp = 1_800_000_000_000L
    private val high = AchievementStats23(AchievementMetric23.entries.associateWith { 10_000 })
    private val one = AchievementStats23(mapOf(AchievementMetric23.WORKOUTS to 1))

    @Test fun bootstrapIsSilentAndPostBootstrapAwardsSurviveCodecRestartWithoutDuplication() {
        val legacy = AchievementArchive23().reconcile(high, stamp)
        assertEquals(112, legacy.unlocked.size)
        assertTrue(legacy.pending.isEmpty())
        val empty = AchievementArchive23().reconcile(AchievementStats23(), stamp)
        val awarded = empty.reconcile(one, stamp + 1)
        val restart = AchievementStateRow23.from(awarded).archive()
        assertEquals(awarded, restart)
        assertEquals(restart, restart.reconcile(one, stamp + 2))
        assertEquals(restart, restart.reconcile(AchievementStats23(), stamp + 3))
        assertEquals(restart, restart.reconcile(one, stamp + 4))
        val popped = restart.withAcknowledged(restart.pending.single().eventKey)
        assertTrue(AchievementStateRow23.from(popped).archive().pending.isEmpty())
        assertEquals(popped, popped.reconcile(one, stamp + 5))
        assertEquals(restart, restart.withAcknowledged("unlock:invalid:${stamp + 1}"))
    }

    @Test fun allEarnedEventsAreDurableAndQueuedInStableOrder() {
        val snapshot = AchievementArchive23(initialized = true).reconcile(high, stamp)
        assertEquals(Achievements23.catalogue.map { it.id }, snapshot.pending.map { it.id })
        val popped = snapshot.withAcknowledged(snapshot.pending.first().eventKey)
        assertEquals(snapshot.pending.drop(1), AchievementStateRow23.from(popped).archive().pending)
        assertEquals(snapshot.pending.size, popped.unlocked.size)
        assertTrue(AchievementArchive23(initialized = true).reconcile(high, stamp, announce = false).pending.isEmpty())
    }

    @Test fun favoritesAreOrderedCappedAndRequirePreviouslyEarnedCosmetics() {
        val earned = AchievementArchive23().reconcile(high, stamp)
        val ids = earned.unlocked.take(4).map { it.id }
        val cosmetic = Achievements23.definition(ids[1])!!.cosmetic.id
        val chosen = earned.withFavorites(ids.take(3).reversed()).withCosmetic(cosmetic)
        assertEquals(chosen, AchievementStateRow23.from(chosen).archive())
        assertThrows(IllegalArgumentException::class.java) { earned.withFavorites(ids) }
        assertThrows(IllegalArgumentException::class.java) { earned.withFavorites(listOf(ids[0], ids[0])) }
        assertThrows(IllegalArgumentException::class.java) { AchievementArchive23(initialized = true).withFavorites(listOf(ids[0])) }
        assertThrows(IllegalArgumentException::class.java) { AchievementArchive23(initialized = true).withCosmetic(cosmetic) }
        assertNull(chosen.withCosmetic(null).cosmeticId)
    }

    @Test fun malformedArchivesAndUnknownAwardCodesFailBeforeAnyRestore() {
        val good = AchievementArchive23(initialized = true).reconcile(one, stamp)
        val original = good.unlocked.single()
        assertThrows(IllegalArgumentException::class.java) { good.copy(initialized = false).checked() }
        assertThrows(IllegalArgumentException::class.java) { good.copy(unlocked = listOf(original, original)).checked() }
        assertThrows(IllegalArgumentException::class.java) { good.copy(unlocked = listOf(original.copy(id = "spoof"))).checked() }
        assertThrows(IllegalArgumentException::class.java) { good.copy(unlocked = listOf(original.copy(unlockedAtMs = -1))).checked() }
        assertThrows(IllegalArgumentException::class.java) { AchievementStateRow23(1, "{}").archive() }
        assertThrows(IllegalArgumentException::class.java) { AchievementStateRow23(0, " ".repeat(64_001)).archive() }
    }

    @Test fun foodDaysDecodeActiveMealsAndExcludeUndoTombstones() {
        fun row(id: String, date: String, deleted: Long? = null) = FoodMealRow20.from(
            Meal20(id = id, day = date, category = "test", portions = listOf(
                MealPortionSnapshot20(id = "portion-$id", name = "synthetic", source = "MANUAL"),
            ), createdAtMs = stamp, deletedAtMs = deleted),
        )
        assertEquals(setOf("2026-12-01"), activeAchievementMealDays23(listOf(
            row("a", "2026-12-01"), row("b", "2026-12-01"),
            row("c", "2026-12-02", stamp + 10),
        )))
    }

    @Test fun recordedDayUsesCapturedZoneAndLegacyUsesStableUtc() {
        val instant = Instant.parse("2026-12-21T23:32:00Z").toEpochMilli()
        val row = AchievementWorkoutRow23("w", instant, "Europe/Chisinau", fromProgram = false, hasNote = false)
        assertEquals(LocalDate.of(2026, 12, 22), row.fact().day)
        assertEquals(LocalDate.of(2026, 12, 21), row.copy(zoneName = null).fact().day)
        assertEquals(LocalDate.of(2026, 12, 21), row.copy(zoneName = "invalid zone").fact().day)
    }
}
