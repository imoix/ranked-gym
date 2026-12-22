package dev.rankedgym

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun CreateMovement(
    seed: String,
    source: Movement?,
    close: () -> Unit,
    created: (Movement) -> Unit,
) {
    val book = LocalBook.current
    val prefs = LocalContext.current.prefs()
    var name by rememberSaveable { mutableStateOf(seed) }
    var english by rememberSaveable { mutableStateOf("") }
    val latestSource = source?.let { book.resolve(it.id) ?: it }
    var muscle by remember { mutableStateOf(latestSource?.muscle ?: Muscle.CHEST) }
    var gear by remember { mutableStateOf(latestSource?.equipment ?: "W") }
    Sheet(tr("Своё упражнение", "New exercise"), close) {
        Field(tr("Название", "Name"), name) { name = it }
        Field(tr("Английское название (необязательно)", "English name (optional)"), english) { english = it }
        val duplicate = (name.isNotBlank() && !book.labelAvailable(name.trim())) ||
            (english.isNotBlank() && !book.labelAvailable(english.trim()))
        if (duplicate) Txt(tr("Такое название уже есть", "Name already in use"), 14, Accent)
        Txt(tr("Оборудование", "Equipment"), 16, bold = true)
        WrapActions {
            listOf("W", "B", "M", "C", "R", "D", "S", "P").forEach { code ->
                val title =
                    when (code) {
                        "D" -> tr("Гантели · руки", "Dumbbells · arms")
                        "S" -> tr("Одна гантель", "Single dumbbell")
                        "P" -> tr("Пара гантелей", "Dumbbell pair")
                        else -> gearTitle(code)
                    }
                Pill(title, gear == code) { gear = code }
            }
        }
        Txt(tr("Основная мышца", "Primary muscle"), 16, bold = true)
        WrapActions { Muscle.entries.forEach { m -> Pill(m.label(), m == muscle) { muscle = m } } }
        Primary(
            tr("Сохранить", "Save"),
            name.isNotBlank() && !duplicate && name.none { it.isISOControl() },
        ) {
            val seedVersion = source?.let { book.revision(it.id) }?.takeIf { it.muscle == muscle }
            val entry = PersonalMove(name.trim(), muscle, gear, english = english.trim().ifBlank { null },
                factors = seedVersion?.factors.orEmpty(), subgroupFactors = seedVersion?.subgroupFactors.orEmpty())
            val latest = prefs.book()
            prefs.updateBook(latest.copy(custom = latest.custom + entry))
            created(entry.asMovement())
        }
    }
}

@Composable
fun ProgressCard(m: Movement, close: () -> Unit, copy: () -> Unit) {
    val book = LocalBook.current
    val state = LocalJournal.current
    val prefs = LocalContext.current.prefs()
    var showRecords by remember { mutableStateOf(false) }
    if (showRecords) RecordLog(state, m) { showRecords = false }
    val active = book.resolve(m.id) ?: m
    var techniqueOpen19 by remember { mutableStateOf(false) }
    if (techniqueOpen19) TechniqueAtlasWithPilot19(active) { techniqueOpen19=false }
    val days = remember(state, m, book) { state.progress(m, book) }
    val hidden = m.id in book.hidden
    val starred = m.id in book.stars
    val maxima =
        remember(days) {
            days.mapNotNull { it.second.mapNotNull { e -> e.estimate() }.maxOrNull() }.reversed()
        }
    Sheet(active.label(), close) {
        Txt(active.muscle.label() + " · " + gearTitle(active.gear), 15, Muted)
        CatalogVersionActions15(active)
        Pill(tr("Техника движения","Exercise technique"),true) { techniqueOpen19=true }
        WrapActions {
            Pill(
                if (starred) tr("В избранном", "Favorite") else tr("В избранное", "Favorite"),
                starred,
            ) {
                prefs.updateBook(
                    book.copy(stars = if (starred) book.stars - m.id else book.stars + m.id)
                )
            }
            TextButton({
                val latest = prefs.book()
                prefs.updateBook(latest.copy(hidden = if (hidden) latest.hidden - m.id else latest.hidden + m.id))
                close()
            }, Modifier.testTag("catalog15:exclude")) {
                Txt(if (hidden) tr("Вернуть", "Show again") else tr("Исключить", "Exclude"), 14, Accent)
            }
            Pill(tr("Создать копию", "Duplicate")) { copy() }
            Pill(tr("Рекорды", "Records")) { showRecords = true }
        }
        if (hidden)
            Txt(
                tr(
                    "Скрыто из подсказок. История сохранена.",
                    "Hidden from suggestions. History is preserved.",
                ),
                14,
                Muted,
            )
        if (days.isEmpty())
            Txt(
                tr(
                    "Здесь появятся подходы после завершения тренировки.",
                    "Finish a workout to see your sets here.",
                ),
                15,
                Muted,
            )
        else {
            PairLine(tr("Тренировки", "Workouts"), days.size.toString())
            if (maxima.isNotEmpty()) {
                PairLine(
                    tr("Лучший расчётный 1ПМ", "Best estimated 1RM"),
                    maxima.max().fmt() + tr(" кг", " kg"),
                    true,
                )
                if (m.dumbbell) Txt(tr("На одну гантель", "Per dumbbell"), 13, Muted)
            }
            if (maxima.size >= 2) {
                val data = maxima.takeLast(12)
                val low = data.min()
                val high = data.max()
                Txt(tr("1ПМ по занятиям · кг", "Session bests · kg"), 14, Muted)
                val chartWhite26=White
                val chartAccent26=Accent
                Canvas(Modifier.fillMaxWidth().height(100.dp).padding(7.dp)) {
                    val points = data.mapIndexed { i, value ->
                        Offset(
                            size.width * i / data.lastIndex,
                            if (low == high) size.height / 2
                            else size.height * ((high - value) / (high - low)).toFloat(),
                        )
                    }
                    points.zipWithNext().forEach { (a, b) ->
                        drawLine(chartAccent26, a, b, 3.dp.toPx(), StrokeCap.Round)
                    }
                    points.forEach { drawCircle(chartWhite26, 3.dp.toPx(), it) }
                }
                PairLine(data.first().fmt(), data.last().fmt())
            }
            var limit by remember { mutableIntStateOf(10) }
            days.take(limit).forEach { (day, sets) ->
                HorizontalDivider(color = Line)
                Txt(day.started.day().toString() + " · " + day.title, 16, bold = true)
                sets.forEach { SetRow(it) }
            }
            if (limit < days.size) Pill(tr("Показать ещё", "Show more")) { limit += 10 }
        }
    }
}
