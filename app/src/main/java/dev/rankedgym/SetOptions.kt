package dev.rankedgym

import androidx.compose.runtime.*

fun Movement.defaultKind() =
    if (id in setOf("rg111", "rg143", "rg153", "rg185", "rg196")) SetKind.HOLD else SetKind.WORK

val Movement.gear
    get() = if (dumbbell) "D" else equipment

@Composable
fun gearTitle(code: String) =
    when (code) {
        "B" -> tr("Штанга", "Barbell")
        "D" -> tr("Гантели", "Dumbbells")
        "C" -> tr("Блок", "Cable")
        "W" -> tr("Свой вес", "Bodyweight")
        "M" -> tr("Тренажёр", "Machine")
        "R" -> tr("Резинка", "Band")
        else -> tr("Всё", "All")
    }

@Composable
fun SetKind.title() =
    when (this) {
        SetKind.WORK -> tr("Рабочий", "Working")
        SetKind.WARMUP -> tr("Разминка", "Warm-up")
        SetKind.FAILURE -> tr("До отказа", "Failure")
        SetKind.DROP -> tr("Дроп-сет", "Drop set")
        SetKind.SUPERSET -> tr("Суперсет", "Superset")
        SetKind.REST_PAUSE -> tr("Отдых-пауза", "Rest-pause")
        SetKind.CLUSTER -> tr("Кластер", "Cluster")
        SetKind.AMRAP -> "AMRAP"
        SetKind.NEGATIVE -> tr("Негатив", "Negative")
        SetKind.HOLD -> tr("Удержание", "Hold")
        SetKind.BACK_OFF -> tr("Облегчённый", "Back-off")
        SetKind.TOP -> tr("Тяжёлый", "Top set")
    }

@Composable
fun countTitle(kind: SetKind, arms: Arms?) =
    when {
        kind == SetKind.HOLD -> tr("Секунды", "Seconds")
        arms == Arms.ALTERNATE -> tr("На руку", "Per arm")
        else -> tr("Повторы", "Reps")
    }

@Composable
fun weightTitle(m: Movement?) =
    when {
        m?.dumbbell == true -> tr("1 шт., кг", "Each, kg")
        m?.id == "rg117" -> tr("Помощь, кг", "Assist, kg")
        else -> tr("Вес, кг", "Weight, kg")
    }

@Composable
fun Arms.title() =
    if (this == Arms.BOTH) tr("Двумя руками", "Together") else tr("Поочерёдно", "Alternating")

@Composable
fun KindButton(kind: SetKind, allowed: List<SetKind> = SetKind.entries, select: (SetKind) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Pill(kind.title() + "  ▾", kind != SetKind.WORK) { open = true }
    if (open)
        Sheet(tr("Тип подхода", "Set type"), { open = false }) {
            WrapActions {
                allowed.forEach { k ->
                    Pill(k.title(), kind == k) {
                        select(k)
                        open = false
                    }
                }
            }
            Txt(
                tr(
                    "Для удержания укажи секунды. Части составного подхода записывай отдельно.",
                    "Enter holds in seconds. Log parts of a compound set separately.",
                ),
                14,
                Muted,
            )
        }
}

@Composable
fun DumbbellOptions(m: Movement?, arms: Arms?, select: (Arms) -> Unit) {
    if (m?.dumbbell != true) return
    Txt(
        if (m.equipment == "S") tr("Вес одной гантели", "Weight of one dumbbell")
        else tr("Вес одной гантели · без удвоения", "Weight per dumbbell · enter once"),
        14,
        Accent,
        true,
    )
    if (m.paired) {
        WrapActions {
            Arms.entries.forEach { mode -> Pill(mode.title(), arms == mode) { select(mode) } }
        }
        if (arms == null) Txt(tr("Способ не указан", "Mode unspecified"), 13, Muted)
    }
}

@Composable
fun SetModeEdit(item: Effort, update: (Effort) -> Unit) {
    val load = runCatching { item.typedLoad15() }.getOrNull()
    val allowed = when (load?.kind) {
        null -> SetKind.entries
        LoadKind15.HOLD -> listOf(SetKind.HOLD, SetKind.WARMUP)
        else -> SetKind.entries.filterNot { it == SetKind.HOLD }
    }
    KindButton(item.kind, allowed) { update(item.copy(kind = it, warmup = it == SetKind.WARMUP)) }
    if (item.typedLoadJson == null)
        DumbbellOptions(item.movement(), item.arms) { update(item.copy(arms = it)) }
    if (item.typedLoadJson == null || load != null) {
        TypedLoadEditor15(item.movement(), load, canClear = false) {
            if (it != null) update(item.withLoad15(it))
        }
    } else effortLoadLabel15(item)?.let { Txt(it, 14, Muted) }
}
