package dev.rankedgym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Use inside the Stats page. No mutations, second diary, automatic sharing, or background sync. */
@Composable
fun StatsCharts22Route(
    state: State,
    meals: List<Meal20>,
    span: StatsSpan22,
    legacyZone: ZoneId,
    extras: StatsExtras22 = StatsExtras22(),
    onSource: ((StatsSource22) -> Unit)? = null,
    canOpenSource: (StatsSource22) -> Boolean = { true },
) {
    val request = remember(state, meals, span, legacyZone, extras) { Any() }
    val loaded by produceState<Pair<Any, List<StatsTrack22>>?>(null, request) {
        val tracks = withContext(Dispatchers.Default) { buildStatsCharts22(state, meals, span, legacyZone, extras) }
        value = request to tracks
    }
    val tracks = loaded?.takeIf { it.first === request }?.second
    if (tracks == null) Txt(tr("Собираю данные дневника…", "Loading diary data…"), 14, Muted)
    else StatsCharts22(tracks, span, onSource, canOpenSource)
}

@Composable
fun StatsCharts22(
    tracks: List<StatsTrack22>,
    span: StatsSpan22,
    onSource: ((StatsSource22) -> Unit)? = null,
    canOpenSource: (StatsSource22) -> Boolean = { true },
) {
    val available = remember(tracks) { tracks.map { it.metric }.distinct().sortedBy { it.ordinal } }
    val english = LocalEnglish.current
    var metricId by rememberSaveable { mutableStateOf<String?>(null) }
    val metric = available.firstOrNull { it.name == metricId } ?: available.firstOrNull()
    if (metric == null) {
        Txt(tr("За этот период нет записей для графиков.", "No recorded values for this period."), 14, Muted)
        return
    }
    var query by rememberSaveable(metric.name) { mutableStateOf("") }
    var count by rememberSaveable(metric.name, query) { mutableIntStateOf(8) }
    var chosenId by rememberSaveable(metric.name) { mutableStateOf<String?>(null) }
    val candidates = remember(tracks, metric, query) {
        val q = query.trim()
        tracks.filter { t -> t.metric == metric && (q.isEmpty() ||
            t.titleRu.contains(q, ignoreCase = true) || t.titleEn.contains(q, ignoreCase = true)) }
    }
    val track = candidates.firstOrNull { it.id == chosenId } ?: candidates.firstOrNull()
    WrapActions {
        available.forEach { m -> Pill(tr(m.ru, m.en), m == metric) { metricId = m.name } }
    }
    if (tracks.count { it.metric == metric } > 4) Field(tr("Найти ряд", "Find series"), query) { query = it.take(120) }
    if (candidates.size > 1) {
        Txt(tr("Выбери ряд", "Select series"), 14, Muted)
        WrapActions {
            candidates.take(count).forEach { t ->
                Pill(if (english) t.titleEn else t.titleRu, t.id == track?.id) { chosenId = t.id }
            }
        }
        if (candidates.size > count) Pill(tr("Ещё ряды", "More series")) { count += 8 }
    }
    if (track == null) {
        Txt(tr("Подходящих рядов нет.", "No matching series."), 14, Muted)
        return
    }

    val locale = if (english) Locale.ENGLISH else Locale.forLanguageTag("ru")
    val number = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3 } }
    val date = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val unit = tr(track.unit.ru, track.unit.en)
    fun caption(p: StatsPoint22): String {
        val v = p.value ?: return if (english) "No data" else "Нет данных"
        val n = if (v > 0 && v < .001) "<" + number.format(.001) else number.format(v)
        val label = "$n $unit"
        return if (!p.partial) label else (if (english) "Known subtotal: " else "Известный подытог: ") + label
    }

    val visible = remember(track, span) {
        track.points.filter { it.day in span }.sortedWith(compareByDescending<StatsPoint22> { it.day }.thenBy { it.id })
    }
    val plot = remember(track, span) { statsPlot22(track, span) }
    var tableOnly by rememberSaveable(track.id) { mutableStateOf(false) }
    var selection by rememberSaveable(track.id) { mutableStateOf<String?>(null) }
    var limit by rememberSaveable(track.id, span.from?.toEpochDay(), span.through?.toEpochDay()) { mutableIntStateOf(24) }
    val selected = visible.firstOrNull { it.id == selection }

    Panel {
        Txt(tr(track.titleRu, track.titleEn), 17, bold = true)
        when (metric) {
            StatsMetric22.RECOVERY -> Txt(tr("Игровая оценка, не совет о нагрузке.", "Game estimate, not training advice."), 13, Muted)
            StatsMetric22.MUSCLE_SETS -> Txt(tr("Вес каждого подхода берётся из сохранённого вклада мышцы.", "Each set uses the saved muscle share."), 13, Muted)
            StatsMetric22.ESTIMATED_STRENGTH -> Txt(tr("Расчётный 1ПМ, не измеренный максимум.", "Estimated 1RM, not a measured max."), 13, Muted)
            else -> Unit
        }
        WrapActions {
            Pill(tr("График", "Chart"), !tableOnly) { tableOnly = false }
            Pill(tr("Таблица", "Table"), tableOnly) { tableOnly = true }
        }
        if (!tableOnly) {
            when {
                plot == null -> Txt(tr("Нет известных чисел. Проверь источники в таблице.", "No known numbers. See the table for sources."), 14, Muted)
                else -> {
                    val description = tr("График записей. Для доступной версии открой таблицу.",
                        "Recorded values chart. Open the table for an accessible alternative.")
                    PairLine(tr("Шкала", "Scale"), number.format(plot.lower) + "…"
                        + number.format(plot.upper) + " " + unit)
                    StatsCanvas22(plot, selected?.id, description) { selection = it.id }
                    val first = span.from ?: plot.marks.first().point.day
                    val last = span.through ?: plot.marks.last().point.day
                    PairLine(date.format(first), date.format(last))
                    if (plot.marks.size == 1) Txt(tr(
                        "Есть одна точка. Она не показывает тенденцию.",
                        "One recorded point does not show a trend.",
                    ), 13, Muted)
                    if (visible.any { it.partial && it.value != null }) Txt(tr(
                        "Незакрашенные точки — известные подытоги. Дни без чисел не рисуются.",
                        "Hollow dots show known subtotals. Days without numbers are not plotted.",
                    ), 13, Muted)
                }
            }
        }
        if (tableOnly) {
            visible.take(limit).forEach { point ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { selection = point.id }.padding(vertical = 7.dp)) {
                    PairLine(date.format(point.day), caption(point), selection == point.id)
                }
            }
            if (visible.size > limit) Pill(tr("Ещё записи", "More entries")) { limit += 24 }
        }
        if (selected != null) {
            Txt(date.format(selected.day) + " · " + caption(selected), 15, bold = true)
            Txt(tr("Записи-источники", "Source records"), 14, Muted)
            var shown by rememberSaveable(track.id, selected.id) { mutableIntStateOf(12) }
            selected.sources.take(shown).forEach { source ->
                Txt(tr(source.titleRu, source.titleEn), 14, bold = true)
                Txt(listOfNotNull(date.format(source.day), tr(source.detailRu.orEmpty(), source.detailEn.orEmpty())
                    .takeIf { it.isNotBlank() }).joinToString(" · "), 13, Muted)
                if (onSource != null && canOpenSource(source)) Pill(tr("Открыть запись", "Open record")) { onSource(source) }
            }
            if (selected.sources.size > shown) Pill(tr("Ещё источники", "More sources")) { shown += 12 }
        }
    }
}

