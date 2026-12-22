package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test

class Barcode21Test {
    @Test fun gtinNormalizationPreservesLeadingZerosAndEquivalentRepresentations() {
        val upca=requireNotNull(Barcode21.parse("0421-0000 5264"))
        val ean=requireNotNull(Barcode21.parse("0042100005264"))
        val ean8=requireNotNull(Barcode21.parse("96385074"))
        assertEquals("042100005264",upca.printed)
        assertEquals("00042100005264",upca.canonical14)
        assertEquals(upca.sourceId,ean.sourceId)
        assertEquals("00000096385074",ean8.canonical14)
        assertEquals(upca,Barcode21.fromUpce("04252614"))
    }

    @Test fun invalidAndUnknownCodesNeverTurnIntoProducts() {
        for (bad in listOf("3274080005004","00000000","a3274080005003","https://a/3274080005003","123","３２７４０８０００５００３"))
            assertNull(bad,Barcode21.parse(bad))
    }

    @Test fun aCameraOpeningCannotKeepSubmittingRepeatedOrDifferentFrames() {
        val gate=BarcodeFrameGate21()
        val c=requireNotNull(Barcode21.parse("3274080005003"))
        assertTrue(gate.accept(c))
        repeat(500){assertFalse(gate.accept(c))}
        assertFalse(gate.accept(requireNotNull(Barcode21.parse("96385074"))))
        assertTrue(BarcodeFrameGate21().accept(c))
    }
}
