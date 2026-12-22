package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CoachPrompt25Test {
    private val d=LocalDate.of(2026,12,20)
    private fun select(s:CoachScenario25=CoachScenario25.SUMMARY,en:Boolean=false)=CoachSelect25(s,d.minusDays(6),d,setOf("PRIVATE_ID_7849"),setOf(Muscle.CHEST),english=en)
    private val fields=CoachField25.entries
    private val health=coachHealth25.sortedBy{it.ordinal}.mapIndexed{i,f -> CoachFact25(d,f,701.125+i)}
    private val data=CoachInput25(
        workouts=listOf(CoachWorkout25("PRIVATE_ID_7849",d,listOf(CoachSet25(Muscle.CHEST,"rg001",8,47.5,"PRIVATE_SET_NOTE")),"PRIVATE_SESSION_NOTE"),
            CoachWorkout25("UNSELECTED_ID",d,listOf(CoachSet25(Muscle.CHEST,"rg998",93,733.5,"PRIVATE_UNSELECTED"))),
            CoachWorkout25("PRIVATE_ID_7849",d.minusDays(7),listOf(CoachSet25(Muscle.CHEST,"rg997",94,734.5,"PRIVATE_YESTERDAY")))),
        meals=listOf(CoachMeal25(d,listOf(CoachPortion25(221.75,null)))),
        health=health,name="PRIVATE_NAME",limitations="PRIVATE_LIMITATIONS",catalogLabels=mapOf("rg001" to "CATALOG_ITEM"))
    @Test fun eachScenarioBothLanguagesHasEmptyAndPopulatedExamples(){
        assertEquals(12,CoachScenario25.entries.size)
        for(sc in CoachScenario25.entries) for(en in listOf(false,true)){
            val q=select(sc,en)
            val blank=composeCoach25(q,CoachInput25())
            assertTrue(blank.contains(if(en)sc.askEn else sc.askRu))
            assertTrue(blank.contains(if(en)"No diary observations selected" else "Нет выбранных записей"))
            assertFalse(blank.contains("rg001"))
            val filled=composeCoach25(q,data)
            assertTrue(filled.contains(if(en)"sets: 1" else "подходы: 1"));assertFalse(filled.contains(if(en)"No diary observations selected" else "Нет выбранных записей"))
            val privateTokens=listOf("PRIVATE_","733.5","734.5","CATALOG_ITEM","rg001","221.75","47.5")+health.map{it.value.toString()}
            privateTokens.forEach{assertFalse(sc.name+" leaked "+it,filled.contains(it))}
            assertEquals(filled,composeCoach25(q,data))
        }
    }
    @Test fun optsInExactlyOneSensitiveFieldAtATime(){
        val tokens=mapOf(CoachField25.NAME to "PRIVATE_NAME",CoachField25.LIMITATIONS to "PRIVATE_LIMITATIONS",CoachField25.NOTES to "PRIVATE_SET_NOTE")+
            health.associate{it.field to it.value.toString()}
        for((field,token) in tokens){
            val out=composeCoach25(select().copy(fields=setOf(field)),data)
            assertTrue(field.name,out.contains(token))
            tokens.filterKeys{it!=field}.values.forEach{assertFalse(out.contains(it))}
            assertFalse(out.contains("PRIVATE_ID_7849"));assertFalse(out.contains("UNSELECTED_ID"))
        }
    }
    @Test fun workoutAndDateAndMuscleAndFieldScopeCompose(){
        val q=select().copy(fields=fields.toSet(),english=true)
        val x=composeCoach25(q,data)
        for(v in listOf("rg001","CATALOG_ITEM","reps: 8","47.5","PRIVATE_SESSION_NOTE","221.75"))assertTrue(v,x.contains(v))
        for(v in listOf("rg997","rg998","733.5","734.5","PRIVATE_UNSELECTED","PRIVATE_YESTERDAY","PRIVATE_ID_7849","protein: 0"))assertFalse(v,x.contains(v))
        val w=data.workouts.first().copy(sets=data.workouts.first().sets+CoachSet25(Muscle.BICEPS,"rg002",99,588.0,"GROUP_NOTE"))
        val filtered=composeCoach25(q,data.copy(workouts=listOf(w)))
        for(v in listOf("rg002","GROUP_NOTE","588","PRIVATE_SESSION_NOTE"))assertFalse(v,filtered.contains(v))
        assertFalse(composeCoach25(q.copy(workoutKeys=emptySet()),data).contains("rg001"))
        assertFalse(composeCoach25(q.copy(groups=emptySet()),data).contains("rg001"))
    }
    @Test fun noSentinelZerosForMissingNumbersOrCustomExercises(){
        val out=composeCoach25(select().copy(fields=setOf(CoachField25.EXERCISE,CoachField25.REPS,CoachField25.LOAD),english=true),
            CoachInput25(listOf(CoachWorkout25("PRIVATE_ID_7849",d,listOf(CoachSet25(Muscle.CHEST,"personal:PRIVATE",null,Double.NaN))))))
        assertTrue(out.contains("No diary observations selected"));assertFalse(out.contains("personal"));assertFalse(out.contains("NaN"))
    }
    @Test fun dateEdgesAndOrdering(){
        val q=select().copy(fields=setOf(CoachField25.ENERGY,CoachField25.HRV),english=true)
        val first=CoachMeal25(q.from,listOf(CoachPortion25(33.5,null)));val second=CoachMeal25(q.through,listOf(CoachPortion25(34.5,null)))
        val out=composeCoach25(q,CoachInput25(meals=listOf(second,first)))
        assertEquals(out,composeCoach25(q,CoachInput25(meals=listOf(first,second))))
        assertTrue(out.indexOf("33.5")<out.indexOf("34.5"))
        assertFalse(composeCoach25(q,CoachInput25(health=listOf(CoachFact25(q.through.plusDays(1),CoachField25.HRV,982.5)))).contains("982.5"))
    }
    @Test fun excessiveInputRejectedRatherThanTruncated(){
        try {composeCoach25(select().copy(question="я".repeat(45000)),data);fail("oversize accepted")} catch(_:CoachSize25){}
        try {select().copy(from=d.plusDays(1));fail("invalid range")}catch(_:IllegalArgumentException){}
    }
    @Test fun consentStartsFreshForEveryScenario(){
        for(sc in CoachScenario25.entries){
            val q=CoachSelect25(sc,d,d)
            assertTrue(q.workoutKeys.isEmpty());assertTrue(q.groups.isEmpty())
            assertEquals(setOf(CoachField25.SETS),q.fields)
            val a=composeCoach25(q,data)
            assertFalse(a.contains("PRIVATE"));assertFalse(a.contains("rg001"))
        }
    }
}