package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class NutritionWidget20Test {
    private fun total(value:Double,missing:Int=0)=FoodNutrientTotal20(value,missing)
    private fun totals(energy:FoodNutrientTotal20)=FoodDayTotals20(energy,total(10.0),total(5.0,1),total(22.0),300L,1,1)
    @Test fun manualGoalVetoesFallbackAndIncompleteProgressDoesNotPretendExact() {
        val goal=ManualFoodGoal20("g","2026-12-20",FoodMacrosSnapshot20(null,30.0,45.0,null),1,1)
        val result=foodWidgetValue20(totals(total(180.0,1)),goal,1800,true)
        assertEquals("180 + ? kcal\nP 10 / 30 · F 5 + ? / 45 · C 22",result.summary)
        assertFalse(result.showProgress)
        val older=foodWidgetValue20(totals(total(180.0)),null,1800,false)
        assertTrue(older.summary.startsWith("180 / 1800 ккал"))
        assertTrue(older.showProgress)
    }
}
