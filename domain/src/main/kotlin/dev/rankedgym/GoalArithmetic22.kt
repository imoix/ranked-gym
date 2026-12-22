package dev.rankedgym

import java.time.LocalDate

enum class GoalDirection22 { INCREASE, DECREASE }
enum class GoalUnit22(val max:Double) { KG(2000.0), CM(1000.0), PERCENT(100.0), RP(2099.0), REPS(1_000_000_000.0), COUNT(1_000_000_000.0), WEIGHTED_SETS(1_000_000_000.0), KCAL(1_000_000_000.0), G(1_000_000_000.0), ML(1_000_000_000.0), SECONDS(1_000_000_000.0), METRES(1_000_000_000.0) }
enum class GoalProgressStatus22 { UNKNOWN, IN_PROGRESS, REACHED, OVERDUE }

data class GoalReading22(val value:Double,val date:LocalDate,val unit:GoalUnit22) {
    init { require(value.isFinite() && value in 0.0..unit.max) }
}

data class GoalArithmetic22(
    val baseline:GoalReading22,
    val direction:GoalDirection22,
    val target:Double,
    val deadline:LocalDate?,
) {
    init {
        require(target.isFinite() && target in 0.0..baseline.unit.max)
        require(deadline==null || deadline>=baseline.date)
        val magnitude=target-baseline.value
        require(if(direction==GoalDirection22.INCREASE) magnitude>0 else magnitude<0)
    }

    /** Measurements on other days are not fabricated; a past view never uses a future value. */
    fun progressAt(current:GoalReading22?,asOf:LocalDate):GoalProgress22 {
        val expired=deadline!=null && asOf>deadline
        val usable=current?.takeIf { it.unit==baseline.unit && it.date>=baseline.date && it.date<=asOf }
        if(usable==null)return GoalProgress22(null,null,null,GoalProgressStatus22.UNKNOWN,expired)
        val actual=usable.value-baseline.value
        val ratio=actual/(target-baseline.value)
        val reached=if(direction==GoalDirection22.INCREASE) usable.value>=target else usable.value<=target
        val exact=ratio.takeIf(Double::isFinite)
        val bar=ratio.coerceIn(0.0,1.0)
        return GoalProgress22(actual,exact,bar,
            if(reached) GoalProgressStatus22.REACHED
            else if(expired) GoalProgressStatus22.OVERDUE else GoalProgressStatus22.IN_PROGRESS,expired)
    }
}

data class GoalProgress22(
    val change:Double?,val rawFraction:Double?,val barFraction:Double?,
    val status:GoalProgressStatus22,val deadlinePassed:Boolean,
)
