package dev.rankedgym

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private fun Bitmap.hasBodyTimelinePixels22():Boolean {
    val background=getPixel(3*width/100,3*height/100)
    val samples=20
    var shades=0
    for(y in 1 until samples) for(x in 1 until samples) {
        val pixel=getPixel(x*width/samples,y*height/samples)
        val difference=kotlin.math.abs(Color.red(pixel)-Color.red(background))+
            kotlin.math.abs(Color.green(pixel)-Color.green(background))+
            kotlin.math.abs(Color.blue(pixel)-Color.blue(background))
        if(difference>40) shades++
    }
    return shades>=12
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private suspend fun pixelCopyBody22(view:BodyView):Bitmap? {
    if(!view.isAttachedToWindow || !view.holder.surface.isValid || view.width<16 || view.height<16) return null
    val scale=(820f/maxOf(view.width,view.height)).coerceAtMost(1f)
    val frame=Bitmap.createBitmap(maxOf(16,(view.width*scale).toInt()),
        maxOf(16,(view.height*scale).toInt()),Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
        try {
            PixelCopy.request(view,frame,{ result ->
                if(result==PixelCopy.SUCCESS) continuation.resume(frame) { _, lost, _ -> lost?.recycle() }
                else {
                    frame.recycle()
                    continuation.resume(null)
                }
            },Handler(Looper.getMainLooper()))
        } catch(_:IllegalArgumentException) {
            frame.recycle()
            continuation.resume(null)
        }
    }
}

private suspend fun captureBody22(view:BodyView?):Bitmap? {
    if(view==null) return null
    // CPU submission may precede presentation on a SurfaceView. Bounded re-reads until real pixels.
    view.requestRender()
    delay(140)
    repeat(12) {
        val frame=pixelCopyBody22(view)
        if(frame!=null && frame.hasBodyTimelinePixels22()) return frame
        frame?.recycle()
        delay(90)
    }
    return null
}

internal data class BodyTimelineImage22(
    val bitmap:Bitmap,val withModels:Boolean,val includesMeasurements:Boolean,
    val dateA:java.time.LocalDate,val dateB:java.time.LocalDate,
)

internal suspend fun buildBodyTimelinePreview22(
    pair:BodyTimelinePair22,en:Boolean,includeMeasurements:Boolean,left:BodyView?,right:BodyView?,
):BodyTimelineImage22 = coroutineScope {
    val a=async { captureBody22(left) }
    val b=async { captureBody22(right) }
    val first=a.await()
    val second=b.await()
    try {
        buildBodyTimelineImage22(pair,en,includeMeasurements,first,second)
    } finally {
        first?.recycle()
        second?.recycle()
    }
}

private data class BodyTimelineImageRow22(
    val label:String,val a:String,val b:String,val delta:String,val source:String?=null,
)

internal suspend fun buildBodyTimelineImage22(
    pair:BodyTimelinePair22,en:Boolean,includeMeasurements:Boolean,left:Bitmap?=null,right:Bitmap?=null,
):BodyTimelineImage22 = withContext(Dispatchers.Default) {
    val rows=pair.rank.filter { it.muscle==null || it.before!=null || it.after!=null }.map {
        BodyTimelineImageRow22(timelineRankLabel22(it.muscle,en),timelineRp22(it.before),timelineRp22(it.after),
            timelineDeltaRp22(it.delta))
    }
    val measures=if(includeMeasurements) pair.measurements.map {
        val kind=it.key.kind
        val methods=listOfNotNull(it.a?.let { a -> "A: "+timelineMethod22(a,en) },
            it.b?.let { b -> "B: "+timelineMethod22(b,en) }).joinToString("  •  ")
        BodyTimelineImageRow22(timelineKey22(it.key,en),timelineReading22(it.a,kind,en),timelineReading22(it.b,kind,en),
            if(it.incompatible) timelineWord22(en,"Другой метод","Different method") else timelineDifference22(it.delta,kind,en),
            methods)
    } else emptyList()
    val models=left!=null && right!=null
    val modelHeight=if(models) 486 else 38
    val extras=if(models) 95 else 0
    val image=Bitmap.createBitmap(1080,282+modelHeight+rows.size*40+measures.size*60+extras,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(image)
    val bg=Color.rgb(14,14,24)
    val white=Color.rgb(248,248,255)
    val muted=Color.rgb(202,201,223)
    val accent=Color.rgb(212,207,255)
    val rule=Color.rgb(55,54,75)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    canvas.drawColor(bg)
    fun text(value:String,x:Float,y:Float,size:Float,color:Int=white,bold:Boolean=false,width:Float=1030f) {
        paint.color=color
        paint.typeface=Typeface.create("sans-serif",if(bold) Typeface.BOLD else Typeface.NORMAL)
        paint.textSize=size
        paint.textScaleX=1f
        val measured=paint.measureText(value)
        if(measured>width) paint.textScaleX=width/measured
        canvas.drawText(value,x,y,paint)
        paint.textScaleX=1f
    }
    fun line(y:Float) {
        paint.color=rule
        canvas.drawLine(35f,y,1045f,y,paint)
    }
    fun model(bitmap:Bitmap,x:Float,y:Float) {
        val scale=minOf(488f/bitmap.width,416f/bitmap.height)
        val width=bitmap.width*scale
        val height=bitmap.height*scale
        val ox=x+(488f-width)/2
        val oy=y+(416f-height)/2
        canvas.drawBitmap(bitmap,null,RectF(ox,oy,ox+width,oy+height),paint.apply { color=Color.WHITE })
    }
    text(timelineWord22(en,"Сравнение тела","Body comparison"),35f,65f,46f,bold=true)
    text("A · "+timelineDate22(pair.a.date,en)+"  ·  RP v${pair.a.formulaVersion}",35f,113f,29f,
        accent,width=490f)
    text("B · "+timelineDate22(pair.b.date,en)+"  ·  RP v${pair.b.formulaVersion}",535f,113f,29f,
        accent,width=490f)
    if(models) {
        model(checkNotNull(left),35f,141f)
        model(checkNotNull(right),535f,141f)
        text(timelineWord22(en,"Цвет показывает игровой ранг, а не форму тела.",
            "Colour shows game rank, not the shape of your body."),35f,585f,23f,muted)
    } else text(timelineWord22(en,"Статичный отчёт: два кадра 3D недоступны.",
        "Static report: two 3D frames are unavailable."),35f,152f,23f,muted)
    var y=147f+modelHeight
    fun headers(title:String) {
        text(title,35f,y,26f,accent,true,420f)
        text("A",490f,y,24f,accent,true)
        text("B",672f,y,24f,accent,true)
        text("B − A",854f,y,24f,accent,true,190f)
        line(y+10f)
        y+=44f
    }
    fun row(item:BodyTimelineImageRow22,height:Int) {
        text(item.label,35f,y,22f,width=430f)
        text(item.a,490f,y,22f,width=162f)
        text(item.b,672f,y,22f,width=162f)
        text(item.delta,854f,y,22f,width=190f)
        item.source?.let { text(it,35f,y+24f,17f,muted,width=1000f) }
        y+=height
    }
    headers(timelineWord22(en,"Игровой ранг","Game rank"))
    rows.forEach { row(it,40) }
    if(measures.isNotEmpty()) {
        headers(timelineWord22(en,"Дневник тела","Body journal"))
        measures.forEach { row(it,60) }
    } else {
        text(if(includeMeasurements) timelineWord22(en,"Нет замеров на выбранные даты.","No measurements on the selected dates.")
            else timelineWord22(en,"Личные замеры не включены.","Personal measurements are excluded."),
            35f,y,22f,muted)
        y+=33f
    }
    text(timelineWord22(en,"— нет данных или сопоставимой пары. B − A: второе значение минус первое.",
        "— missing or not comparable. B − A: second value minus first."),35f,y,20f,muted)
    if(!pair.sameRankVersion) {
        y+=23f
        text(timelineWord22(en,"Версии рейтинга различаются: дельты RP отключены.",
            "Rank formula versions differ: RP deltas are omitted."),35f,y,19f,muted)
    }
    if(models) {
        y+=27f
        text("Écorché — Charleeh & contributors • BodyParts3D © DBCLS • Z-Anatomy — Gauthier Kervyn",35f,y,17f,muted)
        text("3D render adapted by Ranked-gym • CC BY-SA 4.0 • creativecommons.org/licenses/by-sa/4.0/",35f,y+24f,17f,muted)
        text("github.com/Charleeh/ecorche/blob/main/ATTRIBUTION.md • BodyExplorer — Johan Bellander",35f,y+48f,17f,muted)
    }
    BodyTimelineImage22(image,models,includeMeasurements,pair.a.date,pair.b.date)
}

private val exportKey22=Regex("[0-9a-fA-F-]{36}")
private fun privateBodyFile22(context:Context,key:String):File {
    require(exportKey22.matches(key))
    return File(File(context.cacheDir,"body_timeline22"),"$key.png")
}

/** No shared-storage file until the user picks a destination. Cache survives a picker recreation. */
internal suspend fun stageBodyTimelineImage22(context:Context,key:String,bitmap:Bitmap) = withContext(Dispatchers.IO) {
    val file=privateBodyFile22(context,key)
    val folder=checkNotNull(file.parentFile)
    check(folder.isDirectory || folder.mkdirs())
    val obsolete=System.currentTimeMillis()-86_400_000L
    folder.listFiles().orEmpty().filter { it.isFile && it.extension=="png" && it.lastModified()<obsolete }
        .forEach { it.delete() }
    try {
        file.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) }
    } catch(e:Exception) {
        file.delete()
        throw e
    }
}

internal suspend fun finishBodyTimeline22(context:Context,key:String,uri:Uri?) = withContext(Dispatchers.IO) {
    val file=privateBodyFile22(context,key)
    try {
        if(uri!=null) {
            file.inputStream().use { input ->
                val stream=context.contentResolver.openOutputStream(uri,"w") ?: error("Cannot open selected destination")
                stream.use { out -> input.copyTo(out) }
            }
        }
    } finally { file.delete() }
}
