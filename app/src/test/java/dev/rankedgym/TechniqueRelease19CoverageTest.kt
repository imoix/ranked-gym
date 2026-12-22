package dev.rankedgym

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TechniqueRelease19CoverageTest {
    @Test fun publicMatrixMatchesActualAtlasRoutes() {
        val maps = listOf(techniqueTexts19,additionalTechniqueTexts19,thirdTechniqueTexts19,upperTechniqueText19)
        val allDrafts = maps.flatMap { it.values }
        assertEquals(allDrafts.size, allDrafts.map { it.movementId }.distinct().size)
        assertEquals(200, catalogue.map { it.id }.distinct().size)
        assertEquals(allDrafts.size, catalogue.count { it.releaseTechniqueText19()!=null })
        assertEquals(196, allDrafts.size)
        assertEquals(setOf("rg013","rg014","rg015","rg097","rg184"),catalogue.mapNotNull { it.authoredClip19()?.movementId }.toSet())
        assertEquals(setOf("rg028","rg034","rg039","rg200"),catalogue.filter { it.releaseTechniqueText19()==null }.map { it.id }.toSet())
        val lines = mutableListOf("id,muscle,secondary_muscles,equipment,ru,en,text_status,clip_status,instructor_status,editor,source_checked_on,source_url,unavailable_reason")
        fun csv(s: String) = "\"" + s.replace("\"","\"\"") + "\""
        for (m in catalogue) {
            val text = m.releaseTechniqueText19()
            val clip = m.authoredClip19()
            assertNull(m.copy(equipment="QA-altered-equipment").releaseTechniqueText19())
            if (text != null) {
                assertEquals(TechniqueReview19.NOT_REVIEWED,text.review)
                assertEquals(m.id,text.movementId)
                assertEquals(m.equipment,text.equipment)
                assertTrue(text.source.url.startsWith("https://"))
                assertTrue(byCode.containsKey(text.alternativeId))
                assertTrue(listOf(text.setup,text.position,text.movement,text.breathing,text.range,text.mistakes,text.limits)
                    .all { words -> words.ru.isNotBlank() && words.en.isNotBlank() })
            }
            if (clip != null) assertTrue(clip.playerSpec19().supports(m))
            val fields = listOf(m.id,m.muscle.name,m.extra.keys.map { it.name }.sorted().joinToString(";"),
                m.equipment,m.name,m.en,if(text==null) "UNAVAILABLE" else "DRAFT_RU_EN",
                if(clip==null) "UNAVAILABLE" else "DRAFT_3D", "NOT_REVIEWED",
                text?.editedBy.orEmpty(),text?.sourceCheckedOn.orEmpty(),text?.source?.url.orEmpty(),
                if(text!=null) "" else when(m.id) {
                    "rg028" -> "Catalogue RU floor bridge conflicts with EN hip thrust (different setup)."
                    "rg034" -> "Generic leg curl setup unspecified; seated and prone movements have separate IDs."
                    "rg039" -> "A confirmed neck-stretch reference is not the catalogued resistance movement."
                    "rg200" -> "Exact neck-extension setup and support for this entry not independently confirmed."
                    else -> "Exact movement/equipment not verified from a matching source."
                })
            lines += fields.joinToString(",",transform=::csv)
        }
        // This is an auditable build report, never a replacement for the text/asset resolver.
        val target = File("build/reports/technique/technique-coverage-alpha19-release.csv")
        requireNotNull(target.parentFile).mkdirs()
        target.writeText(lines.joinToString("\n",postfix="\n"),Charsets.UTF_8)
    }
}
