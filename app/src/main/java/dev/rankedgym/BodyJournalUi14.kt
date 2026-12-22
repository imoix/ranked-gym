package dev.rankedgym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun BodyJournalScreen14(
    rows: List<BodyMeasurement14>,
    onAdd: (BodyMeasurement14) -> Unit,
    onEdit: (BodyMeasurement14) -> Unit,
    onTrash: (String) -> Unit,
    onRestore: (String) -> Unit,
    ageYears: Int? = null,
    sex: BodyFatSex14? = null,
    heightCm: Double? = null,
    weightKg: Double? = null,
    today: LocalDate = LocalDate.now(),
    onBack: (() -> Unit)? = null,
) {
    var kindCode by rememberSaveable { mutableStateOf(BodyKind14.WEIGHT.name) }
    var sideCode by rememberSaveable { mutableStateOf<String?>(null) }
    var span by rememberSaveable { mutableIntStateOf(0) }
    var rangeStart by rememberSaveable { mutableStateOf("") }
    var rangeEnd by rememberSaveable { mutableStateOf(today.toString()) }
    var trash by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable { mutableIntStateOf(24) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmTrash by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = BodyKind14.valueOf(kindCode)
    val side = sideCode?.let(BodySide14::valueOf)
    val custom = span == -1
    val parsedStart = parseBodyDate14(rangeStart)
    val parsedEnd = parseBodyDate14(rangeEnd)
    val validRange = !custom || parsedStart != null && parsedEnd != null && parsedStart <= parsedEnd
    val through = if (custom) minOf(parsedEnd ?: today, today) else today
    val from = when (span) {
        -1 -> parsedStart
        0 -> null
        365 -> today.minusYears(1).plusDays(1)
        else -> today.minusDays(span.toLong() - 1)
    }
    val selectedRows = remember(rows, kind, side, from, through, validRange, trash) {
        if (validRange) bodyRows14(rows, kind, side, from, through, trash) else emptyList()
    }
    val series = remember(rows, kind, side, from, through, validRange, trash) {
        if (validRange && !trash) bodySeries14(rows, kind, side, from, through) else emptyList()
    }

    val selected = editor
    if (selected != null) {
        val original = rows.firstOrNull { it.id == selected && it.deletedAtMs == null }
        if (selected == "+" || original != null) {
            BodyMeasurementEditor14(original, kind, side, today, ageYears, sex, heightCm, weightKg,
                close = { editor = null }) { row ->
                kindCode = row.metric
                sideCode = row.side
                trash = false
                shown = 24
                editor = null
                if (original == null) onAdd(row) else onEdit(row)
            }
        }
    }
    val pendingTrash = confirmTrash
    if (pendingTrash != null) Sheet(tr("Переместить замер в корзину?", "Move this measurement to trash?"), { confirmTrash = null }) {
        Txt(tr("Его можно восстановить. В корзине он не попадает на график.", "You can restore it. Trashed measurements are not plotted."))
        Primary(tr("В корзину", "Move to trash")) {
            confirmTrash = null
            onTrash(pendingTrash)
        }
    }

    Page(tr("Журнал тела", "Body journal")) {
        if (onBack != null) Pill(tr("Назад", "Back"), action = onBack)
        Primary(tr("Записать замер", "Add measurement")) { editor = "+" }
        Panel {
            BodyDropdown14(bodyKindLabel14(kind), BodyKind14.entries, { bodyKindLabel14(it) }) {
                kindCode = it.name
                sideCode = null
                shown = 24
            }
            if (kind.supportsSide) BodySideSelect14(side) { sideCode = it?.name; shown = 24 }
            WrapActions {
                listOf(7, 30, 90, 365, 0, -1).forEach { item ->
                    val name = when (item) {
                        365 -> tr("Год", "1 year")
                        0 -> tr("Всё время", "All time")
                        -1 -> tr("Свой период", "Custom dates")
                        else -> tr("$item дн.", "$item days")
                    }
                    Pill(name, item == span) { span = item; shown = 24 }
                }
            }
            if (custom) {
                Field(tr("Начало ГГГГ-ММ-ДД", "From YYYY-MM-DD"), rangeStart) { rangeStart = it; shown = 24 }
                Field(tr("Конец ГГГГ-ММ-ДД", "To YYYY-MM-DD"), rangeEnd) { rangeEnd = it; shown = 24 }
                if (!validRange) Txt(tr("Введите даты в правильном порядке.", "Enter valid dates in order."), 13, Muted)
            }
            WrapActions {
                Pill(tr("История", "History"), !trash) { trash = false; shown = 24 }
                Pill(tr("Корзина", "Trash"), trash) { trash = true; shown = 24 }
            }
        }
        if (series.isNotEmpty()) BodyChart14(kind, series)
        if (selectedRows.isEmpty()) Panel {
            Txt(if (trash) tr("В корзине нет замеров для выбранного фильтра.", "No trashed measurements match these filters.")
                else tr("В этом периоде замеров нет.", "No measurements in this period."), 15, Muted)
        }
        selectedRows.take(shown).forEach { row ->
            Panel {
                Txt(bodyNumber14(row.value, 3) + " " + bodyUnitLabel14(BodyUnit14.valueOf(row.unit)), 20, bold = true)
                Txt(bodyDateLabel14(LocalDate.parse(row.day)) + " · " + bodySideLabel14(row.side?.let(BodySide14::valueOf)), 14, Muted)
                Txt(bodyMethodLabel14(row.method) + " · " +
                    tr("версия ${row.methodVersion}", "version ${row.methodVersion}"), 14)
                Txt(if (row.source == "CALCULATED") tr("Источник: расчёт", "Source: calculated")
                    else tr("Источник: ручной ввод", "Source: manual entry"), 13, Muted)
                WrapActions {
                    if (trash) Pill(tr("Восстановить", "Restore")) { onRestore(row.id) }
                    else {
                        Pill(tr("Исправить", "Edit")) { editor = row.id }
                        Pill(tr("В корзину", "Move to trash")) { confirmTrash = row.id }
                    }
                }
            }
        }
        if (selectedRows.size > shown) Primary(tr("Показать ещё", "Show more")) { shown += 24 }
    }
}

@Composable
private fun BodyMeasurementEditor14(
    original: BodyMeasurement14?,
    startingKind: BodyKind14,
    startingSide: BodySide14?,
    today: LocalDate,
    ageYears: Int?,
    sex: BodyFatSex14?,
    heightCm: Double?,
    weightKg: Double?,
    close: () -> Unit,
    commit: (BodyMeasurement14) -> Unit,
) {
    val key = original?.id ?: "+"
    val once by rememberSaveable(key) { mutableStateOf(original?.id ?: uid()) }
    val capturedTime by rememberSaveable(key) { mutableStateOf(original?.recordedAtMs ?: now()) }
    var kindCode by rememberSaveable(key) { mutableStateOf(original?.metric ?: startingKind.name) }
    var sideCode by rememberSaveable(key) { mutableStateOf(original?.side ?: startingSide?.name) }
    var unitCode by rememberSaveable(key) {
        mutableStateOf(original?.unit ?: startingKind.canonicalUnit.name)
    }
    var methodCode by rememberSaveable(key) { mutableStateOf(original?.method ?: BodyFatMethod14.MANUAL.name) }
    var dayInput by rememberSaveable(key) { mutableStateOf(original?.day ?: today.toString()) }
    val startingValue = original?.value?.let(::bodyInput14).orEmpty()
    var valueInput by rememberSaveable(key) { mutableStateOf(startingValue) }
    var ageInput by rememberSaveable(key) { mutableStateOf(ageYears?.toString().orEmpty()) }
    var sexCode by rememberSaveable(key) { mutableStateOf(sex?.name) }
    var heightInput by rememberSaveable(key) { mutableStateOf(heightCm?.let(::bodyInput14).orEmpty()) }
    var weightInput by rememberSaveable(key) { mutableStateOf(weightKg?.let(::bodyInput14).orEmpty()) }
    var waistInput by rememberSaveable(key) { mutableStateOf("") }
    var redo by rememberSaveable(key) { mutableStateOf(false) }
    var invalid by rememberSaveable(key) { mutableStateOf(false) }

    val kind = BodyKind14.valueOf(kindCode)
    val unit = BodyUnit14.valueOf(unitCode)
    val side = sideCode?.let(BodySide14::valueOf)
    val method = if (kind == BodyKind14.BODY_FAT) BodyFatMethod14.valueOf(methodCode) else BodyFatMethod14.MANUAL
    val estimated = method != BodyFatMethod14.MANUAL
    val preserveCalculated = estimated && original?.method == method.name && !redo
    val explicitValue = if (original?.source == "MANUAL" && original.metric == kind.name &&
        original.unit == unit.name && valueInput == startingValue) original.value else valueInput.num()
    val modelInput = BodyFatInput14(ageYears = ageInput.toIntOrNull(), sex = sexCode?.let(BodyFatSex14::valueOf),
        heightCm = heightInput.num(), weightKg = weightInput.num(), waistCm = waistInput.num(), manualPercent = explicitValue)
    val estimate = if (kind == BodyKind14.BODY_FAT && !preserveCalculated) BodyFat14.estimate(method, modelInput) else null
    val measured = when {
        preserveCalculated -> original?.value
        kind == BodyKind14.BODY_FAT -> (estimate as? BodyFatResult14.Valid)?.percent
        else -> explicitValue
    }
    val version = when {
        preserveCalculated -> original?.methodVersion ?: 1
        estimate is BodyFatResult14.Valid -> estimate.version
        original?.method == "MANUAL" && original.metric == kind.name -> original.methodVersion
        else -> 1
    }

    Sheet(if (original == null) tr("Новый замер", "New measurement") else tr("Исправить замер", "Edit measurement"), close) {
        Field(tr("Дата ГГГГ-ММ-ДД", "Date YYYY-MM-DD"), dayInput) { dayInput = it; invalid = false }
        BodyDropdown14(bodyKindLabel14(kind), BodyKind14.entries, { bodyKindLabel14(it) }) {
            kindCode = it.name
            sideCode = null
            unitCode = it.canonicalUnit.name
            methodCode = BodyFatMethod14.MANUAL.name
            valueInput = ""
            invalid = false
        }
        if (kind.supportsSide) BodySideSelect14(side) { sideCode = it?.name }
        if (kind == BodyKind14.BODY_FAT) {
            Txt(tr("Доля общего жира. Расчёт не измеряет подкожный жир.", "Total body fat. An estimate does not measure subcutaneous fat."), 14, Muted)
            BodyDropdown14(bodyMethodLabel14(method.name), BodyFatMethod14.entries, { bodyMethodLabel14(it.name) }) {
                methodCode = it.name
                invalid = false
            }
        }
        if (preserveCalculated) {
            Txt(bodyNumber14(original?.value ?: 0.0, 3) + "%", 21, bold = true)
            Txt(tr("Сохраняем прежнюю оценку. Текущий профиль её не пересчитывает.",
                "The previous estimate is preserved. The current profile does not recalculate it."), 14, Muted)
            Pill(tr("Рассчитать заново", "Recalculate")) { redo = true; invalid = false }
        } else if (estimated) {
            Txt(tr("Проверь данные на дату замера. Профиль не изменится.", "Use values for the recorded date. Your profile stays unchanged."), 14, Muted)
            Field(tr("Возраст на дату замера", "Age on measurement date"), ageInput, number = true) { ageInput = it; invalid = false }
            BodyDropdown14(sexCode?.let { bodySexLabel14(BodyFatSex14.valueOf(it)) }
                ?: tr("Пол для формулы", "Sex input for the formula"),
                BodyFatSex14.entries, { bodySexLabel14(it) }) { sexCode = it.name; invalid = false }
            Field(tr("Рост, см", "Height, cm"), heightInput, number = true) { heightInput = it; invalid = false }
            if (method == BodyFatMethod14.DEURENBERG) {
                Field(tr("Вес, кг", "Weight, kg"), weightInput, number = true) { weightInput = it; invalid = false }
            } else {
                Field(tr("Талия, см", "Waist, cm"), waistInput, number = true) { waistInput = it; invalid = false }
                Txt(tr("Для этой формулы мерка талии нужна на уровне верхнего края правой подвздошной кости.",
                    "This formula uses a waist measurement at the top of the right hip bone."), 13, Muted)
            }
            if (estimate is BodyFatResult14.Valid) Txt(tr("Оценка: ", "Estimate: ") +
                bodyNumber14(estimate.percent, 2) + "%", 18, bold = true)
            else if (estimate is BodyFatResult14.Invalid) Txt(when (estimate.issue) {
                BodyFatIssue14.UNSUPPORTED_AGE -> tr("Этот возраст вне диапазона формулы.", "Age is outside this formula’s range.")
                BodyFatIssue14.OUTSIDE_MODEL_RANGE -> tr("Замеры вне диапазона формулы.", "Values are outside this formula’s range.")
                BodyFatIssue14.INVALID_INPUT -> tr("Проверь введённые значения.", "Check the entered values.")
                BodyFatIssue14.MISSING_FIELDS -> tr("Для оценки нужны все поля формулы.", "Complete all inputs to see an estimate.")
            }, 14, Muted)
        } else {
            if (kind.units().size > 1) {
                BodyDropdown14(bodyUnitLabel14(unit), kind.units(), { bodyUnitLabel14(it) }) { selection ->
                    if (selection != unit) {
                        val n = valueInput.num()
                        if (n != null) valueInput = bodyInput14(n * unit.factor / selection.factor)
                        unitCode = selection.name
                        invalid = false
                    }
                }
            }
            Field(tr("Значение", "Value") + ", " + bodyUnitLabel14(unit), valueInput, number = true) {
                valueInput = it
                invalid = false
            }
        }
        if (invalid) Txt(tr("Проверь дату и значение замера. Дата не должна быть в будущем.",
            "Check the date and measurement. The date cannot be in the future."), 14, Muted)
        Primary(tr("Сохранить замер", "Save measurement")) {
            val date = parseBodyDate14(dayInput)
            val row = if (date != null && date <= today && measured != null) BodyMeasurement14(
                once, kind.name, side?.name, date.toString(), measured, unit.name,
                if (estimated) "CALCULATED" else "MANUAL", method.name, version, capturedTime,
            ) else null
            if (row == null || runCatching { row.validate() }.isFailure) invalid = true else commit(row)
        }
    }
}

@Composable
private fun <T> BodyDropdown14(
    selected: String,
    entries: List<T>,
    title: @Composable (T) -> String,
    pick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Pill(selected + " ▾") { open = true }
        DropdownMenu(open, { open = false }) {
            entries.forEach { entry ->
                DropdownMenuItem(text = { Txt(title(entry), lines = 3) }, onClick = { open = false; pick(entry) })
            }
        }
    }
}

