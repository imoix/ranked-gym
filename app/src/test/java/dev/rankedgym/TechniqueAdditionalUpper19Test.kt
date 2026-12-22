package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueAdditionalUpper19Test {
    @Test fun draftsMatchOnlyUntouchedExactVariantsAndHaveCompleteRuEn() {
        val expected=setOf(151,152,155,156,158,159,160,163,164,165,166,167,169,170,172,173,174,178,180,181,183,185,187,188,190,193,194,196,198,199)
            .map { "rg$it" }.toSet()
        assertEquals(expected,upperTechniqueText19.keys)
        assertTrue(upperTechniqueText19.keys.intersect(techniqueTexts19.keys).isEmpty())
        for((id, text) in upperTechniqueText19) {
            assertEquals(id,text.movementId)
            assertEquals(byCode.getValue(id).equipment,text.equipment)
            assertNotEquals(id,text.alternativeId)
            assertTrue(byCode.containsKey(text.alternativeId))
            assertTrue(text.source.url.startsWith("https://"))
            assertEquals("2026-12-21",text.sourceCheckedOn)
            assertEquals(TechniqueReview19.NOT_REVIEWED,text.review)
            val fields=listOf(text.setup,text.position,text.movement,text.breathing,text.range,text.mistakes,text.limits)
            assertTrue(id,fields.all { it.ru.isNotBlank() && it.en.isNotBlank() && it.ru!=it.en })
        }
        assertTrue(upperTechniqueText19.getValue("rg159").setup.en.contains("low cable"))
        assertNull(upperTechniqueText19["rg200"])
    }

    @Test fun equipmentVariantCuesAreNotInterchangeable() {
        assertTrue(upperTechniqueText19.getValue("rg151").position.en.startsWith("Kneel"))
        assertTrue(upperTechniqueText19.getValue("rg152").setup.en.contains("chest lever"))
        assertTrue(upperTechniqueText19.getValue("rg174").movement.en.contains("without stepping"))
        assertTrue(upperTechniqueText19.getValue("rg178").movement.en.startsWith("Step back"))
        assertTrue(upperTechniqueText19.getValue("rg194").setup.en.contains("supporting foot"))
        assertTrue(upperTechniqueText19.getValue("rg187").setup.en.contains("No dumbbells"))
    }
}
