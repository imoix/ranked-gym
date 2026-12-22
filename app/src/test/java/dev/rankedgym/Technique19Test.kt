package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class Technique19Test {
    @Test fun everyCatalogueEntryHasAnHonestCoverageStatus() {
        val all = techniqueCoverage19()
        assertEquals(200, all.map { it.id }.distinct().size)
        assertEquals(59, all.count { it.textStatus == TechniqueTextStatus19.DRAFT })
        assertTrue(all.none { it.clipAvailable || it.instructorReviewed })
        assertTrue(all.filter { it.textStatus == TechniqueTextStatus19.UNAVAILABLE }.all { it.source == null })
        assertTrue(techniqueTexts19.values.all {
            byCode.getValue(it.movementId).equipment == it.equipment &&
                byCode.containsKey(it.alternativeId) && it.source.url.startsWith("https://") &&
                listOf(it.setup,it.position,it.movement,it.breathing,it.range,it.mistakes,it.limits)
                    .all { words -> words.ru.isNotBlank() && words.en.isNotBlank() }
        })
    }

    @Test fun noDraftOrClipCrossesAnExplicitlyChangedEquipment() {
        val base = byCode.getValue("rg014")
        val moved = base.copy(equipment = "B")
        assertNotNull(base.techniqueText19())
        assertNull(moved.techniqueText19())
        val valid = TechniqueClipSpec19(base.id, base.equipment, 3000L, listOf(
            TechniqueClipPhase19(TechniqueWords19("Старт","Start"), 0f),
            TechniqueClipPhase19(TechniqueWords19("Верх","Top"), .5f),
        ), "example-fixture")
        assertTrue(valid.supports(base))
        assertFalse(valid.supports(moved))
        assertFalse(valid.copy(durationMillis = -1).valid())
        assertFalse(valid.copy(phases = valid.phases.asReversed()).valid())
    }

    @Test fun pauseSpeedLoopAndEndAreDeterministic() {
        assertEquals(.25f, advanceTechnique19(true, 0f, 500.0, 1000L, .5f, true).fraction, .00001f)
        assertEquals(.25f, advanceTechnique19(false,.25f,1000.0,1000L,1f,true).fraction, .00001f)
        assertEquals(.1f, advanceTechnique19(true,.9f,200.0,1000L,1f,true).fraction, .00001f)
        assertEquals(TechniqueProgress19(1f,false), advanceTechnique19(true,.9f,200.0,1000L,1f,false))
    }
}
