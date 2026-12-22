package dev.rankedgym

import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ExchangeHistory25Test {
    private val base=listOf(PlanDay("Upper",listOf(Target("Bench press",1,8,60.0,listOf(SetGoal(8,60.0))))))
    private val a=migratePlan17("a","Previous",base){"rg001"}
    private val b=migratePlan17("b","Imported",base){"rg001"}
    private val current=ProgramWorkspace17(7,mapOf("a" to ProgramLedger17(listOf(a)),"b" to ProgramLedger17(listOf(b))),"b")
    private val receipt=ExchangeHistoryRow25("row",123,"program","PLAN_APPLIED",0,null,"a",1,"b",1,7)

    @Test fun metadataNeverKeepsFreeTextUnlessOptedIn(){
        val exact="Локальная заметка\n  точные пробелы\n"
        for(action in Transfer25.entries){
            val r=previewReceipt25("Personal medical detail",exact,action,false)
            assertEquals("prompt",r.scenario); assertNull(r.retainedText)
            assertEquals(exact.toByteArray().size,r.byteCount)
        }
        assertEquals("prompt",metadataScenario25("PrivateDiagnosis"))
        assertEquals(exact,previewReceipt25("RECOVERY",exact,Transfer25.SAVED_PREVIEW,true).retainedText)
        assertEquals("RECOVERY",previewReceipt25("RECOVERY",exact,Transfer25.COPIED,false).scenario)
        assertThrows(IllegalArgumentException::class.java){previewReceipt25("RECOVERY","я".repeat(30_001),Transfer25.SAVED_PREVIEW,true)}
    }
    @Test fun fileCancellationAndLostPreviewNeverOpenAStream(){
        var calls=0
        val open={calls++; ByteArrayOutputStream()}
        assertEquals(FileOutcome25.CANCELLED,writePicked25(false,"private",open))
        assertEquals(FileOutcome25.EXPIRED,writePicked25(true,null,open))
        assertEquals(0,calls)
    }
    @Test fun fileWritesExactUtf8AndPropagatesProviderFailure(){
        val exact="Жим\r\n  \n";val sink=ByteArrayOutputStream()
        assertEquals(FileOutcome25.WRITTEN,writePicked25(true,exact){sink})
        assertArrayEquals(exact.toByteArray(Charsets.UTF_8),sink.toByteArray())
        assertThrows(IOException::class.java){writePicked25(true,exact){null}}
    }
    @Test fun chooserReceiptClaimsNeitherSendNorDelivery() {
        val receipt=previewReceipt25("SUMMARY","Prompt",Transfer25.CHOOSER_OPENED,false)
        assertEquals("CHOOSER_OPENED",receipt.action);assertNull(receipt.retainedText)
    }
    @Test fun restoreAppendsInsteadOfRewritingOriginalOrImportedProgram(){
        val draft=programUndoDraft25(current,receipt,false)!!
        assertEquals("a",draft.activeId)
        assertEquals(listOf(1L,2L),draft.ledgers.getValue("a").versions.map { it.revision })
        assertEquals(a,draft.ledgers.getValue("a").versions.first())
        assertEquals(a.days,draft.active!!.days)
        assertEquals(current.ledgers.getValue("b").versions,draft.ledgers.getValue("b").versions)
        assertEquals(current.receipts,draft.receipts);assertEquals(current.calendars,draft.calendars)
        assertEquals("b",current.activeId);assertEquals(1,current.ledgers.getValue("a").versions.size)
    }
    @Test fun staleActiveDeletedAndMissingUndoAreNonMutating(){
        assertNull(programUndoDraft25(current,receipt,true))
        assertNull(programUndoDraft25(current.copy(generation=8),receipt,false))
        assertNull(programUndoDraft25(current.copy(activeId="a"),receipt,false))
        assertNull(programUndoDraft25(current,receipt.copy(action="PLAN_REVERTED"),false))
        assertNull(programUndoDraft25(current,receipt.copy(priorId=null,priorRevision=null),false))
        assertNull(programUndoDraft25(current,receipt.copy(resultRevision=5),false))
    }
    @Test fun comparisonIncludesTrailingNewlineAndLimitsExcerpts(){
        assertNull(textDifference25("x\n","x\n").line)
        val diff=textDifference25("x","x\n")
        assertEquals(2,diff.line);assertNull(diff.before);assertEquals("",diff.after)
        assertEquals(500,textDifference25("x".repeat(900),"y").before?.length)
    }
}
