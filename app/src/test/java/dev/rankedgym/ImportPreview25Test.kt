package dev.rankedgym


import java.io.InputStream
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ImportPreview25Test {
    private val book=ExerciseBook()
    private val known=book.visible().first()
    private fun v2(id:String=known.id,name:String=known.name)=ExchangeCodec25.decode(
        """{"version":2,"type":"program","payload":{"id":"untrusted","title":"New","unit":"kg","days":[{"id":"base","title":"Upper","slots":[{"id":"slot","exerciseId":"$id","name":"$name","sets":[{"id":"row","reps":5,"load":25,"warmup":false,"intensity":{"type":"rir","value":2}}]}]}]}}""")
    private val old=ProgramSnapshot17("old",3,"Old",listOf(
        ProgramDay17("base","Upper",listOf(ProgramSlot17("slot",known.id,known.name,listOf(ProgramStep17("row",SetGoal(8,10.0)))))),
        ProgramDay17("oldDay","Lower",listOf(ProgramSlot17("oldSlot",known.id,known.name,listOf(ProgramStep17("oldStep",SetGoal(9,12.0))))))))
    private val previous=ProgramLedger17(listOf(old))
    private val state=ProgramWorkspace17(8,mapOf("old" to previous),"old",
        calendars=mapOf("old" to ProgramCalendar17(ProgramSequence17(baseVersions=mapOf(LocalDate.of(2024,1,1) to mapOf(1 to "base"))))),
        receipts=setOf(ProgressReceipt17("finished","old","base","slot")))
    private fun reject(action:()->Unit){assertTrue(runCatching { action() }.isFailure)}

    @Test fun boundedFileAndPasteMustBeCompleteStrictUtf8() {
        assertEquals(ExchangeCodec25.MAX_BYTES,MAX_EXCHANGE_INPUT_BYTES25)
        val boundary=ByteArray(MAX_EXCHANGE_INPUT_BYTES25){65}
        assertEquals(boundary.size,readExchangeInput25(boundary.inputStream()).length)
        reject { readExchangeInput25((boundary+65.toByte()).inputStream()) }
        reject { readExchangeInput25(byteArrayOf(0xc3.toByte(),0x28).inputStream()) }
        assertTrue(fitsExchangeInput25("я".repeat(boundary.size/2)))
        assertFalse(fitsExchangeInput25("я".repeat(boundary.size/2)+"!"))
        assertFalse(fitsExchangeInput25(String(charArrayOf(0xd800.toChar()))))
        assertTrue(fitsExchangeInput25("🍎"))
        var consumed=0
        val stream=object:InputStream(){
            override fun read():Int{error("buffered only")}
            override fun read(b:ByteArray,off:Int,len:Int):Int{consumed+=len;return len}
        }
        reject {readExchangeInput25(stream,64)}
        assertEquals(65,consumed)
    }

    @Test fun claimedUnknownIdNotAutoMatchedEvenWithExactLabel() {
        val doc=v2("external",known.name)
        assertEquals(mapOf("external" to known.name),unresolvedImports25(doc,book))
        reject {prepareExchangeImport25(doc,book,emptyMap(),state,8,"fresh")}
        reject {prepareExchangeImport25(doc,book,mapOf("external" to "missing"),state,8,"fresh")}
        reject {prepareExchangeImport25(doc,book,mapOf("external" to known.id,"other" to known.id),state,8,"fresh")}
        val r=prepareExchangeImport25(doc,book,mapOf("external" to known.id),state,8,"fresh")
        val p=r.action as PreparedImport25.Program
        assertEquals(known.id,p.draft.active!!.days.single().slots.single().movementId)
        assertEquals(8L,p.expectedGeneration)
        assertEquals("fresh",p.draft.activeId)
        assertTrue(r.changes.any { it.op=='−' && "Lower" in it.en })
        assertTrue(r.changes.any { it.op=='↔' && "25.0" in it.en })
        assertTrue(r.changes.any { "RIR" in it.en });assertTrue(r.changes.any { "Mapping:" in it.en && "external" in it.en });assertTrue(r.changes.any { "previous schedule" in it.en })
        assertEquals(state.receipts,p.draft.receipts);assertEquals(state.calendars,p.draft.calendars)
        assertSame(previous,p.draft.ledgers["old"])
        // Dropping the preview (cancel) cannot change live storage or the passed-in snapshot.
        assertEquals(setOf("old"),state.ledgers.keys);assertEquals("old",state.activeId);assertEquals(3L,old.revision)
    }

    @Test fun collisionOrStaleGenerationNeverBuildsAReplacementForExistingObject() {
        reject {prepareExchangeImport25(v2(),book,emptyMap(),state,7,"new")}
        reject {prepareExchangeImport25(v2(),book,emptyMap(),state,8,"old")}
        assertEquals(old,state.active);assertEquals(8L,state.generation)
    }

    @Test fun hiddenIdMustBeMappedAndV1IdNeverBorrowsName() {
        val hidden=book.copy(hidden=setOf(known.id))
        assertTrue(known.id in unresolvedImports25(v2(),hidden))
        val legacy=ExchangeCodec25.decode("""{"version":1,"days":[{"title":"Day","items":[{"exercise":"${known.en}","movementId":"external","sets":1,"reps":8}]}]}""")
        assertEquals(setOf("external"),unresolvedImports25(legacy,book).keys)
    }

    @Test fun weekOnlyUnknownCannotSlipThroughBaseValidation() {
        val doc=v2()
        val original=ExchangeCodec25.encode(doc)
        val injected=original.dropLast(2)+""","weeks":[{"id":"wk","deload":false,"days":[{"id":"base","title":"Upper","slots":[{"id":"slot","exerciseId":"external","name":"Test","sets":[{"id":"row","reps":5,"warmup":false}]}]}]}]}}"""
        val withWeek=ExchangeCodec25.decode(injected)
        assertEquals(setOf("external"),unresolvedImports25(withWeek,book).keys)
        reject {prepareExchangeImport25(withWeek,book,emptyMap(),state,8,"fresh")}
    }

    @Test fun recipePreviewAddsFreshCopyWithUnknownMacrosLeavesProgramAlone() {
        val recipe=ExchangeCodec25.decode("""{"version":2,"type":"recipe","payload":{"id":"existing","title":"Oats","cookedGrams":100,"servings":2,"ingredients":[{"id":"test-ing","name":"Oats","grams":50,"energyKcal":100}]}}""")
        val result=prepareExchangeImport25(recipe,book,emptyMap(),state,8,"fresh")
        val saved=(result.action as PreparedImport25.Recipe).recipe
        assertEquals("fresh",saved.recipeId);assertEquals(0,saved.version);assertEquals(null,saved.ingredients.single().macros.proteinG)
        assertTrue(result.changes.all { it.op=='+' });assertTrue(result.changes.any { "?" in it.en })
        assertEquals("old",state.activeId)
    }
}
