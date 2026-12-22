package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueExpansion19Test {
    @Test fun additiveBatchPreservesBaselineAndAllEquipmentMatchesCatalogue() {
        assertEquals(59, techniqueTexts19.size)
        assertEquals(41, additionalTechniqueTexts19.size)
        assertTrue(techniqueTexts19.keys.intersect(additionalTechniqueTexts19.keys).isEmpty())
        val all = completeTechniqueCoverage19()
        assertEquals(200, all.map { it.id }.distinct().size)
        assertEquals(100, all.count { it.textStatus == TechniqueTextStatus19.DRAFT })
        assertTrue(all.none { it.instructorReviewed || it.clipAvailable })
        assertTrue(additionalTechniqueTexts19.values.all { row ->
            val move = byCode.getValue(row.movementId)
            move.equipment == row.equipment && byCode.containsKey(row.alternativeId) &&
                row.review == TechniqueReview19.NOT_REVIEWED && row.source.url.startsWith("https://") &&
                listOf(row.setup,row.position,row.movement,row.breathing,row.range,row.mistakes,row.limits)
                    .all { it.ru.isNotBlank() && it.en.isNotBlank() }
        })
        assertEquals(41, additionalTechniqueTexts19.values.map { it.movement }.distinct().size)
    }

    @Test fun exactVariantLookupDoesNotReplaceAlteredOrUnknownCard() {
        val calf = byCode.getValue("rg037")
        assertEquals("rg037", calf.completeTechniqueText19()?.movementId)
        assertNull(calf.copy(equipment = "W").completeTechniqueText19())
        assertNull(calf.copy(muscle = Muscle.GLUTES).completeTechniqueText19())
        assertNull(byCode.getValue("rg039").completeTechniqueText19())
    }

    @Test fun adapterMayPlayOnlyExactAuthoredClips() {
        val ids = catalogue.filter { it.equipment == "D" }.mapNotNull { it.authoredClip19()?.movementId }
        assertEquals(listOf("rg014","rg015"), ids)
        val curl = byCode.getValue("rg014")
        val clip = requireNotNull(curl.authoredClip19())
        assertTrue(clip.playerSpec19().supports(curl))
        assertEquals(4100L, clip.playerSpec19().durationMillis)
        assertNull(curl.copy(equipment = "B").authoredClip19())
        assertNull(curl.copy(muscle = Muscle.BRACHIALIS).authoredClip19())
    }
}
