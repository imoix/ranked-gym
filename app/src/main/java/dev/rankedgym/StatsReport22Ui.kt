package dev.rankedgym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun StatsReportScreen22(
    state: State,
    meals: List<Meal20>,
    today: LocalDate,
    legacyZone: ZoneId,
    extras: StatsExtras22 = StatsExtras22(),
    close: () -> Unit,
    onSave: (StatsReportFile22) -> Unit,
) {
    val english = LocalEnglish.current
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf(StatsReportPeriod22.WEEK) }
    var anchor by rememberSaveable { mutableStateOf(today.toString()) }
    var from by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toString()) }
    var through by rememberSaveable { mutableStateOf(today.toString()) }
    // These switches are in-memory only and start private on each new report session.
    var filter by remember { mutableStateOf(StatsReportFilter22()) }
    var preview by remember { mutableStateOf<StatsReport22?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val anchorDay = parseReportDay22(anchor) ?: today
    val span = period.resolve(anchorDay, from, through)
        ?.takeIf { (it.from?.year ?: 0) in 1..9999 && (it.through?.year ?: 0) in 1..9999 }
    val tooLarge = tr("В отчёте слишком много данных. Выбери меньший период или меньше разделов.",
        "This report is too large. Choose a shorter period or fewer sections.")
    val previewError = tr("Не удалось построить отчёт. Попробуй ещё раз.", "Could not build the report. Try again.")
    val exportError = tr("Не удалось подготовить HTML.", "Could not prepare the HTML file.")
    val title = tr("Отчёты", "Reports")

    val doc = preview
    if (doc != null) {
        StatsReportPreview22(doc, saving, problem, edit = {
            preview = null
            problem = null
        }, save = {
            if (!saving) scope.launch {
                saving = true
                problem = null
                try {
                    onSave(withContext(Dispatchers.Default) { statsReportFile22(doc) })
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { problem = exportError }
                finally { saving = false }
            }
        })
        return
    }
    Sheet(title, close) {
        Txt(tr("Период отчёта", "Report period"), bold = true)
        WrapActions {
            for (choice in StatsReportPeriod22.entries) {
                Pill(choice.caption(english), choice == period) { if (!busy) period = choice }
            }
        }
        if (period == StatsReportPeriod22.CUSTOM) {
            Field(tr("Начало (ГГГГ-ММ-ДД)", "From (YYYY-MM-DD)"), from) { if (!busy) from = it }
            Field(tr("Конец (ГГГГ-ММ-ДД)", "Through (YYYY-MM-DD)"), through) { if (!busy) through = it }
            Txt(tr("Обе даты включены, не более пяти лет.", "Both dates are inclusive; up to five years."),
                13, Muted)
        } else {
            WrapActions {
                fun move(step: Long) {
                    if (!busy) {
                        val next = when (period) {
                            StatsReportPeriod22.WEEK -> anchorDay.plusWeeks(step)
                            StatsReportPeriod22.MONTH -> anchorDay.plusMonths(step)
                            StatsReportPeriod22.YEAR -> anchorDay.plusYears(step)
                            StatsReportPeriod22.CUSTOM -> anchorDay
                        }
                        if (next.year in 1..9999) anchor = next.toString()
                    }
                }
                Pill(tr("Предыдущий", "Previous")) { move(-1L) }
                Pill(tr("Сегодняшний период", "Current period"), anchorDay == today) { if (!busy) anchor = today.toString() }
                Pill(tr("Следующий", "Next")) { move(1L) }
            }
        }
        Txt(if (span != null) statsReportRange22(span, english)
            else tr("Исправь даты и проверь порядок.", "Check the dates and their order."), bold = true)

        Txt(tr("Разделы и фильтры", "Sections and filters"), bold = true)
        StatsReportToggle22(tr("Итоги тренировок", "Workout totals"), filter.diary, !busy) {
            filter = filter.copy(diary = it)
        }
        Txt(tr("Дополнительные графики тренировок", "Additional training charts"), 14, Muted)
        WrapActions {
            for (choice in StatsReportTraining22.entries) {
                Pill(if (english) choice.en else choice.ru, filter.training == choice) {
                    if (!busy) filter = filter.copy(training = choice)
                }
            }
        }
        Txt(tr("Приватные поля", "Private fields"), bold = true)
        StatsReportToggle22(tr("Замеры тела", "Body measurements"), filter.body, !busy) { filter = filter.copy(body = it) }
        StatsReportToggle22(tr("Питание и вода", "Nutrition and water"), filter.nutrition, !busy) {
            filter = filter.copy(nutrition = it)
        }
        StatsReportToggle22(tr("RP и восстановление", "RP and recovery"), filter.game, !busy) {
            filter = filter.copy(game = it)
        }
        StatsReportToggle22(tr("Названия тренировок и упражнений", "Workout and exercise names"),
            filter.names, !busy) { filter = filter.copy(names = it) }
        Txt(tr("В отчёт не попадут заметки, имена блюд, идентификаторы или профиль. Даты и выбранные данные попадут в файл.",
            "Notes, meal names, identifiers, and profile fields never appear. The file contains dates and selected data."),
            13, Muted)
        problem?.let { Txt(it, 14) }
        Primary(tr("Предпросмотр", "Preview"), span != null && filter.hasContent && !busy) {
            val chosenSpan = span ?: return@Primary
            val chosenFilter = filter
            val chosenPeriod = period
            scope.launch {
                problem = null
                busy = true
                try {
                    val draft = withContext(Dispatchers.Default) {
                        buildStatsReport22(state, meals, chosenPeriod, chosenSpan, legacyZone, english, chosenFilter, extras)
                    }
                    if (draft.canExport22()) preview = draft else problem = tooLarge
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { problem = previewError }
                finally { busy = false }
            }
        }
        if (busy) Txt(tr("Готовлю предпросмотр…", "Building preview…"), 14, Muted)
    }
}

@Composable
private fun StatsReportToggle22(label: String, selected: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = selected, onCheckedChange = change, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label })
        Txt(label, mod = Modifier.weight(1f))
    }
}

