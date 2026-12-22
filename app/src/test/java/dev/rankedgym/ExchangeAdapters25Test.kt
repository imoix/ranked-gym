package dev.rankedgym

import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ExchangeAdapters25Test {
    private fun fixture(name:String):String = listOf("src/test/resources/exchange25/", "app/src/test/resources/exchange25/").map { File(it+name+".good.json") }.first { it.isFile }.readText()
    @Test fun nativeProgramRetainsMixedWarmupsLinksWeekRulesAndIntensity() {
        val incoming=ExchangeCodec25.decode(fixture("program-v2"))
        val parts=incoming.toProgramImport25(ExerciseBook(),emptyMap(),"copy1")
        val slot=parts.program.days.single().slots.first()
        assertEquals(2,slot.steps.size);assertTrue(slot.steps[0].goal.warm)
        assertEquals(42.5*0.45359237,requireNotNull(slot.steps[1].goal.kg),0.00000001)
        assertTrue(requireNotNull(parts.block).block.weeks.single().deload)
        assertEquals(listOf(65,75),parts.rules.single().selected.percentages)
        val out=programExchange25(parts.program,parts.block?.block,parts.rules,parts.exchange)
        val again=out.toProgramImport25(ExerciseBook(),emptyMap(),"copy1")
        assertEquals(parts.program,again.program);assertEquals(parts.rules,again.rules);assertEquals(parts.block,again.block)
        assertEquals(parts.exchange,out)
    }
    @Test fun unknownEvenWithCorrectLabelRequiresExplicitMapping() {
        val raw=fixture("program-v2").replace("rg001","unknown-x")
        val doc=ExchangeCodec25.decode(raw)
        assertThrows(IllegalArgumentException::class.java) { doc.toProgramImport25(ExerciseBook(),emptyMap(),"copy") }
        val mapped=doc.toProgramImport25(ExerciseBook(),mapOf("unknown-x" to "rg001"),"copy")
        assertEquals("rg001",mapped.program.days[0].slots[0].movementId)
        assertThrows(IllegalArgumentException::class.java) { doc.toProgramImport25(ExerciseBook(),mapOf("unknown-x" to "rg002"),"copy") }
    }
    @Test fun readExistingV1ThenMigrateWithoutLosingAnySet() {
        val doc=ExchangeCodec25.decode(fixture("plan-v1"));val parts=doc.toProgramImport25(ExerciseBook(),emptyMap(),"copy2")
        val rows=parts.program.days.single().slots.single().steps.map { it.goal }
        assertEquals(listOf(SetGoal(5,20.0,true),SetGoal(8,42.5,false)),rows)
        val v2=programExchange25(parts.program)
        assertEquals(parts.program,v2.toProgramImport25(ExerciseBook(),emptyMap(),"copy2").program)
    }
    @Test fun recipeRoundTripPreservesUnknownNotZero() {
        val doc=ExchangeCodec25.decode(fixture("recipe-v2"));val recipe=doc.toRecipeImport25("local")
        assertEquals(170.0,recipe.cookedGrams,0.0);assertEquals(2,recipe.servingCount)
        assertNull(recipe.ingredients.last().macros.energyKcal);assertEquals(1,recipe.calculation().batch.energyKcal.unknownIngredients)
        val again=recipeExchange25(recipe).toRecipeImport25("local")
        assertEquals(recipe.ingredients,again.ingredients)
        assertEquals(recipe.calculation(),again.calculation())
    }
}