@Composable
private fun BodySideSelect14(side: BodySide14?, pick: (BodySide14?) -> Unit) = WrapActions {
    listOf(null, BodySide14.LEFT, BodySide14.RIGHT).forEach { option ->
        Pill(bodySideLabel14(option), option == side) { pick(option) }
    }
}

@Composable
private fun BodyChart14(kind: BodyKind14, series: List<BodySeries14>) {
    val points = series.flatMap { it.points }
    val low = points.minOf { it.canonical }
    val high = points.maxOf { it.canonical }
    val start = points.minOf { it.day }
    val end = points.maxOf { it.day }
    val unit = bodyUnitLabel14(kind.canonicalUnit)
    val description = tr("График замеров. Точные значения перечислены ниже.", "Measurement chart. Exact values are listed below.")
    val swatches = listOf(Accent, Color(0xff84d7c5), Color(0xffedab7b), Color(0xffc0a8e7))
    Panel {
        Txt(tr("Динамика", "Trend"), 19, bold = true)
        Txt(bodyDateLabel14(start) + " – " + bodyDateLabel14(end), 13, Muted)
        Txt(bodyNumber14(low, 2) + (if (high == low) "" else " – " + bodyNumber14(high, 2)) + " " + unit, 14)
        Canvas(Modifier.fillMaxWidth().height(134.dp).semantics { contentDescription = description }) {
            val margin = 7.dp.toPx()
            val w = (size.width - 2 * margin).coerceAtLeast(0f)
            val h = (size.height - 2 * margin).coerceAtLeast(0f)
            val spanDays = end.toEpochDay() - start.toEpochDay()
            fun spot(point: BodyPoint14): Offset {
                val x = if (spanDays == 0L) .5f else ((point.day.toEpochDay() - start.toEpochDay()).toDouble() / spanDays).toFloat()
                val y = if (high == low) .5f else ((point.canonical - low) / (high - low)).toFloat()
                return Offset(margin + w * x, margin + h * (1f - y))
            }
            repeat(3) { i ->
                val y = margin + h * i / 2f
                drawLine(Color.White.copy(alpha = .12f), Offset(margin, y), Offset(margin + w, y))
            }
            series.forEachIndexed { index, path ->
                val color = swatches[index % swatches.size]
                var old: BodyPoint14? = null
                path.points.forEach { point ->
                    old?.takeIf { it.day < point.day }?.let { drawLine(color, spot(it), spot(point), 2.dp.toPx()) }
                    drawCircle(color, 4.dp.toPx(), spot(point))
                    old = point
                }
            }
        }
        series.forEachIndexed { index, path ->
            Txt(bodyMethodLabel14(path.method) + " · " + tr("версия ${path.version}", "version ${path.version}"),
                13, swatches[index % swatches.size])
        }
    }
}

