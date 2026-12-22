package dev.rankedgym

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TypedLoadEditor15(
    movement: Movement?,
    load: TypedLoad15?,
    canClear: Boolean = true,
    onChange: (TypedLoad15?) -> Unit,
) {
    var open by rememberSaveable(movement?.id) { mutableStateOf(false) }
    Pill(load?.let { loadKindLabel15(it.kind) + " ▾" } ?: tr("Тип и единицы нагрузки", "Load type and units"),
        load != null) { open = true }
    if (load != null) Txt(typedLoadLabel15(load), 13, Muted)
    if (open) {
        LoadSheet15(movement, load, { open = false }, canClear) {
            open = false
            onChange(it)
        }
    }
}

@Composable
private fun LoadSheet15(
    movement: Movement?,
    load: TypedLoad15?,
    close: () -> Unit,
    canClear: Boolean,
    apply: (TypedLoad15?) -> Unit,
) {
    val dumbbells = movement?.dumbbell == true || load?.entry in listOf(MassEntry15.PER_DUMBBELL, MassEntry15.PAIR_TOTAL)
    val initial = load?.kind ?: when {
        movement?.id == "rg117" -> LoadKind15.COUNTERWEIGHT
        movement?.defaultKind() == SetKind.HOLD -> LoadKind15.HOLD
        movement?.equipment == "W" -> LoadKind15.BODYWEIGHT
        movement?.equipment == "R" -> LoadKind15.BAND
        else -> LoadKind15.EXTERNAL
    }
    var typeName by rememberSaveable { mutableStateOf(initial.name) }
    var massText by rememberSaveable { mutableStateOf(load?.mass?.inputText().orEmpty()) }
    var massName by rememberSaveable { mutableStateOf((load?.massUnit ?: MassUnit15.KG).name) }
    var basisName by rememberSaveable {
        mutableStateOf((load?.entry ?: if (dumbbells) MassEntry15.PER_DUMBBELL else MassEntry15.EQUIPMENT).name)
    }
    var armName by rememberSaveable { mutableStateOf(load?.arms?.name) }
    var repsText by rememberSaveable { mutableStateOf(load?.reps?.toString().orEmpty()) }
    var timeText by rememberSaveable { mutableStateOf(load?.seconds?.toString().orEmpty()) }
    var distanceText by rememberSaveable { mutableStateOf(load?.distance?.inputText().orEmpty()) }
    var distanceName by rememberSaveable { mutableStateOf((load?.distanceUnit ?: DistanceUnit15.M).name) }
    var bandText by rememberSaveable { mutableStateOf(load?.band.orEmpty()) }
    var error by rememberSaveable { mutableStateOf(false) }
    val kind = LoadKind15.valueOf(typeName)
    val massUnit = MassUnit15.valueOf(massName)
    val basis = if (kind == LoadKind15.COUNTERWEIGHT || !dumbbells) MassEntry15.EQUIPMENT else MassEntry15.valueOf(basisName).let { if (it == MassEntry15.EQUIPMENT) MassEntry15.PER_DUMBBELL else it }
    val arms = if (!kind.withMass || basis == MassEntry15.EQUIPMENT) null else armName?.let(Arms::valueOf)
    val distanceUnit = DistanceUnit15.valueOf(distanceName)

    Sheet(tr("Тип и единицы нагрузки", "Load type and units"), close) {
        WrapActions {
            LoadKind15.entries.forEach { option ->
                Pill(loadKindLabel15(option), option == kind) { typeName = option.name; error = false }
            }
        }
        if (kind.withMass) {
            Field(
                when (kind) {
                    LoadKind15.COUNTERWEIGHT -> tr("Противовес", "Counterweight")
                    LoadKind15.BODY_PLUS_EXTERNAL -> tr("Добавочный вес", "Added weight")
                    else -> tr("Вес снаряда", "External weight")
                } + ", " + massUnitLabel15(massUnit), massText, number = true,
            ) { massText = it; error = false }
            WrapActions {
                MassUnit15.entries.forEach { unit ->
                    Pill(massUnitLabel15(unit), unit == massUnit) {
                        if (unit != massUnit) {
                            massText.num()?.let { massText = (it * massUnit.kgPerUnit / unit.kgPerUnit).inputText() }
                            massName = unit.name
                            error = false
                        }
                    }
                }
            }
            if (dumbbells && basis != MassEntry15.EQUIPMENT) {
                WrapActions {
                    listOf(MassEntry15.PER_DUMBBELL, MassEntry15.PAIR_TOTAL).forEach { item ->
                        Pill(basisLabel15(item), item == basis) {
                            if (item != basis) {
                                massText.num()?.let {
                                    massText = (if (item == MassEntry15.PAIR_TOTAL) it * 2.0 else it / 2.0).inputText()
                                }
                                basisName = item.name
                                error = false
                            }
                        }
                    }
                }
                WrapActions {
                    Pill(tr("Руки не указаны", "Arms unspecified"), arms == null) { armName = null }
                    Arms.entries.forEach { option ->
                        Pill(option.title(), option == arms) { armName = option.name }
                    }
                }
            }
        }
        if (kind == LoadKind15.BAND) Field(tr("Резинка (цвет или маркировка)", "Band (color or label)"), bandText) {
            bandText = it
            error = false
        }
        if (kind.withReps) Field(
            if (arms == Arms.ALTERNATE) tr("Повторы на руку", "Reps per arm") else tr("Повторы", "Reps"),
            repsText, number = true,
        ) { repsText = it; error = false }
        if (kind.withTime) Field(tr("Время, с", "Time, s"), timeText, number = true) {
            timeText = it
            error = false
        }
        if (kind.withDistance) {
            Field(tr("Дистанция", "Distance") + ", " + distanceUnitLabel15(distanceUnit), distanceText, number = true) {
                distanceText = it
                error = false
            }
            WrapActions {
                DistanceUnit15.entries.forEach { unit ->
                    Pill(distanceUnitLabel15(unit), unit == distanceUnit) {
                        if (unit != distanceUnit) {
                            distanceText.num()?.let {
                                distanceText = (it * distanceUnit.metresPerUnit / unit.metresPerUnit).inputText()
                            }
                            distanceName = unit.name
                            error = false
                        }
                    }
                }
            }
        }
        if (kind != LoadKind15.EXTERNAL)
            Txt(tr("Этот тип не даёт расчётного 1ПМ.", "This type does not produce an estimated 1RM."), 13, Muted)
        if (error) Txt(tr("Проверь положительные значения и заполни поля этого типа.",
            "Check positive values and fill in the fields for this type."), 14, Muted)
        Primary(tr("Применить к подходу", "Use for this set")) {
            val payload = TypedLoad15(kind,
                mass = if (kind.withMass) massText.num() else null,
                massUnit = massUnit.takeIf { kind.withMass },
                entry = basis.takeIf { kind.withMass },
                reps = if (kind.withReps) repsText.toIntOrNull() else null,
                seconds = if (kind.withTime) timeText.toIntOrNull() else null,
                distance = if (kind.withDistance) distanceText.num() else null,
                distanceUnit = distanceUnit.takeIf { kind.withDistance },
                band = bandText.trim().takeIf { kind == LoadKind15.BAND },
                arms = arms)
            if (runCatching { payload.validate() }.isSuccess) apply(payload) else error = true
        }
        if (load != null && canClear) Pill(tr("Вернуться к простому вводу", "Return to simple entry")) { apply(null) }
    }
}

