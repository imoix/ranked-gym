package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class NotesImport16Test {
    private val today=LocalDate.parse("2026-12-21")

    @Test fun explicitUnitsAndLegacyKgAreSeparatelyVisibleInPreview() {
        val raw="""
            Date: 2026-12-20
            Bench press
            60 x 7
            125 lb × 4
            Pull ups BW x 5
            Планка удержание 30 сек
            Bike distance 1.5 km
        """.trimIndent()
        val preview=parseNotesImport16(raw,today)
        assertEquals(today.minusDays(1),preview.date)
        assertFalse(preview.dateConflict)
        assertTrue(preview.issues.isEmpty())
        assertEquals(5,preview.sets.size)
        assertTrue(preview.sets[0].assumedKg)
        assertEquals(MassUnit15.KG,preview.sets[0].load.massUnit)
        assertFalse(preview.sets[1].assumedKg)
        assertEquals(MassUnit15.LB,preview.sets[1].load.massUnit)
        assertEquals(LoadKind15.BODYWEIGHT,preview.sets[2].load.kind)
        assertEquals(30,preview.sets[3].load.seconds)
        assertEquals(1500.0,preview.sets[4].load.distanceMetres()!!,0.0)
    }

    @Test fun conflictingDatesAndMalformedRowsCannotMasqueradeAsWeights() {
        val bad=parseNotesImport16("Date: 2026-12-22\n2026-12-20\n2026-12-19\n40 x 8\nBench press\n25 oz x 4\n20 x 0",today)
        assertTrue(bad.dateConflict)
        assertTrue(bad.sets.isEmpty())
        assertEquals(listOf(1,3,4,6,7),bad.issues.map { it.line })
        assertEquals(NotesIssueReason16.INVALID_DATE,bad.issues.first().reason)
        assertEquals(NotesIssueReason16.MULTIPLE_DATES,bad.issues[1].reason)
    }
}
