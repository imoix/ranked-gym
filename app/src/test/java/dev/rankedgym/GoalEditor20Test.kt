package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GoalEditor20Test {
    @Test fun blankDiffersFromExplicitZeroAndBothDecimalMarksAreAccepted() {
        val r = requireNotNull(parseManualGoal20("", "0", "1,25", "2.5"))
        assertNull(r.energyKcal)
        assertEquals(0.0, r.proteinG!!, .0)
        assertEquals(1.25, r.fatG!!, .0)
        assertEquals(2.5, r.carbsG!!, .0)
        assertEquals(FoodMacrosSnapshot20(), parseManualGoal20("", " ", "", ""))
        assertNull(parseManualGoal20("-1", "", "", ""))
        assertNull(parseManualGoal20("NaN", "", "", ""))
        assertNull(parseManualGoal20("1e300", "", "", ""))
    }

    @Test fun displaysOnlyRealPriorDailyWeightsAndPreservesTheirOriginalUnit() {
        val today = LocalDate.parse("2026-12-21")
        val first = BodyMeasurement14("a", "WEIGHT", null, "2026-12-19", 135.0, "LB",
            "MANUAL", "MANUAL", 1, 100)
        val laterSameDay = first.copy(id = "b", recordedAtMs = 200L)
        val current = first.copy(id = "c", day = today.toString(), value = 61.0, unit = "KG")
        val removed = first.copy(id = "d", day = "2026-12-20", deletedAtMs = 301L)
        val future = first.copy(id = "e", day = "2026-12-22")
        val unrelated = first.copy(id = "f", metric = "HEIGHT", value = 170.0, unit = "CM")
        val shown = weightEvidenceForGoal20(listOf(first,laterSameDay,removed,future,current,unrelated), today)
        assertEquals(listOf("c", "b"), shown.entries.map { it.row.id })
        assertEquals(listOf("KG", "LB"), shown.entries.map { it.row.unit })
        assertEquals(135.0, shown.entries.last().row.value, .0)
        assertNull(shown.medianKg)
        assertTrue(weightEvidenceForGoal20(emptyList(), today).entries.isEmpty())
    }

    @Test fun medianUsesLastActualEntryPerDayWithinWindowAndExactPoundConversion() {
        val day = LocalDate.parse("2026-12-21")
        fun row(id:String, ago:Long, mass:Double, unit:String="KG", stamp:Long=100L) =
            BodyMeasurement14(id, "WEIGHT", null, day.minusDays(ago).toString(), mass, unit,
                "MANUAL", "MANUAL", 1, stamp)
        val selected = listOf(
            row("today", 0, 61.0), row("pounds", 7, 135.0, "LB", 200L),
            row("earlier-same-day", 7, 140.0, "LB"), row("other", 21, 63.0),
            row("window-oldest", 41, 65.0), row("outside", 42, 120.0),
            row("future", -1, 120.0), row("deleted", 5, 120.0).copy(deletedAtMs=300L),
            row("invalid-unit", 4, 120.0, "PERCENT"), row("not-measured", 2, 120.0).copy(source="CALCULATED"),
        )
        val found = weightEvidenceForGoal20(selected, day)
        assertEquals(listOf("today", "pounds", "other", "window-oldest"), found.entries.map { it.row.id })
        assertEquals(41L, found.spanDays)
        assertEquals(61.23496995, found.entries[1].kg, 1e-8)
        assertEquals(62.117484975, found.medianKg!!, 1e-8)
        val odd = weightEvidenceForGoal20(selected + row("fifth", 35, 64.0), day)
        assertEquals(63.0, odd.medianKg!!, .0)
    }

    @Test fun measuredModeNeedsFourDistinctDaysAndTwentyOneDaySpanWithoutProfileFallback() {
        val day = LocalDate.parse("2026-12-21")
        fun fixture(days:List<Long>) = days.mapIndexed { i, ago ->
            BodyMeasurement14("x"+i, "WEIGHT", null, day.minusDays(ago).toString(), 64.0+i, "KG",
                "MANUAL", "MANUAL", 1, 100L+i)
        }
        val short = weightEvidenceForGoal20(fixture(listOf(0,7,14,20)),day)
        assertEquals(20L,short.spanDays)
        assertNull(short.medianKg)
        assertNull(weightEvidenceForGoal20(fixture(listOf(0,0,14,21)),day).medianKg)
        val enough = weightEvidenceForGoal20(fixture(listOf(0,7,14,21)),day)
        assertEquals(21L,enough.spanDays)
        assertEquals(65.5,enough.medianKg!!,.0)
        val profile = Profile14(ageYears=35, sex="male", heightCm=177.0, weightKg=70.0)
        fun input(window:GoalWeightWindow20?, age:Int=35, consent:Boolean=true, scope:Boolean=true) =
            inputForGoalMaintenance20(profile.copy(ageYears=age), EerActivity20.LOW_ACTIVE,
                consent, scope, GoalWeightSource20.RECORDED, window)
        assertNull(input(short).weightKg)
        assertEquals(MaintenancePreview20.Unavailable(EerBlock20.MISSING), MaintenanceEer20.preview(input(short)))
        assertEquals(65.5,input(enough).weightKg!!,.0)
        assertTrue(MaintenanceEer20.preview(input(enough)) is MaintenancePreview20.Estimate)
        assertEquals(MaintenancePreview20.Unavailable(EerBlock20.AGE), MaintenanceEer20.preview(input(enough, age=18)))
        assertEquals(MaintenancePreview20.Unavailable(EerBlock20.CONSENT),
            MaintenanceEer20.preview(input(enough, consent=false)))
        assertEquals(MaintenancePreview20.Unavailable(EerBlock20.SCOPE),
            MaintenanceEer20.preview(input(enough, scope=false)))
        val fromProfile = inputForGoalMaintenance20(profile,EerActivity20.LOW_ACTIVE,true,true,
            GoalWeightSource20.PROFILE,enough)
        assertEquals(70.0,fromProfile.weightKg!!,.0)
        assertNotEquals(MaintenanceEer20.preview(fromProfile),MaintenanceEer20.preview(input(enough)))
    }

    @Test fun versionedManualGoalsDoNotReplaceEarlierDaysOrMacros() {
        val prior = requireNotNull(parseManualGoal20("1900", "80", "", ""))
        val changed = prior.copy(energyKcal = 2010.0)
        val all = listOf(
            ManualFoodGoal20(day = "2026-12-01", macros = prior, version = 1),
            ManualFoodGoal20(day = "2026-12-20", macros = changed, version = 2),
        )
        assertEquals(prior, foodGoalForDay20(all, "2026-12-19")?.macros)
        assertEquals(changed, foodGoalForDay20(all, "2026-12-21")?.macros)
        assertEquals(prior.proteinG, changed.proteinG)
    }
}
