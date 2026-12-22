package dev.rankedgym

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.content.ContentResolver
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val SCANNER_LONG_EDGE21=2200
private const val SCANNER_IMAGE_CAP21=20_000_000

data class ScannerCrop21(val left: Float=.03f, val top: Float=.03f,
                         val right: Float=.97f, val bottom: Float=.97f) {
    fun valid()=left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f &&
        right-left>=.12f && bottom-top>=.12f
    fun extract(bitmap: Bitmap): Bitmap {
        require(valid() && !bitmap.isRecycled)
        val x=(left*bitmap.width).toInt().coerceIn(0,bitmap.width-1)
        val y=(top*bitmap.height).toInt().coerceIn(0,bitmap.height-1)
        val w=((right-left)*bitmap.width).toInt().coerceIn(1,bitmap.width-x)
        val h=((bottom-top)*bitmap.height).toInt().coerceIn(1,bitmap.height-y)
        return Bitmap.createBitmap(bitmap,x,y,w,h)
    }
}

internal fun rotateScanner21(bitmap:Bitmap,degrees:Int):Bitmap =
    if(degrees%360==0) bitmap else Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,
        Matrix().also { it.postRotate(degrees.toFloat()) },true)

internal fun decodePicked21(resolver:ContentResolver,uri:Uri):Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { decoder, info, _ ->
        val long=maxOf(info.size.width,info.size.height)
        require(long in 1..30_000 && minOf(info.size.width,info.size.height)>0)
        val ratio=(SCANNER_LONG_EDGE21.toDouble()/long).coerceAtMost(1.0)
        decoder.setTargetSize((info.size.width*ratio).toInt().coerceAtLeast(1),
            (info.size.height*ratio).toInt().coerceAtLeast(1))
        decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired=false
    }

private fun decodeJpeg21(bytes:ByteArray,rotation:Int):Bitmap? {
    if(bytes.isEmpty() || bytes.size>SCANNER_IMAGE_CAP21)return null
    val h=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,h)
    val long=maxOf(h.outWidth,h.outHeight)
    if(long !in 1..30000 || minOf(h.outWidth,h.outHeight)<=0)return null
    var down=1
    while(long/down>SCANNER_LONG_EDGE21*2) down*=2
    val b=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=down }) ?: return null
    val edge=maxOf(b.width,b.height)
    val scaled=if(edge>SCANNER_LONG_EDGE21) Bitmap.createScaledBitmap(b,
        (b.width.toLong()*SCANNER_LONG_EDGE21/edge).toInt().coerceAtLeast(1),
        (b.height.toLong()*SCANNER_LONG_EDGE21/edge).toInt().coerceAtLeast(1),true) else b
    return rotateScanner21(scaled,rotation)
}

internal fun decodeBarcode21(bitmap:Bitmap):Barcode21? {
    val w=bitmap.width; val h=bitmap.height
    if(w<20 || h<10 || w.toLong()*h>SCANNER_LONG_EDGE21.toLong()*SCANNER_LONG_EDGE21) return null
    val pixels=IntArray(w*h)
    bitmap.getPixels(pixels,0,w,0,0,w,h)
    val base=RGBLuminanceSource(w,h,pixels)
    val hints=mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.EAN_8,BarcodeFormat.EAN_13,BarcodeFormat.UPC_A,
            BarcodeFormat.UPC_E,BarcodeFormat.ITF),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
    )
    val found=runCatching { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(base)),hints) }.getOrNull() ?: return null
    if(found.barcodeFormat==BarcodeFormat.ITF && found.text.length!=14) return null
    return if(found.barcodeFormat==BarcodeFormat.UPC_E) Barcode21.fromUpce(found.text) else Barcode21.parse(found.text)
}

/** In-app camera lifetime; it has no file or network output, only bounded stills in application memory. */
@Composable
internal fun ScannerCapture21(onPhoto:(Bitmap)->Unit) {
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    val deliver by rememberUpdatedState(onPhoto)
    val executor=remember(context){ContextCompat.getMainExecutor(context)}
    val view=remember(context){PreviewView(context).also { it.implementationMode=PreviewView.ImplementationMode.COMPATIBLE }}
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(true) }
    DisposableEffect(context,owner,view) {
        active=true
        val future=ProcessCameraProvider.getInstance(context)
        var provider:ProcessCameraProvider?=null
        var preview:Preview?=null
        var bound:ImageCapture?=null
        future.addListener({
            if(active) try {
                val p=future.get()
                val previewUse=Preview.Builder().build().also { it.surfaceProvider=view.surfaceProvider }
                val shot=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setTargetRotation(view.display?.rotation ?: Surface.ROTATION_0).build()
                p.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,previewUse,shot)
                provider=p; preview=previewUse; bound=shot; capture=shot
            } catch(_:Exception) { error=true }
        },executor)
        onDispose {
            active=false
            val p=provider
            val available=listOfNotNull(preview,bound)
            if(p!=null && available.isNotEmpty()) p.unbind(*available.toTypedArray())
        }
    }
    Column {
        AndroidView(factory={view},modifier=Modifier.fillMaxWidth().height(220.dp))
        if(error) Txt(tr("Камера недоступна. Можно ввести код или данные вручную.",
            "Camera unavailable. Enter the code or values manually."),14,Muted)
        Primary(tr("Снять кадр","Capture frame"),capture!=null && !busy) {
            val c=capture
            if(c!=null && !busy) {
                busy=true; error=false
                c.targetRotation=view.display?.rotation ?: Surface.ROTATION_0
                c.takePicture(executor,object:ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image:ImageProxy) {
                        val rot=image.imageInfo.rotationDegrees
                        val data=try {
                            val buf=image.planes.singleOrNull()?.buffer
                            if(buf!=null && buf.remaining() in 1..SCANNER_IMAGE_CAP21) ByteArray(buf.remaining()).also {buf.get(it)} else null
                        } finally {image.close()}
                        scope.launch {
                            val photo=data?.let { withContext(Dispatchers.Default) { decodeJpeg21(it,rot) } }
                            if(active) {
                                busy=false
                                if(photo==null)error=true else deliver(photo)
                            }
                        }
                    }
                    override fun onError(exception:ImageCaptureException) { if(active){ busy=false; error=true } }
                })
            }
        }
    }
}
