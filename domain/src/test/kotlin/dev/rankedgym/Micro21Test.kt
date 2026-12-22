package dev.rankedgym

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class Micro21Test {
    @Test fun exactSourceHasAllFoodsAndKeepsZeroSeparateFromMissingAndUnits() {
        val index = asset().inputStream().use { MicroCatalogue21.read(it) }
        assertEquals(7793, index.size)
        assertEquals(31, MicroNutrient21.entries.size)
        assertEquals(MicroUnit21.MG, MicroNutrient21.VIT_C.unit)
        assertEquals(MicroUnit21.UG, MicroNutrient21.VIT_D.unit)
        assertEquals(MicroUnit21.G, MicroNutrient21.FIBER.unit)
        assertEquals(89.2, index.per100g(170379, MicroNutrient21.VIT_C)!!, 0.0)
        assertEquals(8.7, index.per100g(173944, MicroNutrient21.VIT_C)!!, 0.0)
        assertEquals(0.0, index.per100g(173944, MicroNutrient21.CHOLESTEROL)!!, 0.0)
        assertNull(index.per100g(170379, MicroNutrient21.FLUORIDE))
        assertEquals(2.2, index.per100g(173944, MicroNutrient21.FLUORIDE)!!, 0.0)
        assertEquals(43.5, index.amounts(173944, 500.0).getValue(MicroNutrient21.VIT_C).known!!, 1e-10)
        assertEquals(MicroValue21(0.0, true), index.amounts(173944, 142.0)[MicroNutrient21.CHOLESTEROL])
        assertFalse(index.amounts(170379, 200.0).containsKey(MicroNutrient21.FLUORIDE))
        listOf(null, 0.0, -1.0, Double.POSITIVE_INFINITY, Double.NaN).forEach {
            assertTrue(index.amounts(173944, it).isEmpty())
        }
        assertTrue(index.amounts(-7, 180.0).isEmpty())
    }

    @Test fun damagedAssetRejectedBeforeUse() {
        val file = asset().readBytes()
        file[file.lastIndex - 1] = '9'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) { MicroCatalogue21.read(file.inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { MicroCatalogue21.read(file.copyOf(100).inputStream()) }
        assertThrows(IllegalArgumentException::class.java) { MicroCatalogue21.read(ByteArray(2_000_001).inputStream()) }
    }

    @Test fun noDataPartialAndExactZeroAreDifferent() {
        val k = MicroNutrient21.CALCIUM
        fun p(id:String, value: MicroValue21) = MicroPortion21(id, id, MicroOrigin21.CUSTOM, mapOf(k to value))
        val zero = p("Zero", MicroValue21(0.0, true))
        val known = p("Known", MicroValue21(12.5, true))
        val absent = p("Absent", MicroValue21.UNKNOWN)
        assertEquals(MicroTotal21(null, 0, 0, 0), microTotal21(k, emptyList()))
        assertFalse(microTotal21(k, emptyList()).complete)
        assertEquals(MicroTotal21(null, 0, 0, 1), microTotal21(k, listOf(absent)))
        assertEquals(MicroTotal21(0.0, 1, 0, 0), microTotal21(k, listOf(zero)))
        assertEquals(MicroTotal21(0.0, 1, 0, 1), microTotal21(k, listOf(zero, absent)))
        assertEquals(MicroTotal21(12.5, 2, 0, 0), microTotal21(k, listOf(zero, known)))
        assertTrue(microTotal21(k, listOf(zero, known)).complete)
        assertThrows(IllegalArgumentException::class.java) { MicroValue21(null, true) }
        assertThrows(IllegalArgumentException::class.java) { MicroValue21(Double.NaN, false) }
    }

    @Test fun aRecipeKeepsPartialIngredientCoverageAndIsCountedOnlyOnce() {
        val k = MicroNutrient21.IRON
        val packed = listOf(
            MicroPortion21("a", "a", MicroOrigin21.USDA, mapOf(k to MicroValue21(1.8, true))),
            MicroPortion21("b", "b", MicroOrigin21.USDA, mapOf(k to MicroValue21(0.0, true))),
            MicroPortion21("c", "c", MicroOrigin21.CUSTOM),
        )
        val recipe = frozenRecipeMicro21("recipe", "Recipe", 80.0, "recipe-v1", packed)
        assertEquals(MicroOrigin21.FROZEN_RECIPE, recipe.origin)
        assertEquals(packed, recipe.ingredients)
        assertEquals(MicroValue21(1.8, false), recipe.value(k))
        assertEquals(MicroValue21.UNKNOWN, recipe.value(MicroNutrient21.VIT_K))
        assertEquals(MicroTotal21(1.8, 0, 1, 0), microTotal21(k, listOf(recipe)))
        assertEquals(MicroTotal21(1.8, 1, 0, 0), microTotal21(k,
            listOf(frozenRecipeMicro21("recipe", "Recipe", 80.0, "recipe-v2", packed.take(2)))))
    }

    private fun asset(): File = listOf(File("../app/src/main/assets"), File("app/src/main/assets"))
        .map { File(it, MICRO_ASSET21) }.first(File::isFile)
}