@Composable
private fun bodyKindLabel14(kind: BodyKind14): String = when (kind) {
    BodyKind14.HEIGHT -> tr("Рост", "Height")
    BodyKind14.WEIGHT -> tr("Вес", "Weight")
    BodyKind14.BODY_FAT -> tr("Доля общего жира", "Total body fat")
    BodyKind14.NECK -> tr("Обхват шеи", "Neck circumference")
    BodyKind14.SHOULDERS -> tr("Обхват плеч", "Shoulder circumference")
    BodyKind14.CHEST -> tr("Обхват груди", "Chest circumference")
    BodyKind14.WAIST -> tr("Обхват талии", "Waist circumference")
    BodyKind14.HIP -> tr("Обхват бёдер", "Hip circumference")
    BodyKind14.ARM -> tr("Обхват руки", "Upper arm circumference")
    BodyKind14.FOREARM -> tr("Обхват предплечья", "Forearm circumference")
    BodyKind14.THIGH -> tr("Обхват бедра", "Thigh circumference")
    BodyKind14.CALF -> tr("Обхват голени", "Calf circumference")
}

@Composable
private fun bodySideLabel14(side: BodySide14?): String = when (side) {
    BodySide14.LEFT -> tr("Слева", "Left")
    BodySide14.RIGHT -> tr("Справа", "Right")
    null -> tr("Без стороны", "No side")
}

