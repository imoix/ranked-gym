package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class GoalBodyBalance22Test {
    private val day=LocalDate.parse("2026-12-20")
    private fun reading(value:Double,days:Long=0,unit:GoalUnit22=GoalUnit22.KG) =
        GoalReading22(value,day.plusDays(days),unit)
    private fun grade(rp:Int)=Grade(rp,0,0,0,0,0,0,0.0)

    @Test fun ascendingAndDescendingGoalsAreBothDirectionalAndBarIsBounded() {
        val up=GoalArithmetic22(reading(70.0),GoalDirection22.INCREASE,90.0,day.plusDays(5))
        val down=GoalArithmetic22(reading(90.0),GoalDirection22.DECREASE,70.0,day.plusDays(5))
        assertEquals(.5,up.progressAt(reading(80.0,2),day.plusDays(2)).rawFraction!!,0.0)
        assertEquals(.5,down.progressAt(reading(80.0,2),day.plusDays(2)).rawFraction!!,0.0)
        val backwards=down.progressAt(reading(100.0,2),day.plusDays(2))
        assertEquals(-.5,backwards.rawFraction!!,0.0)
        assertEquals(0.0,backwards.barFraction!!,0.0)
        val past=up.progressAt(reading(100.0,7),day.plusDays(7))
        assertEquals(1.5,past.rawFraction!!,0.0)
        assertEquals(1.0,past.barFraction!!,0.0)
        assertEquals(GoalProgressStatus22.REACHED,past.status)
        assertEquals(GoalProgressStatus22.OVERDUE,down.progressAt(reading(85.0,7),day.plusDays(7)).status)
        assertThrows(IllegalArgumentException::class.java) { GoalArithmetic22(reading(70.0),GoalDirection22.INCREASE,60.0,null) }
    }

    @Test fun noDataWrongUnitAndFutureSamplesDoNotInventZeroProgress() {
        val g=GoalArithmetic22(reading(60.0),GoalDirection22.INCREASE,70.0,day)
        for(row in listOf(null,reading(50.0,-1),reading(60.0,1),reading(60.0,0,GoalUnit22.CM))) {
            val value=g.progressAt(row,day)
            assertEquals(GoalProgressStatus22.UNKNOWN,value.status)
            assertNull(value.rawFraction);assertNull(value.barFraction)
        }
        assertTrue(g.progressAt(null,day.plusDays(1)).deadlinePassed)
    }

    @Test fun bodyRatingsExcludeMissingGroupsButKeepRatedZero() {
        val scores=Scores(mapOf(Muscle.CHEST to grade(2099),Muscle.TRICEPS to grade(0)),900)
        val balance=bodyBalance22(scores)
        assertEquals(2,balance.ratedGroups)
        assertEquals(3,balance.knownWeight)
        assertEquals(26,balance.possibleWeight)
        assertEquals(2.0/3,balance.weightedAverage!!,1e-9)
        assertEquals(4.0/9,balance.weightedDeviation!!,1e-9)
        assertNull(balance.groups.single { it.muscle==Muscle.HAMS }.normalizedRank)
        assertEquals(0.0,balance.groups.single { it.muscle==Muscle.TRICEPS }.normalizedRank!!,0.0)
        assertNull(bodyBalance22(Scores(emptyMap(),null)).weightedAverage)
        assertNull(bodyBalance22(Scores(mapOf(Muscle.CHEST to grade(900)),900)).weightedDeviation)
    }

    @Test fun sideShareRequiresTwoActualObservationsAndAccountsForBilateralUnassigned() {
        fun row(m:Muscle,side:TrainingSide15,id:String)=Work("move",day,10.0,5,null,
            mapOf(m to 1.0),eventId=id,side15=side)
        val rows=listOf(row(Muscle.CHEST,TrainingSide15.LEFT,"left"),
            row(Muscle.CHEST,TrainingSide15.UNSPECIFIED,"unknown"),
            row(Muscle.BICEPS,TrainingSide15.BOTH,"both"))
        val exposure=accumulateMuscleImpact15(rows,day,day)
        val result=bodyBalance22(Scores(emptyMap(),null),exposure)
        val chest=result.groups.single { it.muscle==Muscle.CHEST }
        assertEquals(1.0,chest.leftExposure!!,0.0)
        assertNull(chest.rightExposure);assertNull(chest.leftFraction)
        assertEquals(1.0,chest.unassignedExposure!!,0.0)
        val arms=result.groups.single { it.muscle==Muscle.BICEPS }
        assertEquals(.5,arms.leftExposure!!,0.0)
        assertEquals(.5,arms.rightExposure!!,0.0)
        assertEquals(.5,result.weightedLeftFraction!!,0.0)
        assertEquals(1,result.pairedGroups)
    }
}
