package dev.rankedgym

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun ScannerImage21(bitmap:Bitmap,region:ScannerCrop21?,description:String) {
    Box(Modifier.fillMaxWidth().height(215.dp)) {
        Image(bitmap.asImageBitmap(),description,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
        if(region!=null) Canvas(Modifier.fillMaxSize()) {
            val scale=minOf(size.width/bitmap.width,size.height/bitmap.height)
            val w=bitmap.width*scale; val h=bitmap.height*scale
            val x=(size.width-w)*.5f;val y=(size.height-h)*.5f
            val top=Offset(x+w*region.left,y+h*region.top)
            drawRect(Color.White,top,Size(w*(region.right-region.left),h*(region.bottom-region.top)),style=Stroke(2.dp.toPx()))
        }
    }
}

@Composable
internal fun ScannerCropEditor21(value:ScannerCrop21,change:(ScannerCrop21)->Unit) {
    val names=listOf(tr("Левый край","Left edge"),tr("Верхний край","Top edge"),
        tr("Правый край","Right edge"),tr("Нижний край","Bottom edge"))
    val values=listOf(value.left,value.top,value.right,value.bottom)
    (0..3).forEach { i ->
        val title=names[i]
        Txt(title,13,Muted)
        Slider(value=values[i],onValueChange={ f ->
            change(when(i) {
                0->value.copy(left=f.coerceAtMost(value.right-.12f))
                1->value.copy(top=f.coerceAtMost(value.bottom-.12f))
                2->value.copy(right=f.coerceAtLeast(value.left+.12f))
                else->value.copy(bottom=f.coerceAtLeast(value.top+.12f))
            })
        },modifier=Modifier.semantics {contentDescription=title})
    }
}