@Composable
private fun bodyUnitLabel14(unit: BodyUnit14): String = when (unit) {
    BodyUnit14.CM -> tr("см", "cm")
    BodyUnit14.IN -> tr("дюйм", "in")
    BodyUnit14.KG -> tr("кг", "kg")
    BodyUnit14.LB -> tr("фунт", "lb")
    BodyUnit14.PERCENT -> "%"
}

@Composable
private fun bodyMethodLabel14(method: String): String = when (method) {
    "MANUAL" -> tr("Ручной ввод", "Manual")
    "DEURENBERG" -> tr("Оценка Deurenberg", "Deurenberg estimate")
    "RFM" -> tr("Оценка по талии (RFM)", "Waist-based estimate (RFM)")
    else -> method
}

@Composable
private fun bodySexLabel14(sex: BodyFatSex14): String = when (sex) {
    BodyFatSex14.MALE -> tr("Мужской", "Male")
    BodyFatSex14.FEMALE -> tr("Женский", "Female")
}

@Composable
private fun bodyLocale14() = if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru")

@Composable
private fun bodyDateLabel14(day: LocalDate): String =
    day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(bodyLocale14()))

@Composable
private fun bodyNumber14(value: Double, decimals: Int): String =
    NumberFormat.getNumberInstance(bodyLocale14()).apply {
        isGroupingUsed = false
        maximumFractionDigits = decimals
    }.format(value)

private fun bodyInput14(value: Double): String =
    NumberFormat.getNumberInstance(Locale.ROOT).apply {
        isGroupingUsed = false
        maximumFractionDigits = 3
    }.format(value)

