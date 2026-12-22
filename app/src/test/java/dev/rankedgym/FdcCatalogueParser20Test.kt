package dev.rankedgym

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FdcCatalogueParser20Test {
    private fun official(): String {
        val roots = generateSequence(File(".").absoluteFile) { it.parentFile }
        val variants = roots.flatMap { sequenceOf(
            File(it, "src/main/assets/" + FDC_SR_LEGACY_ASSET20),
            File(it, "app/src/main/assets/" + FDC_SR_LEGACY_ASSET20),
        ) }
        return variants.first(File::isFile).readText(Charsets.UTF_8)
    }

    @Test
    fun parsesShippedAssetAndSourceMetadataWithoutDefaultDensities() {
        val rows = parseFdcCatalogue20(official())
        assertEquals(7793,rows.size)
        assertTrue(rows.count { it.nameRu != null } >= 90)
        val banana = FoodCatalogue20(rows).get("fdc-sr-legacy:173944")!!
        assertEquals("Bananas, raw",banana.nameEn)
        assertEquals("2018-04",banana.sourceRelease)
        assertEquals(89.0,banana.nutrition.nutrients.energyKcal!!,0.0)
        assertEquals(1.09,banana.nutrition.nutrients.proteinG!!,0.0)
        assertEquals(0.33,banana.nutrition.nutrients.fatG!!,0.0)
        assertEquals(22.84,banana.nutrition.nutrients.carbsG!!,0.0)
        assertNull(scaleFoodPortion20(banana,FoodPortion20(250.0,FoodUnit20.MILLILITER)))
        assertTrue(FoodCatalogue20(rows).search("бананы").any { it.key == banana.key })
    }

    @Test
    fun anUnverifiedSourceCannotBeSilentlyParsedAsUsda() {
        val original = official()
        assertTrue(runCatching { parseFdcCatalogue20(original.replaceFirst("per_100_g","per_100_ml")) }.isFailure)
        assertTrue(runCatching { parseFdcCatalogue20(original.replaceFirst("CC0-1.0","UNKNOWN")) }.isFailure)
        assertTrue(runCatching { parseFdcCatalogue20("") }.isFailure)
    }
}
