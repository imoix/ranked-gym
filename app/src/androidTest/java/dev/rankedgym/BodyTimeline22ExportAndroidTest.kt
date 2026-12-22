package dev.rankedgym

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Generates only in-memory PNG bytes using synthetic records; no user DB, SAF or external writes. */
class BodyTimeline22ExportAndroidTest {
    @Test fun staticPreviewSurvivesNoGlesAndPrivateReadingsRequireOptIn() = runBlocking<Unit> {
        val a=LocalDate.of(2024,2,29)
        val b=a.plusDays(1)
        val rows=listOf(
            BodyMeasurement14("one","WAIST",null,a.toString(),75.0,"CM","MANUAL","MANUAL",1,1),
            BodyMeasurement14("two","WAIST",null,b.toString(),76.0,"CM","MANUAL","MANUAL",1,2),
        )
        val pair=buildBodyTimeline22(a,b,emptyList(),RankPolicy13(),rows)
        val hidden=buildBodyTimelineImage22(pair,true,false)
        val visible=buildBodyTimelineImage22(pair,true,true)
        try {
            assertFalse(hidden.withModels)
            assertFalse(hidden.includesMeasurements)
            assertTrue(visible.includesMeasurements)
            assertEquals(a,hidden.dateA)
            assertEquals(b,hidden.dateB)
            assertTrue(visible.bitmap.height>hidden.bitmap.height)
            val bytes=ByteArrayOutputStream().use {
                assertTrue(hidden.bitmap.compress(Bitmap.CompressFormat.PNG,100,it))
                it.toByteArray()
            }
            assertArrayEquals(byteArrayOf(-119,80,78,71,13,10,26,10),bytes.copyOf(8))
            val restored=checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size))
            try {
                assertEquals(1080,restored.width)
                assertEquals(hidden.bitmap.height,restored.height)
                assertTrue((50..400 step 5).any { x ->
                    (25..170 step 3).any { y -> Color.red(restored.getPixel(x,y))>120 }
                }) // Visible static headings when there is no 3D.
            } finally { restored.recycle() }
        } finally { hidden.bitmap.recycle(); visible.bitmap.recycle() }
    }

    @Test fun emitsTwoPositionsOnlyWhenBothFramesArePresent() = runBlocking<Unit> {
        val day=LocalDate.of(2024,2,29)
        val pair=buildBodyTimeline22(day,day,emptyList(),RankPolicy13(),emptyList())
        val left=Bitmap.createBitmap(160,260,Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.RED) }
        val right=Bitmap.createBitmap(160,260,Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.BLUE) }
        val paired=buildBodyTimelineImage22(pair,false,false,left,right)
        val incomplete=buildBodyTimelineImage22(pair,false,false,left,null)
        try {
            assertTrue(paired.withModels)
            assertFalse(incomplete.withModels)
            assertEquals(Color.RED,paired.bitmap.getPixel(285,350))
            assertEquals(Color.BLUE,paired.bitmap.getPixel(790,350))
            assertNotEquals(Color.RED,incomplete.bitmap.getPixel(285,200))
        } finally { left.recycle(); right.recycle(); paired.bitmap.recycle(); incomplete.bitmap.recycle() }
    }
}