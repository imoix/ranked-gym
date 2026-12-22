package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class OnboardingOptionsTest {
    @Test fun fixedPplNeedsThreeDaysAndReplaysCalendarHistory() {
        assertNull(pplWeek14(setOf(1, 3)))
        assertNull(pplWeek14(setOf(0, 3, 5)))
        assertEquals(linkedMapOf(1 to "Push", 3 to "Pull", 6 to "Legs"), pplWeek14(setOf(6,1,3)))
        val today = LocalDate.of(2026,12,21)
        val prior = GymCalendar(mapOf(today.minusDays(14) to mapOf(1 to "Old")))
        val revised = prior.revise(today.plusDays(1), pplWeek14(setOf(1,3,6))!!)
        assertEquals("Old", revised.at(today)?.title)
        assertEquals("Pull", revised.at(today.plusDays(2))?.title)
        assertEquals("Legs", revised.at(today.plusDays(5))?.title)
    }

    @Test fun homeTemplateFiltersCloselyAndNeverCreatesSetFacts() {
        val initial = onboardingPpl14(ExerciseBook(), "home", setOf("W"), emptyMap())
        assertEquals(split, initial.map { it.title })
        assertTrue(initial.flatMap { it.items }.all { it.kg == null })
        val pull = initial.first { it.title == "Pull" }
        assertTrue(pull.items.none { ExerciseBook().find(it.name)?.id in pullUpMoves14 })
        val pu = onboardingPpl14(ExerciseBook(), "home", setOf("W","PU"), mapOf("rg018" to "preferred"))
        assertEquals("rg018", ExerciseBook().find(pu.first { it.title == "Pull" }.items.first().name)?.id)
        val exclude = onboardingPpl14(ExerciseBook(hidden = setOf("rg003")), "home", setOf("W"), mapOf("rg076" to "avoid"))
        assertTrue(exclude.flatMap { it.items }.none { ExerciseBook().find(it.name)?.id in setOf("rg003","rg076") })
        assertTrue(onboardingPpl14(ExerciseBook(),"home",emptySet(),emptyMap()).isEmpty())
    }

    @Test fun numericFieldsDifferentiateBlankFromInvalid() {
        assertEquals(0, dailyTarget14(""))
        assertEquals(50000, dailyTarget14("50000"))
        assertNull(dailyTarget14("50001"))
        assertNull(dailyTarget14("40,5"))
        assertEquals(1, glassVolume14("1"))
        assertNull(glassVolume14(""))
        assertNull(glassVolume14("2001"))
    }
}
