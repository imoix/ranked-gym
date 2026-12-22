package dev.rankedgym

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import java.time.*
import kotlin.math.*

@Composable
fun CurlDemo(close: () -> Unit) {
    var playing by remember { mutableStateOf(true) }
    var phase by remember { mutableFloatStateOf(0f) }
    var speed by remember { mutableFloatStateOf(1f) }
    var one by remember { mutableStateOf(false) }
    LaunchedEffect(playing, speed) {
        var last = 0L
        while (playing) withFrameNanos { t ->
            if (last > 0) phase = (phase + (t - last) * speed / 4_000_000_000f) % 1f
            last = t
        }
    }
    Sheet(tr("Сгибание рук", "Biceps curl"), close) {
        Box(
            Modifier.fillMaxWidth().height(328.dp).clip(RoundedCornerShape(18.dp)).background(Ink)
        ) {
            AndroidView(
                factory = { c -> BodyView(c) },
                modifier = Modifier.fillMaxSize(),
                update = {
                    it.paint(PaintState(1, Muscle.BICEPS))
                    it.flex((1f - cos(phase * 2f * PI.toFloat())) * .5f, one)
                },
            )
        }
        Slider(
            value = phase,
            onValueChange = {
                playing = false
                phase = it
            },
        )
        Strip {
            Pill(if (playing) tr("Пауза", "Pause") else tr("Старт", "Play"), true) {
                playing = !playing
            }
            Pill(if (speed == 1f) "1×" else "0.5×") { speed = if (speed == 1f) .5f else 1f }
            Pill(if (one) tr("Одна рука", "One arm") else tr("Обе руки", "Both arms")) {
                one = !one
            }
        }
        Txt(
            tr(
                "Схема движения без гантелей. Поверни модель, чтобы посмотреть сбоку.",
                "Movement study without dumbbells. Rotate for a side view.",
            ),
            13,
            Accent,
        )
        Txt(
            tr(
                "Держи ладони вверх, кисти ровно, локти близко к корпусу. Плавно согни руки и медленно опусти. Избегай раскачки.",
                "Keep palms up, wrists straight and elbows near your sides. Bend and lower smoothly without swinging.",
            ),
            14,
        )
        Txt(tr("Источник техники · Mayo Clinic", "Technique source · Mayo Clinic"), 12, Muted)
    }
}
