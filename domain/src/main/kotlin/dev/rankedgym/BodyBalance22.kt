package dev.rankedgym

data class MuscleBalance22(
    val muscle:Muscle,val rankPoints:Int?,val normalizedRank:Double?,val weight:Int,
    val leftExposure:Double?,val rightExposure:Double?,val unassignedExposure:Double?,
    val leftFraction:Double?,
)

data class BodyBalance22(
    val groups:List<MuscleBalance22>,val weightedAverage:Double?,val weightedDeviation:Double?,
    val ratedGroups:Int,val knownWeight:Int,val possibleWeight:Int,
    val pairedGroups:Int,val weightedLeftFraction:Double?,
)

private val largeGroups22=setOf(Muscle.CHEST,Muscle.LATS,Muscle.QUADS,Muscle.HAMS,Muscle.GLUTES,Muscle.BACK)
fun bodyBalanceWeight22(group:Muscle):Int=if(group in largeGroups22)2 else 1

/** This compares the existing game RP and sides of recorded workload, not muscular size or
 * a medical symmetry standard. Missing side reports are unknown, never treated as lag. */
fun bodyBalance22(scores:Scores,sideExposure:MuscleImpactView15?=null):BodyBalance22 {
    fun exposure(v:Double?)=v?.takeIf { it.isFinite() && it>=0.0 }
    val rows=Muscle.entries.map { m ->
        val rp=scores.groups[m]?.rp?.takeIf { it in 0..2099 }
        val left=exposure(sideExposure?.left?.groups?.get(m))
        val right=exposure(sideExposure?.right?.groups?.get(m))
        val unspecified=exposure(sideExposure?.unspecified?.groups?.get(m))
        val fraction=if(left!=null && right!=null) {
            val biggest=maxOf(left,right)
            if(biggest>0.0) (left/biggest)/(left/biggest+right/biggest) else null
        } else null
        MuscleBalance22(m,rp,rp?.div(2099.0),bodyBalanceWeight22(m),left,right,unspecified,fraction)
    }
    val rated=rows.filter { it.normalizedRank!=null }
    val known=rated.sumOf { it.weight }
    val average=if(known>0) rated.sumOf { it.normalizedRank!!*it.weight }/known else null
    val spread=if(rated.size>1 && average!=null) rated.sumOf {
        kotlin.math.abs(it.normalizedRank!!-average)*it.weight
    }/known else null
    val paired=rows.filter { it.leftFraction!=null }
    val sided=if(paired.isEmpty())null else paired.sumOf { it.leftFraction!!*it.weight }/
        paired.sumOf { it.weight }
    return BodyBalance22(rows,average,spread,rated.size,known,rows.sumOf { it.weight },paired.size,sided)
}
