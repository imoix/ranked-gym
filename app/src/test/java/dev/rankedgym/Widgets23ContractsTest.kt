package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class Widgets23ContractsTest {
    private fun week(done:Int,total:Int,status:SeriesStatus23=SeriesStatus23.OPEN,deload:Boolean=false)=
        SeriesSummary23(listOf(SeriesWeek23(LocalDate.of(2026,12,21),total,done,status,deload)),4,8)
    @Test fun widgetUsesActualScheduledGoalAndNoFictionalGoal() {
        for(n in listOf(2,3,5)) {
            val face=weeklyWidgetFace23(week(1,n),true,false,"Secret plan")
            assertTrue("1/$n" in face.text);assertFalse("Secret" in face.text)
            assertTrue(face.bar);assertEquals(n,face.max)
        }
        val neutral=weeklyWidgetFace23(week(0,0,SeriesStatus23.NO_GOAL),false,true,null)
        assertTrue("Нет цели" in neutral.text);assertFalse(neutral.bar);assertFalse("0/3" in neutral.text)
    }
    @Test fun frozenAndDeloadUseTheirRealStateAndLocalText() {
        assertTrue("Заморозка" in weeklyWidgetFace23(week(1,5,SeriesStatus23.FROZEN),false,true,null).text)
        assertTrue("Deload" in weeklyWidgetFace23(week(1,2,deload=true),true,true,null).text)
        assertTrue("Далее: Пятница" in weeklyWidgetFace23(week(1,5),false,true,"Пятница").text)
    }
    @Test fun shortAndLargeFontWidgetsNeverAddFakeNutrition() {
        val f=FoodWidgetValue20("83 + ? kcal\nP ? · F ? · C ?",83,1800,false)
        assertFalse(foodFace23(f,false).bar);assertEquals("83 + ? kcal",foodFace23(f,false).text)
        assertTrue("P ?" in foodFace23(f,true).text)
        assertFalse(expandedWidget23(110,100,1f));assertFalse(expandedWidget23(240,100,2f))
        assertTrue(expandedWidget23(240,100,1f))
    }
}