@Composable
private fun StatsCanvas22(plot: StatsPlot22, selected: String?, content: String, select: (StatsPoint22) -> Unit) {
    val chartWhite26=White
    val chartAccent26=Accent
    Canvas(Modifier.fillMaxWidth().height(218.dp).semantics { contentDescription = content }
        .pointerInput(plot, select) {
            detectTapGestures { position ->
                val pad = min(16.dp.toPx(), size.width / 5f)
                val nearest = plot.marks.minByOrNull { m ->
                    (posStats22(m, size.width.toFloat(), size.height.toFloat(), pad) - position).getDistanceSquared()
                }
                if (nearest != null && (posStats22(nearest, size.width.toFloat(), size.height.toFloat(), pad) -
                    position).getDistanceSquared() <= 28.dp.toPx().let { it * it }) select(nearest.point)
            }
        }) {
        val pad = min(16.dp.toPx(), size.width / 5f)
        for (i in 0..4) {
            val y = pad + i / 4f * (size.height - 2 * pad)
            drawLine(chartWhite26.copy(alpha = .2f), Offset(pad, y), Offset(size.width - pad, y), 1.dp.toPx())
        }
        for ((a, b) in plot.segments) {
            drawLine(chartAccent26.copy(alpha = .66f), posStats22(a, size.width, size.height, pad),
                posStats22(b, size.width, size.height, pad), 1.6.dp.toPx())
        }
        for (mark in plot.marks) {
            val position = posStats22(mark, size.width, size.height, pad)
            if (mark.point.partial)
                drawCircle(chartAccent26, 4.5.dp.toPx(), position, style = Stroke(1.8.dp.toPx()))
            else drawCircle(chartAccent26, 4.2.dp.toPx(), position)
            if (mark.point.id == selected) drawCircle(chartWhite26, 8.dp.toPx(), position, style = Stroke(1.6.dp.toPx()))
        }
    }
}

private fun posStats22(mark: StatsMark22, width: Float, height: Float, pad: Float) =
    Offset(pad + mark.x * (width - 2f * pad), pad + (1f - mark.y) * (height - 2f * pad))