package dev.rankedgym

import java.time.LocalDate
import org.junit.Test
import org.junit.Assert.*

class AccessDiagnostics26Test {
    @Test fun decimalsShareTheSameNumericMeaning(){
        assertEquals(12.875,readDecimalDraft26("12,875"))
        assertEquals(12.875,readDecimalDraft26("12.875"))
        assertEquals(0.5,readDecimalDraft26(",5"))
        for(s in listOf("",",",".")){assertTrue(isDecimalDraft26(s));assertNull(readDecimalDraft26(s))}
        for(s in listOf("-2","1,2.3","NaN","2e3","1 000","1,0000","0000000")){
            assertFalse(isDecimalDraft26(s));assertNull(readDecimalDraft26(s))
        }
    }
    @Test fun pluralCategoriesAndLocalDate(){
        for((n,t) in mapOf(0 to "0 подходов",1 to "1 подход",2 to "2 подхода",4 to "4 подхода",5 to "5 подходов",
            11 to "11 подходов",14 to "14 подходов",21 to "21 подход",104 to "104 подхода",114 to "114 подходов")){
            assertEquals(t,countLabel26(n,CountUnit26.SET,false))
        }
        assertEquals("1 day",countLabel26(1,CountUnit26.DAY,true))
        assertEquals("11 days",countLabel26(11,CountUnit26.DAY,true))
        val day=LocalDate.of(2026,12,27)
        assertTrue(localDate26(day,true).contains("Dec",ignoreCase=true))
        assertTrue(localDate26(day,false).contains("дек",ignoreCase=true))
        assertEquals("2026-12-27",day.toString())
    }
    @Test fun exportAllowlistIsExactAndNoIdentifiersCanBeRepresented(){
        val v=DiagnosticFacts26(26,AndroidSupportBand26.ANDROID_16_OR_LATER,DiagnosticTheme26.GLASS_SURFACES,false,true)
        assertEquals("ranked-gym-diagnostics=1\nappVersionCode=26\nandroidBand=ANDROID_16_OR_LATER\nsurfaces=GLASS_SURFACES\nreducedMotion=false\nbuttonHaptics=true\n",diagnosticText26(v))
        val inputs=setOf("PRIVATE_NAME","TOKEN_CANARY","PROFILE_ID_0123","FILE_URI","WATCH_HEALTH","WORKOUT_TITLE")
        for(band in AndroidSupportBand26.entries) for(surface in DiagnosticTheme26.entries)
            for(yes in listOf(false,true)) for(haptics in listOf(false,true)){
                val out=diagnosticText26(DiagnosticFacts26(26,band,surface,yes,haptics))
                assertFalse(inputs.any{it in out})
                assertEquals(6,out.lineSequence().filter{it.isNotEmpty()}.count())
            }
    }
    @Test fun apiBandsAreCoarse(){
        assertEquals(AndroidSupportBand26.ANDROID_14,androidBand26(34))
        assertEquals(AndroidSupportBand26.ANDROID_15,androidBand26(35))
        assertEquals(androidBand26(36),androidBand26(41))
    }
}