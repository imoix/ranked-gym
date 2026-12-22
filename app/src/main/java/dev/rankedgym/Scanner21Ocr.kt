package dev.rankedgym

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.tesseract.global.tesseract.*

/** This backend never receives a URI, creates a temporary image, or uses the network. */
internal object ScannerOcr21 {
    private val pinned = mapOf(
        "eng.traineddata" to "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
        "rus.traineddata" to "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225",
    )
    fun abiSupported():Boolean = android.os.Process.is64Bit() && Build.SUPPORTED_ABIS.any { it in setOf("arm64-v8a","x86_64") }
    private fun hash(file:File):String {
        val d=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { src -> ByteArray(65536).let { b ->
            while(true) { val n=src.read(b); if(n<0)break; d.update(b,0,n) }
        } }
        return d.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    @Synchronized private fun models(context:Context): File {
        val dir=File(context.noBackupFilesDir,"label21-4.1.0/tessdata")
        check(dir.isDirectory || dir.mkdirs())
        for((name,digest) in pinned) {
            val dest=File(dir,name)
            if(!dest.isFile || hash(dest)!=digest) {
                val tmp=File(dir,name+".tmp")
                try {
                    context.assets.open("label21/tessdata/"+name).use { input ->
                        tmp.outputStream().use { output -> input.copyTo(output) }
                    }
                    check(hash(tmp)==digest)
                    check(tmp.renameTo(dest))
                } finally { tmp.delete() }
            }
        }
        return dir
    }

    suspend fun read(context: Context, bitmap: Bitmap):LabelRead21? = withContext(Dispatchers.IO) {
        if(!abiSupported()) return@withContext null
        try { recognize(models(context.applicationContext),bitmap) }
        catch(_:LinkageError) { null }
        catch(_:Exception) { null }
    }

    /** Contrast normalization stays in bounded grayscale bytes; intentionally avoids overwriting the source photo. */
    private fun pixels(bitmap:Bitmap):ByteArray {
        val w=bitmap.width; val h=bitmap.height
        require(w in 1..SCANNER_LONG_EDGE21 && h in 1..SCANNER_LONG_EDGE21)
        val rgba=IntArray(w*h)
        bitmap.getPixels(rgba,0,w,0,0,w,h)
        val counts=IntArray(256)
        val gray=ByteArray(w*h)
        for (i in rgba.indices) {
            val p=rgba[i]
            val a=p ushr 24
            val l=((p shr 16 and 255)*77+(p shr 8 and 255)*150+(p and 255)*29) shr 8
            val white=(a*l+(255-a)*255)/255
            gray[i]=white.toByte()
            counts[white]++
        }
        fun percentile(index:Int):Int {
            var sum=0
            for (i in counts.indices) {sum+=counts[i];if(sum>=index)return i}
            return 255
        }
        val low=percentile((gray.size*.015).toInt().coerceAtLeast(1))
        val high=percentile((gray.size*.985).toInt().coerceAtLeast(1))
        if(high-low in 22..210) for(i in gray.indices) {
            gray[i]=(((gray[i].toInt() and 255)-low)*255/(high-low)).coerceIn(0,255).toByte()
        }
        return gray
    }

    private fun recognize(dir:File,image:Bitmap): LabelRead21? {
        val gray=pixels(image)
        val api=TessBaseAPICreate()
        if(api.isNull) return null
        try {
            if(TessBaseAPIInit3(api,dir.absolutePath,"eng+rus")!=0)return null
            TessBaseAPISetPageSegMode(api,PSM_SPARSE_TEXT)
            TessBaseAPISetVariable(api,"preserve_interword_spaces","1")
            BytePointer(*gray).use { buffer ->
                TessBaseAPISetImage(api,buffer,image.width,image.height,1,image.width)
                TessBaseAPISetSourceResolution(api,240)
                if(TessBaseAPIRecognize(api,null)!=0)return null
                val data=TessBaseAPIGetTsvText(api,0)
                if(data.isNull)return null
                try {
                    val words=Label21.wordsFromTsv(data.string)
                    if(words.isEmpty())return null
                    return Label21.parse(words)
                } finally { TessDeleteText(data) }
            }
        } finally { TessBaseAPIDelete(api) }
    }
}
