package dev.rankedgym

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WorkoutReportContent16(
    val title: String,
    val date: String,
    val duration: String,
    val sets: String,
    val records: List<String>,
    val muscles: List<String>,
    val notes: String? = null,
)

data class ReportSelection16(
    val duration: Boolean = true, val sets: Boolean = true,
    val records: Boolean = true, val muscles: Boolean = true, val notes: Boolean = false,
)

internal fun reportLines16(c: WorkoutReportContent16, s: ReportSelection16, labels: List<String>): List<String> = buildList {
    require(labels.size == 6)
    add(c.title.take(100)); add(c.date.take(80))
    if (s.duration) add(labels[0] + " · " + c.duration)
    if (s.sets) add(labels[1] + " · " + c.sets)
    if (s.records && c.records.isNotEmpty()) {
        add(labels[2]); addAll(c.records.take(60))
        if (c.records.size > 60) add(labels[5] + " " + (c.records.size - 60))
    }
    if (s.muscles && c.muscles.isNotEmpty()) { add(labels[3]); addAll(c.muscles.take(20)) }
    if (s.notes && !c.notes.isNullOrBlank()) { add(labels[4]); add(c.notes.take(1500)) }
}

private fun imageReport16(lines: List<String>): Bitmap {
    val width = 760
    val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(250, 250, 255); textSize = 25f }
    val heading = TextPaint(p).apply { textSize = 42f; isFakeBoldText = true }
    val blocks = lines.mapIndexed { index, text ->
        StaticLayout.Builder.obtain(text.take(1500), 0, text.length.coerceAtMost(1500), if (index == 0) heading else p, width - 96)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1f).setIncludePad(true).build()
    }
    val h = (110 + blocks.sumOf { it.height + 17 }).coerceAtLeast(340)
    val image = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(image)
    c.drawColor(Color.rgb(9,9,9))
    val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(24,18,50) }
    c.drawRect(0f, 0f, width.toFloat(), 28f, accent)
    var y = 56f
    blocks.forEach { block -> c.save(); c.translate(48f, y); block.draw(c); c.restore(); y += block.height + 17 }
    return image
}

@Composable
fun WorkoutReportPreview16(content: WorkoutReportContent16, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var duration by rememberSaveable { mutableStateOf(true) }
    var sets by rememberSaveable { mutableStateOf(true) }
    var records by rememberSaveable { mutableStateOf(true) }
    var muscles by rememberSaveable { mutableStateOf(true) }
    var notes by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val labels = listOf(tr("Длительность","Duration"),tr("Подходы","Sets"),tr("Рекорды","Records"),
        tr("Нагрузка по мышцам","Muscle load"),tr("Заметка","Note"),tr("Ещё", "More"))
    val lines = reportLines16(content, ReportSelection16(duration,sets,records,muscles,notes), labels)
    val snapshot by produceState<Bitmap?>(null, lines) {
        value = null
        value = withContext(Dispatchers.Default) { imageReport16(lines) }
    }
    val success = tr("PNG сохранён", "PNG saved")
    val failure = tr("Не удалось сохранить PNG", "Could not save PNG")
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val exact = snapshot
        if (uri != null && exact != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    check(context.contentResolver.openOutputStream(uri, "wt")?.use {
                        exact.compress(Bitmap.CompressFormat.PNG, 100, it)
                    } == true)
                }
                status = success
            } catch (cancel:CancellationException) { throw cancel }
            catch (_:Exception) { status = failure }
            finally { busy = false }
        }
    }
    Sheet(tr("Предпросмотр отчёта", "Workout report preview"), close) {
        WrapActions {
            Pill(labels[0],duration) { duration = !duration }
            Pill(labels[1],sets) { sets = !sets }
            if (content.records.isNotEmpty()) Pill(labels[2],records) { records = !records }
            if (content.muscles.isNotEmpty()) Pill(labels[3],muscles) { muscles = !muscles }
            if (!content.notes.isNullOrBlank()) Pill(labels[4],notes) { notes = !notes }
        }
        snapshot?.let {
            Image(it.asImageBitmap(),tr("Предпросмотр PNG", "PNG preview"),
                Modifier.fillMaxWidth().heightIn(max=780.dp), contentScale = ContentScale.Fit)
        }
        Primary(tr("Сохранить PNG","Save PNG"), snapshot != null && !busy) {
            launcher.launch("Ranked-gym-workout.png")
        }
        status?.let { Txt(it, 14, Muted) }
    }
}
