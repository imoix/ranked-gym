package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class CatalogVersion15Test {
    @Test fun allBuiltInCodesAreStableAndAliasesDoNotCreateSecondCards() {
        val book = ExerciseBook()
        assertEquals((1..200).map { "rg" + it.toString().padStart(3, '0') }, book.all.map { it.id })
        assertTrue(book.all.all { it.name.isNotBlank() && it.en.isNotBlank() && it.equipment in movementEquipment15 })
        assertEquals("rg001", book.find("Жим лежа")?.id)
        assertEquals("rg001", book.find("Flat barbell bench")?.id)
        assertEquals("rg018", book.find("Pull up")?.id)
        assertEquals("rg019", book.find("Lat pull down")?.id)
        assertEquals("rg021", book.find("Seated cable row")?.id)
        assertEquals(1, book.all.count { book.matches(it, "Flat barbell bench") })
    }

    @Test fun versionRenameRevertAndExcludePreserveOriginalAndPlanIdentity() {
        val old = ExerciseBook()
        val first = old.revision("rg001", 0)!!
        val savedPlan = planJson(parsePlan(samplePlan, old))
        val next = old.writeRevision(first.copy(name = "Мой жим", en = "My press",
            factors = first.factors + (Muscle.TRICEPS to .3)))
        assertEquals(1, next.revision("rg001")!!.number)
        assertEquals(.6, next.revision("rg001", 0)!!.impact().groups.getValue(Muscle.TRICEPS), 0.0)
        assertEquals(.3, next.revision("rg001", 1)!!.impact().groups.getValue(Muscle.TRICEPS), 0.0)
        assertEquals("rg001", next.find("Bench press")!!.id)
        val parsed = parsePlan(savedPlan, next).single().items.single()
        assertEquals("rg001", parsed.movementId)
        assertEquals("Мой жим", parsed.name)
        assertEquals("Мой жим", parsePlan(samplePlan, next).single().items.single().name)
        val hidden = next.copy(hidden = setOf("rg001"))
        assertFalse(hidden.visible().any { it.id == "rg001" })
        assertEquals("Мой жим", hidden.revision("rg001", 1)!!.name)
        val reverted = decodeBook(hidden.useRevision("rg001", 0).encode())
        assertEquals(first, reverted.revision("rg001"))
        assertEquals("Мой жим", reverted.revision("rg001", 1)!!.name)
        assertEquals("rg001", reverted.find("Мой жим")?.id)
    }

    @Test fun replacementsRespectFiltersAndDoNotReuseAnotherExercisesWeights() {
        val original = ExerciseBook()
        val source = original.resolve("rg001")!!
        val book = original.copy(hidden = setOf("rg002"), restricted = setOf("rg003"))
        val result = alternatives15(book, source, setOf("rg004"), "", true, emptySet(), mapOf("rg005" to "avoid"))
        assertTrue(result.none { it.id in setOf("rg001", "rg002", "rg003", "rg004", "rg005") })
        assertTrue(result.all { it.gear == "W" && it.muscle == source.muscle })
        val target = Target(source.name, 1, 8, 40.0, listOf(SetGoal(5, 20.0, true), SetGoal(8, 40.0)), source.id)
        val renamed = target.replaceWith("Другой ярлык", source.id)
        assertEquals(40.0, renamed.kg!!, 0.0)
        val substitution = target.replaceWith("Другое упражнение", "rg007")
        assertNull(substitution.kg)
        assertTrue(substitution.steps.all { it.kg == null })
        val option = alternatives15(original, source, emptySet(), "", false, emptySet(), emptyMap()).first()
        val saved = decodeBook(original.swap("demo-session", source.id, option.id, "same group").encode())
        assertEquals("same group", saved.replacements.single().reason)
        assertEquals(option.id, saved.forDay("demo-session", source).id)
    }
}
