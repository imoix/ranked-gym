package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Beta03IndependentAuditTest {
    private val monday = LocalDate.parse("2024-01-01")
    private val chest = mapOf(Muscle.CHEST to 1.0)

    @Test fun independentFirstWorkoutRankAndPiecewiseIdleFixtures() {
        val sample = Work("fixture", monday, 60.0, 8, 2, chest, equipment = "B",
            eventId = "w1", sessionId = "s1", bodyMassKg = 68.0)
        val rank = Ranks.calculate(listOf(sample), monday).groups.getValue(Muscle.CHEST)
        // 60 × (1 + 8/30) = 76; first observation relative baseline 2.5 × 76.
        // 0.50 × 600 + 0.20 × 175 + 0.15 × 525 = 413.75; cap 899 is not reached.
        assertEquals(76.0, rank.contributors.single().estimatedMaxKg!!, 1e-12)
        assertEquals(600, rank.strength)
        assertEquals(175, rank.volume)
        assertEquals(525, rank.consistency)
        assertEquals(0, rank.progress)
        assertEquals(899, rank.ceiling)
        assertEquals(414, rank.rp)
        assertEquals(listOf(0, 1, 7, 9, 25, 28, 115, 119),
            listOf(14, 15, 21, 22, 30, 31, 60, 61).map(Metrics::penalty))
    }

    @Test fun syntheticYearReplayMatchesIndependentSeasonTotalsAndIsOrderIndependent() {
        val work = mutableListOf<Work>()
        val sessions = mutableListOf<XpSessionFact23>()
        val rows = mutableListOf<XpSetFact23>()
        val workouts = mutableListOf<SeriesWorkout23>()
        val rules = mutableMapOf<LocalDate, SeriesRule23>()
        val freezes = setOf(20, 21).mapTo(hashSetOf()) { monday.plusWeeks(it.toLong()) }
        var expectedXp = 0L
        var expectedWorkouts = 0
        for (week in 0 until 52) {
            val start = monday.plusWeeks(week.toLong())
            val target = 2 + week % 3
            rules[start] = SeriesRule23(null, null, target)
            if (week in 20..23) continue
            val count = listOf(1, 5, 23)[week % 3]
            // Independent XP fixture: one 50-point workout and 1/5/20 × 5 points.
            expectedXp += target * listOf(55L, 75L, 150L)[week % 3]
            expectedWorkouts += target
            for (slot in 0 until target) {
                val day = start.plusDays(slot.toLong())
                val id = "wk" + week + "-" + slot
                val time = day.toEpochDay() * 86_400_000L
                work += Work("fixture", day, 40.0 + week, 8, 2, chest,
                    eventId = id, sessionId = id, recordedAtMs = time, equipment = if (week < 26) "B" else "D",
                    bodyMassKg = 60.0 + week / 4.0)
                workouts += SeriesWorkout23(id, day)
                sessions += XpSessionFact23(id, time, time + 2000)
                rows += XpSetFact23(id + "-warmup", id, time, true)
                repeat(count) { n -> rows += XpSetFact23(id + "-" + n, id, time + n + 1, false) }
            }
        }
        val last = monday.plusWeeks(51).plusDays(6)
        val summary = Series23.replay(rules, workouts + workouts.first(), freezes, last)
        assertEquals(20, summary.weeks.take(20).count { it.status == SeriesStatus23.COMPLETE })
        assertEquals(listOf(SeriesStatus23.FROZEN, SeriesStatus23.FROZEN, SeriesStatus23.MISSED, SeriesStatus23.MISSED),
            summary.weeks.subList(20, 24).map { it.status })
        assertEquals(28, summary.streak)
        assertEquals(28, summary.longest)

        val xp = Xp23.replay(sessions, rows)
        assertEquals(expectedXp, xp.totalXp)
        assertEquals(expectedWorkouts, xp.workoutCount)
        assertEquals(xp.awards, Xp23.replay(sessions.reversed() + sessions.first(), rows.reversed() + rows.first()).awards)

        val pauses = listOf(RankPause13(monday.plusWeeks(20), monday.plusWeeks(22).minusDays(1)))
        val policy = RankPolicy13(pauses = pauses, floors = mapOf(Muscle.CHEST to 40), returnCreditPerSession = 15)
        val dates = listOf(monday, monday.plusWeeks(19), monday.plusWeeks(23).plusDays(6), monday.plusWeeks(24), last)
        val history = Ranks.history(work, dates, policy)
        assertEquals(history, Ranks.history(work.reversed() + work.last(), dates.reversed(), policy))
        assertEquals(history, Ranks.history(work, dates, policy))
        for (score in history.values) {
            val g = score.groups.getValue(Muscle.CHEST)
            assertTrue(g.rp in g.effectiveFloor..2099)
            assertTrue(g.effectiveFloor <= g.preDecay)
            assertTrue(g.preDecay + g.returnCredit <= g.ceiling)
            assertTrue(g.peak >= g.rp)
        }
        val gap = dates[2]
        val resumed = dates[3]
        assertTrue(history.getValue(gap).groups.getValue(Muscle.CHEST).daysOff >
            history.getValue(gap).groups.getValue(Muscle.CHEST).effectiveIdle)
        assertEquals(0, history.getValue(resumed).groups.getValue(Muscle.CHEST).effectiveIdle)
    }

    @Test fun independentRecipeYieldKeepsUnknownAndApportionsExactEnergy() {
        val rice = RecipeIngredientFacts21(125.0, FoodNutrients20(250.0, 10.0, 2.5, 45.0))
        val sauce = RecipeIngredientFacts21(75.0, FoodNutrients20(50.0, null, 0.0, 12.0))
        val recipe = calculateRecipe21(listOf(rice, sauce), 160.0, 4)
        assertEquals(200.0, recipe.ingredientGrams, 0.0)
        assertEquals(40.0, recipe.gramsPerServing, 0.0)
        assertEquals(300.0, recipe.batch.energyKcal.exact!!, 0.0)
        assertEquals(187.5, recipe.per100Grams.energyKcal.exact!!, 0.0)
        assertEquals(75.0, recipe.perServing.energyKcal.exact!!, 0.0)
        assertEquals(112.5, recipe.forWeightGrams(60.0).energyKcal.exact!!, 0.0)
        assertEquals(2.5, recipe.perServing.proteinG.known, 0.0)
        assertEquals(1, recipe.perServing.proteinG.unknownIngredients)
        assertNull(recipe.perServing.proteinG.exact)
        assertEquals(0.625, recipe.perServing.fatG.exact!!, 0.0)
    }
}
