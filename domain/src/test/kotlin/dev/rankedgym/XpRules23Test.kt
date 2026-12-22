package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class XpRules23Test {
    private fun session(id:String="s",start:Long=1, end:Long?=100, trashed:Boolean=false) =
        XpSessionFact23(id,start,end,trashed)
    private fun set(id:String,session:String="s",time:Long=2,warm:Boolean=false) =
        XpSetFact23(id,session,time,warm)
    // Valid sources; synthetic only. Any multiple of five >=50 can be formed.
    private fun fixture(total:Int): XpLedger23 {
        val sessions=ArrayList<XpSessionFact23>(); val sets=ArrayList<XpSetFact23>()
        var left=total
        while(left>0) {
            val batch=if(left<=150)left else minOf(150,left-55)
            require(batch in 55..150 && batch%5==0)
            val id="s"+sessions.size; sessions+=session(id)
            repeat((batch-50)/5) { sets+=set(id+"."+it,id,it+2L) }
            left-=batch
        }
        return Xp23.replay(sessions,sets)
    }

    @Test fun awardsUseStructuralIdsAndStableOrderForTransportRetries() {
        val s=listOf(session("prefix/a"),session("prefix"))
        val sets=listOf(set("b","prefix/a"),set("a/b","prefix"))
        val a=Xp23.replay(s,sets); val b=Xp23.replay(s.reversed()+s,sets.reversed()+sets)
        assertEquals(a.awards,b.awards); assertEquals(110L,b.totalXp)
        assertEquals(4,b.awards.map{it.key}.distinct().size)
        assertTrue(b.awards.all{it.key.ruleVersion==1})
        assertThrows(IllegalArgumentException::class.java){Xp23.replay(s,sets+sets[0].copy(warmup=true))}
    }

    @Test fun deterministicCapDoesNotRewardExtraSetsAndTiesUseSourceId() {
        val rows=(0..24).map{set("id"+it.toString().padStart(2,'0'))}
        val ledger=Xp23.replay(listOf(session()),rows.reversed()+set("warm",warm=true))
        assertEquals(150L,ledger.totalXp);assertEquals(25,ledger.workSetCount)
        assertEquals(rows.take(20).map{it.id},ledger.awards.drop(1).map{it.key.sourceId})
        val edited=rows.map{if(it.id=="id00")it.copy(warmup=true) else it}
        assertEquals("id20",Xp23.replay(listOf(session()),edited).awards.last().key.sourceId)
    }

    @Test fun trashRestoreSourceEditAndUnfinishedWorkConverge() {
        val s=listOf(session(),session("active",end=null),session("warmonly"))
        val sets=listOf(set("x"),set("y"),set("z","active"),set("w","warmonly",warm=true),set("orphan","missing"))
        val live=Xp23.replay(s,sets)
        assertEquals(60L,live.totalXp);assertEquals(1,live.workoutCount);assertEquals(2,live.workSetCount)
        assertEquals(55L,Xp23.replay(s,sets.filter{it.id!="y"}).totalXp)
        assertEquals(0L,Xp23.replay(s.map{if(it.id=="s")it.copy(trashed=true) else it},sets).totalXp)
        assertEquals(live.awards,Xp23.replay(s,sets).awards)
    }

    @Test fun thresholdDoesNotAutoClaimAndDuplicateConfirmationIsIdempotent() {
        val before=fixture(24_750);val ready=fixture(25_000)
        val base=XpCareer23()
        assertEquals(100,Xp23.progress(before,base).level)
        assertFalse(Xp23.progress(before,base).canClaim)
        assertEquals(XpClaimStatus23.NOT_READY,Xp23.claim(before,base,1,10).status)
        assertTrue(Xp23.progress(ready,base).canClaim);assertEquals(0L,base.prestige)
        assertEquals(XpClaimStatus23.STALE_ORDINAL,Xp23.claim(ready,base,2,10).status)
        val first=Xp23.claim(ready,base,1,10)
        assertEquals(XpClaimStatus23.AWARDED,first.status)
        val retry=Xp23.claim(ready,first.career,1,11)
        assertEquals(XpClaimStatus23.ALREADY_CONFIRMED,retry.status)
        assertEquals(first.claim,retry.claim)
        assertEquals(25_000L,Xp23.progress(ready,retry.career).totalXp)
        assertEquals(1,Xp23.progress(ready,retry.career).level)
        assertEquals(1L,Xp23.progress(before,retry.career).prestige)
        assertEquals(XpClaimStatus23.NOT_READY,Xp23.claim(before,retry.career,2,12).status)
    }

    @Test fun tenDesignsThenNumericPrestigeAndValidLegacyHistoryNeverReset() {
        assertEquals((1..10).toList(),Xp23.designs.map{it.ordinal})
        assertEquals(10,Xp23.designs.map{it.motif}.distinct().size)
        assertTrue(Xp23.designs.all {it.ru.isNotBlank() && it.en.isNotBlank() && it.ru!=it.en})
        val earned=fixture(275_000);val legacy=XpCareer23(10)
        val p=Xp23.progress(earned,legacy)
        assertEquals(10,p.theme!!.ordinal);assertEquals(275_000L,p.nextThresholdXp)
        val p11=Xp23.progress(earned,Xp23.claim(earned,legacy,11,5).career)
        assertEquals(11L,p11.prestige);assertNull(p11.theme);assertEquals(300_000L,p11.nextThresholdXp)
    }

    @Test fun invalidClaimSequencesAreNeverSilentlyReinterpreted() {
        val ok=XpPrestigeClaim23(3,75_000,10)
        assertEquals(3L,XpCareer23(2,listOf(ok)).prestige)
        listOf(ok.copy(ordinal=2),ok.copy(thresholdXp=3),ok.copy(ruleVersion=42),ok.copy(confirmedAtMs=-1)).forEach {
            assertThrows(IllegalArgumentException::class.java){XpCareer23(2,listOf(it))}
        }
    }
}

