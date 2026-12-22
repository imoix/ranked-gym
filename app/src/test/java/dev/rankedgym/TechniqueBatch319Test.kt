package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class TechniqueBatch319Test {
    @Test fun extendsOnlyUncoveredLowerCatalogueWithoutChangingAcceptedSnapshots() {
        val old = techniqueTexts19.keys + additionalTechniqueTexts19.keys
        assertEquals(100, old.size)
        assertEquals(66, thirdTechniqueTexts19.size)
        assertTrue(old.intersect(thirdTechniqueTexts19.keys).isEmpty())
        assertTrue(thirdTechniqueTexts19.values.all { row ->
            val move = byCode.getValue(row.movementId)
            row.movementId.removePrefix("rg").toInt() in 1..150 &&
                move.equipment == row.equipment && byCode.containsKey(row.alternativeId) &&
                row.review == TechniqueReview19.NOT_REVIEWED && row.source.url.startsWith("https://") &&
                listOf(row.setup, row.position, row.movement, row.breathing, row.range, row.mistakes, row.limits)
                    .all { it.ru.isNotBlank() && it.en.isNotBlank() && it.ru != it.en }
        })
        assertEquals(66, thirdTechniqueTexts19.values.map { it.movement }.distinct().size)
    }

    @Test fun exactVariantsHaveCorrectDirectionsAndUnavailableRemainsUnavailable() {
        val cable = byCode.getValue("rg052")
        assertTrue(requireNotNull(cable.fullTechniqueText19()).movement.en.contains("diagonally up"))
        assertNull(cable.copy(equipment = "R").fullTechniqueText19())
        assertNull(cable.copy(muscle = Muscle.TRICEPS).fullTechniqueText19())
        assertTrue(requireNotNull(byCode.getValue("rg132").fullTechniqueText19()).setup.en.contains("wide handle"))
        assertTrue(requireNotNull(byCode.getValue("rg111").fullTechniqueText19()).breathing.en.contains("hanging"))
        assertEquals(setOf("rg028", "rg034", "rg039"),
            catalogue.filter { it.id.removePrefix("rg").toInt() <= 150 && it.fullTechniqueText19() == null }
                .map { it.id }.toSet())
    }

    @Test fun totalMatrixDoesNotAdvertiseUnconfirmedClipsOrApproval() {
        val coverage = fullTechniqueCoverage19(setOf("rg014", "rg015"))
        assertEquals(200, coverage.map { it.id }.distinct().size)
        assertEquals(166, coverage.count { it.textStatus == TechniqueTextStatus19.DRAFT })
        assertEquals(setOf("rg014", "rg015"), coverage.filter { it.clipAvailable }.map { it.id }.toSet())
        assertTrue(coverage.none { it.instructorReviewed })
        assertTrue(fullTechniqueCoverage19().none { it.clipAvailable })
    }
}
