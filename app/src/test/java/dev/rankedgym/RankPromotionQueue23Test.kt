package dev.rankedgym
import org.junit.Assert.*
import org.junit.Test

class RankPromotionQueue23Test {
    @Test fun everyRaisedGroupPersistsSeparatelyAndFirstRatingOrNoTierChangeIsIgnored() {
        val before=mapOf(Muscle.CHEST to 280,Muscle.QUADS to 591,Muscle.CALVES to 599)
        val after=mapOf(Muscle.CHEST to 910,Muscle.QUADS to 605,Muscle.CALVES to 596,Muscle.BACK to 1000)
        val rows=detectPromotions23("s1",100,before,after)
        assertEquals(setOf("CHEST","QUADS"),rows.map{it.muscleId}.toSet())
        assertEquals(rows,detectPromotions23("s1",100,before,after))
        val chest=rows.single{it.muscleId=="CHEST"}
        assertEquals(280,chest.beforeRp);assertEquals(910,chest.afterRp)
        assertTrue(detectPromotions23("s1",101,after,before).isEmpty())
        assertTrue(checkedPromotions23(null).isEmpty())
        assertEquals(rows,checkedPromotions23(rows))
        assertThrows(IllegalArgumentException::class.java){checkedPromotions23(rows+rows)}
        assertThrows(IllegalArgumentException::class.java){checkedPromotions23(listOf(chest.copy(eventKey="other")))}
    }
    @Test fun replayedForeignDayDoesNotGiveTheSameKeyToAnotherWorkoutOrGroup() {
        val a=promotionKey23("s:1","CHEST",300,1)
        assertEquals(a,promotionKey23("s:1","CHEST",599,1))
        assertNotEquals(a,promotionKey23("s:1","CHEST",600,1))
        assertNotEquals(a,promotionKey23("s:1","QUADS",300,1))
        assertNotEquals(a,promotionKey23("s","CHEST",300,1))
    }
    @Test fun realFinishedWorkoutUsesOnlyItsContemporaneousScoreAndNeverTheFutureOrTrash(){
        val begin=java.time.Instant.parse("2026-01-02T15:00:00Z").toEpochMilli()
        fun session(id:String,day:Int)=Session(id,"Workout",begin+day*86400000L,begin+day*86400000L+10000L,diaryZone="UTC")
        fun bench(s:Session,kg:Double)=Effort("effort:"+s.id,s.id,"Bench press",Muscle.CHEST,kg,8,recorded=s.started+1000)
            .freezeRank(mapOf("target:Bench press" to "100","weight" to "80"),"UTC",true)
        val earlier=session("s0",0);val target=session("s1",2);val later=session("s2",4)
        val prior=State(listOf(earlier,target),listOf(bench(earlier,15.0),bench(target,90.0)),emptyList())
        val real=rankPromotionsForState23(prior,target.id)
        assertTrue(real.any { it.muscleId=="CHEST" && it.afterRp/300>it.beforeRp/300 })
        assertEquals(emptyList<RankPromotionRow23>(),rankPromotionsForState23(prior,earlier.id))
        assertEquals(real,rankPromotionsForState23(prior.copy(sessions=prior.sessions+later,sets=prior.sets+bench(later,200.0)),target.id))
        assertTrue(rankPromotionsForState23(prior.copy(sessions=listOf(earlier,target.copy(deletedAt=target.ended))),target.id).isEmpty())
    }
}