@Composable
private fun StatsReportPreview22(
    doc: StatsReport22,
    busy: Boolean,
    problem: String?,
    edit: () -> Unit,
    save: () -> Unit,
) {
    val en = doc.english
    fun word(ru: String, eng: String): String = if (en) eng else ru
    Dialog(onDismissRequest = { if (!busy) edit() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.92f).padding(12.dp)
                .background(CardBg, RoundedCornerShape(24.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Txt(word("Предпросмотр отчёта", "Report preview"), 21, bold = true)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Txt(doc.title22(), 18, bold = true)
                        Txt(doc.period.caption(en) + " · " + statsReportRange22(doc.span, en), 14, Muted)
                        Txt(word("Разделы: ", "Sections: ") + doc.selectionNames22().joinToString(", "), 14, Muted)
                        if (doc.usesLegacyDate) Txt(doc.legacyNote22(), 14, Muted)
                        if (doc.filter.game) Txt(doc.gameNote22(), 14, Muted)
                    }
                }
                if (doc.filter.diary) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Txt(doc.diaryTitle22(), 18, bold = true)
                            if (doc.diary.isEmpty()) Txt(doc.zeroRows22(), 14, Muted) else {
                                Txt(doc.diaryExplanation22(), 14, Muted)
                                doc.diaryValues22(doc.total).forEach { (label, value) -> Txt("$label: $value") }
                                doc.workSetPlot22()?.let { StatsReportChartPreview22(doc, doc.workSetTitle22(), it) }
                            }
                        }
                    }
                    items(doc.diary) { row ->
                        Panel {
                            Txt(statsReportDayText22(row.day, en) +
                                if (row.legacyDate) word(" (запасная зона)", " (fallback zone)") else "", bold = true)
                            doc.diaryValues22(row).forEach { (label, value) -> Txt("$label: $value", 14) }
                            row.names.forEach { Txt(it, 14, lines = Int.MAX_VALUE) }
                        }
                    }
                }
                if (doc.filter.training != StatsReportTraining22.NONE || doc.filter.body || doc.filter.nutrition || doc.filter.game) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Txt(word("Графики и записанные значения", "Charts and recorded values"), 18, bold = true)
                            if (doc.charts.isEmpty()) Txt(doc.zeroRows22(), 14, Muted)
                            else Txt(doc.chartExplanation22(), 14, Muted)
                        }
                    }
                    for (chart in doc.charts) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                val title = chart.title + " · " + chart.unit
                                val plot = remember(chart.points, doc.span) { statsReportPlot22(chart.points, doc.span) }
                                if (plot == null) Txt(title, bold = true, lines = Int.MAX_VALUE)
                                else StatsReportChartPreview22(doc, title, plot)
                            }
                        }
                        items(chart.points) { point ->
                            Txt(statsReportDayText22(point.day, en) + " · " + statsReportValue22(point, en), 14)
                        }
                    }
                }
            }
            problem?.let { Txt(it, 14) }
            Txt(word("Выбери папку на устройстве. Приложение файл не отправляет.",
                "Choose a folder on your device. The app does not send the file."), 13, Muted)
            WrapActions { Pill(word("К настройкам", "Back to settings")) { if (!busy) edit() } }
            Primary(word("Сохранить HTML", "Save HTML"), !busy, save)
        }
    }
}

@Composable
private fun StatsReportChartPreview22(doc: StatsReport22, title: String, plot: StatsReportPlot22) {
    Txt(title, bold = true, lines = Int.MAX_VALUE)
    val chartMuted26=Muted
    val chartAccent26=Accent
    Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = title }) {
        val inset = 6.dp.toPx()
        val left = inset
        val bottom = size.height - inset
        val w = (size.width - 2 * inset).coerceAtLeast(1f)
        val h = (size.height - 2 * inset).coerceAtLeast(1f)
        drawLine(chartMuted26, Offset(left, inset), Offset(left, bottom))
        drawLine(chartMuted26, Offset(left, bottom), Offset(left + w, bottom))
        plot.dots.forEach { dot ->
            val point = Offset(left + w * dot.x.toFloat(), bottom - h * dot.y.toFloat())
            if (dot.partial) drawCircle(chartAccent26, 3.dp.toPx(), point, style = Stroke(1.2.dp.toPx()))
            else drawCircle(chartAccent26, 3.dp.toPx(), point)
        }
    }
    Txt(statsReportRange22(doc.span, doc.english) + " · " +
        statsReportAmount22(plot.lower, doc.english) + " – " + statsReportAmount22(plot.upper, doc.english),
        13, Muted)
}