@Composable
fun effortLoadLabel15(e: Effort): String? {
    if (e.typedLoadJson == null) return null
    val load = runCatching { e.typedLoad15() }.getOrNull()
    return load?.let { typedLoadLabel15(it) } ?: tr("Недоступный формат нагрузки", "Unsupported load format")
}

@Composable
fun typedLoadLabel15(load: TypedLoad15): String {
    val kind = loadKindLabel15(load.kind)
    val pair = load.entry?.takeIf { it != MassEntry15.EQUIPMENT }?.let { basisLabel15(it) }
    val arm = load.arms?.let { it.title() }
    val amount = load.mass
    val unit = load.massUnit
    val mass = if (amount == null || unit == null) null else loadNumber15(amount) + " " + massUnitLabel15(unit)
    val volume = load.reps?.let {
        it.toString() + if (load.arms == Arms.ALTERNATE) tr(" повт. на руку", " reps per arm") else tr(" повт.", " reps")
    }
    val time = load.seconds?.let { it.toString() + tr(" с", " s") }
    val distance = load.distance
    val distanceUnit = load.distanceUnit
    val dist = if (distance == null || distanceUnit == null) null else loadNumber15(distance) + " " + distanceUnitLabel15(distanceUnit)
    return listOfNotNull(kind, mass, pair, arm, volume, time, dist, load.band).joinToString(" · ")
}

@Composable
fun loadKindLabel15(kind: LoadKind15): String = when (kind) {
    LoadKind15.EXTERNAL -> tr("Вес снаряда", "External weight")
    LoadKind15.BODYWEIGHT -> tr("Свой вес", "Bodyweight")
    LoadKind15.BODY_PLUS_EXTERNAL -> tr("Свой вес + добавка", "Bodyweight + additional weight")
    LoadKind15.COUNTERWEIGHT -> tr("Противовес", "Counterweight")
    LoadKind15.BAND -> tr("Резинка", "Resistance band")
    LoadKind15.HOLD -> tr("Удержание", "Timed hold")
    LoadKind15.DISTANCE -> tr("Дистанция", "Distance")
    LoadKind15.WEIGHT_AND_TIME -> tr("Вес и время", "Weight and time")
    LoadKind15.WEIGHT_AND_DISTANCE -> tr("Вес и дистанция", "Weight and distance")
}

@Composable
private fun basisLabel15(basis: MassEntry15): String = when (basis) {
    MassEntry15.EQUIPMENT -> tr("Вес снаряда", "Equipment weight")
    MassEntry15.PER_DUMBBELL -> tr("На одну гантель", "Per dumbbell")
    MassEntry15.PAIR_TOTAL -> tr("Сумма двух гантелей", "Two dumbbells total")
}

@Composable
private fun massUnitLabel15(unit: MassUnit15) =
    if (unit == MassUnit15.KG) tr("кг", "kg") else tr("фунт", "lb")

@Composable
private fun distanceUnitLabel15(unit: DistanceUnit15) =
    if (unit == DistanceUnit15.M) tr("м", "m") else tr("км", "km")

@Composable
private fun loadNumber15(value: Double): String =
    NumberFormat.getNumberInstance(if (LocalEnglish.current) Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .apply { isGroupingUsed = false; maximumFractionDigits = 6 }.format(value)

