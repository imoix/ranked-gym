package dev.rankedgym

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MuscleImpact15Test {
    private val day = LocalDate.of(2026,12,21)

    @Test fun idNamespacesAndTwentyGroups() {
        assertEquals(20, BodyTaxonomy15.groups.size)
        val definitions=BodyTaxonomy15.groups.flatMap { BodyTaxonomy15.subgroups(it.muscle) }
        assertTrue(BodyTaxonomy15.groups.all { BodyTaxonomy15.subgroups(it.muscle).isNotEmpty() })
        assertEquals(definitions.size,definitions.map { it.id }.distinct().size)
        val known=BodyTaxonomy15.objectForMesh("Clavicular part of left pectoralis major")!!
        assertEquals(Muscle.CHEST,known.group)
        assertEquals(setOf("sg:chest.upper"),known.subgroupIds)
        assertEquals(TrainingSide15.LEFT,known.side)
        assertTrue(known.id.startsWith("obj:"))
        assertEquals(Muscle.HAMS,BodyTaxonomy15.objectForMesh("Long head of left biceps femoris")!!.group)
        assertEquals(2,BodyTaxonomy15.objectForMesh("Right latissimus dorsi")!!.subgroupIds.size)
        assertNull(BodyTaxonomy15.objectForMesh("Atlas"))
        assertNull(BodyTaxonomy15.objectForMesh("Fake clavicular part of left pectoralis major"))
        assertEquals(BodyTaxonomy15.groups.map { it.muscle }.toSet(),BodyTaxonomy15.objects.map { it.group }.toSet())
    }

    @Test fun frozenFactorsRejectInvalidOrOverAllocatedSubgroups() {
        fun invalid(groups:Map<Muscle,Double>,subs:Map<String,Double> = emptyMap()) {
            assertTrue(runCatching { MuscleImpact15(Muscle.CHEST,groups,subs) }.isFailure)
        }
        invalid(mapOf(Muscle.CHEST to .5))
        invalid(mapOf(Muscle.CHEST to 1.0,Muscle.TRICEPS to Double.NaN))
        invalid(mapOf(Muscle.CHEST to 1.0),mapOf("sg:unknown" to .5))
        invalid(mapOf(Muscle.CHEST to 1.0),mapOf("sg:triceps.long" to .5))
        invalid(mapOf(Muscle.CHEST to 1.0),mapOf("sg:chest.upper" to .6,"sg:chest.middle" to .5))
        val mutable=mutableMapOf(Muscle.CHEST to 1.0, Muscle.TRICEPS to .6)
        val impact=MuscleImpact15(Muscle.CHEST,mutable,mapOf("sg:triceps.long" to .3))
        mutable[Muscle.TRICEPS]=.2
        assertEquals(.6,impact.groups.getValue(Muscle.TRICEPS),0.0)
    }

    @Test fun sideAndSubgroupAreViewsAndDoNotDuplicateRank() {
        val input=MuscleImpact15(Muscle.CHEST,mapOf(Muscle.CHEST to 1.0,Muscle.TRICEPS to .6),
            mapOf("sg:chest.upper" to .3,"sg:triceps.long" to .1))
        val w=Work("press",day,60.0,8,2,input.groups,eventId="e",impact15=input,side15=TrainingSide15.BOTH)
        val sides=accumulateMuscleImpact15(listOf(w),day,day)
        assertEquals(.5,sides.left.groups.getValue(Muscle.CHEST),0.0)
        assertEquals(.5,sides.right.groups.getValue(Muscle.CHEST),0.0)
        assertEquals(.3,sides.combined.subgroups.getValue("sg:chest.upper"),0.0)
        assertEquals(.15,sides.left.subgroups.getValue("sg:chest.upper"),0.0)
        assertTrue(sides.unspecified.groups.isEmpty())
        assertEquals(1.0,sides.combined.groups.getValue(Muscle.CHEST),0.0)
        assertEquals(sides,accumulateMuscleImpact15(listOf(w,w),day,day))
        val missing=accumulateMuscleImpact15(listOf(w.copy(side15=TrainingSide15.UNSPECIFIED,impact15=null)),day,day)
        assertEquals(1.0,missing.unspecified.groups.getValue(Muscle.CHEST),0.0)
        assertTrue(missing.combined.subgroups.isEmpty())
        assertEquals(Ranks.calculate(listOf(w),day),Ranks.calculate(listOf(w.copy(impact15=null,side15=TrainingSide15.LEFT)),day))
    }

    @Test fun newCoefficientDoesNotRewriteOldInputs() {
        fun captured(newShare:Double): MuscleImpact15 = MuscleImpact15(Muscle.CHEST,
            mapOf(Muscle.CHEST to 1.0, Muscle.TRICEPS to newShare))
        val old=Work("press",day.minusDays(1),60.0,8,2,captured(.5).groups,impact15=captured(.5))
        val new=Work("press",day,60.0,8,2,captured(.2).groups,impact15=captured(.2))
        val rows=listOf(old,new)
        assertEquals(.5,Ranks.calculate(rows,day.minusDays(1)).groups.getValue(Muscle.TRICEPS).load,1e-9)
        assertEquals(.7,Ranks.calculate(rows,day).groups.getValue(Muscle.TRICEPS).load,1e-9)
        assertEquals(.7,accumulateMuscleImpact15(rows,day.minusDays(6),day).combined.groups.getValue(Muscle.TRICEPS),1e-9)
    }
}
