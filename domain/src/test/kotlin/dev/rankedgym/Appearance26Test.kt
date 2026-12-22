package dev.rankedgym

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.math.roundToInt

class Appearance26Test {
    private fun composite(front:Int,back:Int,alpha:Double):Int {
        fun c(s:Int)=(((front ushr s and 255)*alpha+(back ushr s and 255)*(1-alpha)).roundToInt() shl s)
        return c(16) or c(8) or c(0)
    }
    @Test fun allThemeStatesMeetContrastIncludingWorstBackdropAndCardOpacity() {
        for(t in Theme26.entries) for(dark in listOf(false,true)) for(high in listOf(false,true)) {
            val p=t.palette(dark,high)
            // All three background circles drawn over the same pixel is the worst-case bound.
            var blurred=p.background
            listOf(.055,.05,.045).forEach {blurred=composite(p.accentText,blurred,it)}
            val surfaces=listOf(p.background,p.card,blurred,composite(p.card,blurred,.96))
            for(surface in surfaces) {
                for(fg in listOf(p.text,p.secondary,p.accentText))
                    assertTrue("$t text ${fg.toString(16)} on ${surface.toString(16)}", contrast26(fg,surface)>=4.5)
                for(nonText in listOf(p.focus,p.edge)) assertTrue("$t boundary",contrast26(nonText,surface)>=3)
            }
            assertEquals(0x181232,p.brand)
            assertTrue(contrast26(p.onBrand,p.brand)>=7.0)
        }
    }
    @Test fun glassFallsBackToSolidForPlatformAndUserAccessibilityChoices() {
        for(t in Theme26.entries) for(blur in listOf(false,true)) for(high in listOf(false,true)) for(requested in listOf(false,true))
            assertEquals(requested && blur && !high && t != Theme26.AMOLED, glass26(t,requested,blur,high))
        assertEquals(Theme26.LIGHT.palette(false),Theme26.SYSTEM.palette(false))
        assertEquals(Theme26.CARBON.palette(false),Theme26.SYSTEM.palette(true))
        assertEquals(0,Theme26.AMOLED.palette(true).background)
    }
    @Test fun allBlocksCanHideWhileStartRemainsOutsideLayoutAndResetIsPredictable() {
        val b=Block26.BODY
        val reordered=Layout26().move(b,-1).move(b,-1)
        assertEquals(listOf(b,Block26.RANK,Block26.SERIES),reordered.visible)
        assertEquals(reordered,reordered.move(b,-1))
        val hidden=reordered.toggle(b)
        assertEquals(listOf(Block26.RANK,Block26.SERIES),hidden.visible)
        assertEquals(reordered,hidden.toggle(b))
        assertTrue(Block26.entries.fold(reordered){v,k->v.toggle(k)}.visible.isEmpty())
        assertEquals(listOf("rank","series","body"),Layout26().visible.map{it.id})
        assertThrows(IllegalArgumentException::class.java){Layout26(listOf(b,b,Block26.RANK))}
    }
    @Test fun localeAndUnitsFollowChosenLanguageNotSystem() {
        assertEquals("62,5 кг",Units26.weight(62.5,false));assertEquals("62.5 kg",Units26.weight(62.5,true))
        assertEquals("172,3 см",Units26.length(172.3,false));assertEquals("172.3 cm",Units26.length(172.3,true))
        assertEquals("1 блок",Units26.blocks(1,false));assertEquals("2 блока",Units26.blocks(2,false))
        assertEquals("11 блоков",Units26.blocks(11,false));assertEquals("21 блок",Units26.blocks(21,false))
        assertEquals("1 block",Units26.blocks(1,true));assertEquals("2 blocks",Units26.blocks(2,true))
        val d=LocalDate.of(2026,6,3);assertNotEquals(Units26.date(d,true),Units26.date(d,false))
    }
}
