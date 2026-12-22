package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class BodyJournal14Test {
    private val today = LocalDate.parse("2026-12-21")
    private fun row(id: String, side: String? = "LEFT", value: Double = 30.0) =
        BodyMeasurement14(id, "ARM", side, today.toString(), value, "CM", "MANUAL", "MANUAL", 1, 100L)

    // SDD A14.06: sides are different observations, changing source/method is visible,
    // and removing/restoring a row changes only its derived series, not raw facts.
    @Test fun sidedCorrectionsTrashAndRestoreAreReflectedInChart() {
        val left = row("left")
        val right = row("right", "RIGHT", 34.0)
        val updated = left.copy(day = today.minusDays(3).toString(), value = 32.0)
        val history = listOf(updated, right)
        assertEquals(listOf(32.0), bodySeries14(history, BodyKind14.ARM, BodySide14.LEFT, null, today)
            .single().points.map { it.canonical })
        assertEquals(listOf(34.0), bodySeries14(history, BodyKind14.ARM, BodySide14.RIGHT, null, today)
            .single().points.map { it.canonical })
        assertTrue(bodySeries14(history, BodyKind14.ARM, null, null, today).isEmpty())
        assertTrue(bodySeries14(listOf(updated.copy(deletedAtMs = 101L), right),
            BodyKind14.ARM, BodySide14.LEFT, null, today).isEmpty())
        assertEquals(updated, bodyRows14(history, BodyKind14.ARM, BodySide14.LEFT, null, today, false).single())
        assertTrue(bodySeries14(history, BodyKind14.ARM, BodySide14.LEFT, today.minusDays(2), today).isEmpty())
    }

    @Test fun unitsNormalizeOnlyForPlotAndMethodSeriesStaySeparate() {
        val cm = row("cm")
        val inches = cm.copy(id = "inch", day = today.minusDays(2).toString(), value = 12.0, unit = "IN")
        val sameSeries = bodySeries14(listOf(cm, inches), BodyKind14.ARM, BodySide14.LEFT, null, today).single()
        assertEquals(30.48, sameSeries.points.first().canonical, .0001)
        assertEquals(12.0, inches.value, .0)
        assertEquals("IN", inches.unit)
        val manual = row("manual", null, 22.0).copy(metric = "BODY_FAT", unit = "PERCENT")
        val other = manual.copy(id = "estimated", method = "RFM", source = "CALCULATED", value = 24.0)
        val series = bodySeries14(listOf(manual, other), BodyKind14.BODY_FAT, null, null, today)
        assertEquals(setOf("MANUAL", "RFM"), series.map { it.method }.toSet())
        assertTrue(series.all { it.version == 1 && it.points.size == 1 })
    }

    @Test fun rejectsUnknownUnitsDaysAndMetadataButKeepsAnExplicitZeroPercent() {
        val valid = row("ok")
        valid.validate()
        val bad = listOf(valid.copy(day = "2026-02-31"), valid.copy(unit = "KG"),
            valid.copy(value = Double.NaN), valid.copy(side = "OTHER"), valid.copy(value = 0.0),
            valid.copy(source = "CALCULATED"), valid.copy(methodVersion = 0),
            valid.copy(metric = "WEIGHT", unit = "KG", value = 50.0))
        bad.forEach { assertThrows(IllegalArgumentException::class.java) { it.validate() } }
        valid.copy(metric = "BODY_FAT", side = null, unit = "PERCENT", value = 0.0).validate()
        assertEquals(today, parseBodyDate14(" 2026-12-21 "))
        assertNull(parseBodyDate14("2026-12-00"))
    }

    @Test fun dateOrderIsBasedOnObservationAndNeverOnProfile() {
        val past = row("past", value = 29.0).copy(day = today.minusDays(2).toString(), recordedAtMs = 999)
        val current = row("current", value = 30.0)
        val future = row("future", value = 31.0).copy(day = today.plusDays(1).toString())
        assertEquals(listOf("current", "past"), bodyRows14(listOf(future,past,current),
            BodyKind14.ARM, BodySide14.LEFT, null, today, false).map { it.id })
    }
}

