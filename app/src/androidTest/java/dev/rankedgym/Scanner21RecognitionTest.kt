package dev.rankedgym

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Scanner21RecognitionTest {
    @Test fun bundledScannerDecodesRetailBarcodeAfterLocalCrop() {
        val code="3274080005003"
        val matrix=EAN13Writer().encode(code,BarcodeFormat.EAN_13,720,220)
        val raw=Bitmap.createBitmap(800,300,Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.WHITE)
        for(y in 0 until matrix.height) for(x in 0 until matrix.width) {
            if(matrix.get(x,y))raw.setPixel(x+40,y+40,Color.BLACK)
        }
        val image=ScannerCrop21(.02f,.08f,.98f,.92f).extract(raw)
        assertEquals(code,decodeBarcode21(image)?.printed)
        assertNull(decodeBarcode21(Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE) }))
    }

    @Test fun nativeOcrReadsBilingualLabelAndDimmedFixtureWithoutFileOrNetwork() = runBlocking {
        assumeTrue(ScannerOcr21.abiSupported())
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        fun label(back:Int,front:Int):Bitmap {
            val bmp=Bitmap.createBitmap(1300,560,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(bmp)
            canvas.drawColor(back)
            val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface=Typeface.create("sans-serif",Typeface.NORMAL);textSize=48f;color=front }
            for ((i,line) in listOf("Per 100 g","Energy 420 kJ 100 kcal","Белки 3,2 г","Жиры 0 г","Carbohydrate 11.0 g").withIndex()){
                canvas.drawText(line,65f,90f+i*95f,p)
            }
            return bmp
        }
        for((bg,ink) in listOf(Color.WHITE to Color.BLACK,Color.rgb(115,115,115) to Color.rgb(45,45,45))) {
            val photo=label(bg,ink)
            val cropped=ScannerCrop21(.02f,.02f,.97f,.95f).extract(photo)
            val data=requireNotNull(ScannerOcr21.read(context,cropped)) { "Bundled EN/RU recognizer unavailable" }
            assertTrue(data.original,data.original.contains("Energy",true))
            assertTrue(data.original,data.original.contains("Белки",true))
            val col=data.columns.single()
            assertEquals(LabelBasis21.PER_100_G,col.basis)
            val p=requireNotNull(col.values.getValue(LabelNutrient21.PROTEIN).amount)
            assertEquals(3.2,p,.01)
            assertEquals(100.0,requireNotNull(col.values.getValue(LabelNutrient21.ENERGY).amount),.01)
            // Short/poorly read lines may remain unknown. If OCR does return a number here it cannot be invented.
            col.values.getValue(LabelNutrient21.FAT).amount?.let { assertEquals(0.0,it,.01) }
        }
    }
}
