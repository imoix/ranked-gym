package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class AchievementCollectionUi23Test {
    private val a=Achievements23.catalogue[0]
    private val b=Achievements23.catalogue[1]
    private val c=Achievements23.catalogue[7]

    @Test fun filtersKeepPersistentOrderAndNeverTreatCurrentProgressAsUnlock() {
        val archive=AchievementArchive23(true,listOf(AchievementUnlock23(a.id,10),AchievementUnlock23(c.id,11)),
            listOf(c.id,a.id),a.cosmetic.id).checked()
        assertEquals(listOf(c.id,a.id),collectionIds23(archive,AwardFilter23.STARS,null,"",false).map{it.id})
        assertEquals(listOf(a.id,c.id),collectionIds23(archive,AwardFilter23.EARNED,null,"",true).map{it.id})
        assertFalse(collectionIds23(archive,AwardFilter23.WAITING,null,"",true).any{it.id==a.id})
        assertEquals(16,collectionIds23(archive,AwardFilter23.ALL,AchievementRarity23.RARE,"",true).size)
        assertTrue(collectionIds23(archive,AwardFilter23.ALL,null,"тренировки",true).any{it.id==a.id})
        assertTrue(collectionIds23(archive,AwardFilter23.ALL,null,"unmatched 10000",true).isEmpty())
    }

    @Test fun unfinishedWorkoutOrClosedPresentationGateDoesNotConsumeAnEvent() {
        val second=AchievementUnlock23(b.id,11)
        val archive=AchievementArchive23(true,listOf(AchievementUnlock23(a.id,10),second)).checked()
        assertNull(firstQueuedAward23(archive,true,true));assertNull(firstQueuedAward23(archive,false,false))
        assertEquals(2,archive.pending.size)
        val head=firstQueuedAward23(archive,false,true)!!
        assertEquals(a.id,head.id)
        val seen=archive.withAcknowledged(head.eventKey)
        assertEquals(second,firstQueuedAward23(seen,false,true))
        assertEquals(second,firstQueuedAward23(seen.withAcknowledged(head.eventKey),false,true))
        assertNull(firstQueuedAward23(seen.withAcknowledged(second.eventKey),false,true))
    }
}