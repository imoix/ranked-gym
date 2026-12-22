package dev.rankedgym

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun CatalogVersionActions15(m: Movement) {
    val book = LocalBook.current
    val context = LocalContext.current
    val prefs = context.prefs()
    val store = context.profileStore14()
    val profile by store.state.collectAsState(initial = ProfileState14())
    val scope = rememberCoroutineScope()
    val current = book.revision(m.id) ?: return
    var edit by rememberSaveable(m.id) { mutableStateOf(false) }
    var archive by rememberSaveable(m.id) { mutableStateOf(false) }
    var note by rememberSaveable(m.id) { mutableStateOf(false) }
    val limited = m.id in book.restricted
    PairLine(tr("Версия карточки", "Card version"), if (current.number == 0) tr("Исходная", "Original") else "#" + current.number)
    WrapActions {
        TextButton({ edit = true }, Modifier.testTag("catalog15:edit")) {
            Txt(tr("Редактировать версию", "Edit version"), 14, Accent)
        }
        if (current.number != 0) TextButton({
            prefs.updateBook(prefs.book().useRevision(m.id, 0))
        }, Modifier.testTag("catalog15:restore-default")) {
            Txt(tr("Вернуть исходную", "Restore original"), 14, Accent)
        }
        if (book.versions(m.id).size > 1)
            Pill(tr("Архив версий", "Version archive")) { archive = true }
        Pill(tr("Личная заметка", "Personal note")) { note = true }
        Pill(if (limited) tr("Снять ограничение", "Remove restriction")
            else tr("Не предлагать как замену", "Exclude from substitutions"), limited) {
            val latest = prefs.book()
            prefs.updateBook(latest.copy(restricted = if (limited) latest.restricted - m.id else latest.restricted + m.id))
        }
    }
    val preference = profile.settings.exercisePreferences[m.id]
    WrapActions {
        listOf("preferred", "avoid").forEach { flag ->
            val label = if (flag == "preferred") tr("Предпочитаю", "Prefer")
                else tr("Избегаю в заменах", "Avoid in suggestions")
            Pill(label, preference == flag) {
                scope.launch {
                    store.update { live ->
                        val entries = live.settings.exercisePreferences
                        live.copy(settings = live.settings.copy(exercisePreferences =
                            if (entries[m.id] == flag) entries - m.id else entries + (m.id to flag)))
                    }
                }
            }
        }
    }
    book.notes[m.id]?.let { Txt(it, 14, Muted) }
    book.replacements.lastOrNull { it.fromId == m.id || it.toId == m.id }?.reason
        ?.takeIf(String::isNotBlank)
        ?.let { PairLine(tr("Последняя причина замены", "Latest substitution reason"), it) }

    if (edit) EditMovementVersion15(current) { edit = false }
    if (archive) Sheet(tr("Архив версий", "Version archive"), { archive = false }) {
        book.versions(m.id).asReversed().forEach { row ->
            PairLine(if (row.number == 0) tr("Исходная", "Original") else "#" + row.number,
                if (LocalEnglish.current) row.en else row.name, current.number == row.number)
            if (row.number != current.number) Pill(tr("Использовать эту версию", "Use this version")) {
                prefs.updateBook(prefs.book().useRevision(m.id, row.number))
                archive = false
            }
        }
    }
    if (note) {
        var value by rememberSaveable(m.id) { mutableStateOf(book.notes[m.id].orEmpty()) }
        Sheet(tr("Личная заметка", "Personal note"), { note = false }) {
            Field(tr("Заметка", "Note"), value, multiline = true) { value = it.take(1000) }
            Primary(tr("Сохранить заметку", "Save note")) {
                val latest = prefs.book()
                prefs.updateBook(latest.copy(notes =
                    if (value.isBlank()) latest.notes - m.id else latest.notes + (m.id to value.trim())))
                note = false
            }
        }
    }
}

@Composable
private fun EditMovementVersion15(start: MovementRevision15, close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val book = LocalBook.current
    var ru by rememberSaveable { mutableStateOf(start.name) }
    var en by rememberSaveable { mutableStateOf(start.en) }
    var gear by rememberSaveable { mutableStateOf(start.equipment) }
    var primary by rememberSaveable { mutableStateOf(start.muscle) }
    var aliases by rememberSaveable { mutableStateOf(start.aliases.joinToString("\n")) }
    var group by rememberSaveable { mutableStateOf(start.muscle) }
    val factors = remember { mutableStateMapOf<Muscle, String>().also { m ->
        start.factors.forEach { (g, value) -> m[g] = value.inputText() }
    } }
    val subgroups = remember { mutableStateMapOf<String, String>().also { m ->
        start.subgroupFactors.forEach { (id, value) -> m[id] = value.inputText() }
    } }
    val allNumbers = factors.values + subgroups.values
    val validNumbers = allNumbers.all { it.isBlank() || (it.num() ?: -1.0) in 0.0..1.0 }
    val factorMap = factors.mapNotNull { (m, raw) -> raw.num()?.takeIf { it > 0 }?.let { m to it } }.toMap() + (primary to 1.0)
    val subMap = subgroups.mapNotNull { (id, raw) -> raw.num()?.takeIf { it > 0 }?.let { id to it } }.toMap()
    val candidate = start.copy(name = ru.trim(), en = en.trim(), muscle = primary, equipment = gear,
        aliases = aliases.lines().map(String::trim).filter(String::isNotBlank).toSet(),
        factors = factorMap, subgroupFactors = subMap, createdAtMs = now())
    val validLabels = candidate.labels().all { book.labelAvailable(it, start.movementId) }
    val valid = validNumbers && validLabels && runCatching(candidate::validate).isSuccess
    Sheet(tr("Личная версия упражнения", "Personal exercise version"), close) {
        Txt(tr("Изменения относятся к новым подходам. История и ID сохраняются.",
            "Changes apply to new sets. History and the exercise ID are kept."), 14, Muted)
        Field(tr("Название на русском", "Russian name"), ru) { ru = it }
        Field(tr("Название на английском", "English name"), en) { en = it }
        Field(tr("Синонимы: по одному на строку", "Aliases: one per line"), aliases, multiline = true) { aliases = it.take(2600) }
        Txt(tr("Оборудование", "Equipment"), 16, bold = true)
        WrapActions {
            movementEquipment15.forEach { code ->
                val label = when(code) {
                    "S" -> tr("Одна гантель", "Single dumbbell")
                    "P" -> tr("Пара гантелей", "Dumbbell pair")
                    else -> gearTitle(code)
                }
                Pill(label, gear == code) { gear = code }
            }
        }
        CatalogMuscleMenu15(tr("Основная группа", "Primary group"), primary) { next ->
            if (next != primary) {
                factors.remove(primary)
                BodyTaxonomy15.subgroups(primary).forEach { subgroups.remove(it.id) }
                primary = next
                group = next
            }
        }
        Txt(tr("Вклад мышц", "Muscle contribution"), 16, bold = true)
        Txt(tr("Основная группа = 1. Вспомогательная: 0–1. Доли подгрупп не должны превышать долю группы.",
            "Primary group = 1. Secondary groups: 0–1. Subgroup shares cannot exceed the group share."), 13, Muted)
        CatalogMuscleMenu15(tr("Править коэффициент", "Edit coefficient"), group) { group = it }
        if (group == primary) PairLine(group.label(), "1")
        else Field(group.label(), factors[group].orEmpty(), number = true) { factors[group] = it }
        BodyTaxonomy15.subgroups(group).forEach { part ->
            Field(tr(part.ru, part.en), subgroups[part.id].orEmpty(), number = true) { subgroups[part.id] = it }
        }
        if (!valid) Txt(tr("Проверь уникальность названий и доли мышц.", "Check unique names and muscle shares."), 13, Accent)
        Button({
            val latest = prefs.book()
            prefs.updateBook(latest.writeRevision(candidate))
            close()
        }, Modifier.fillMaxWidth().testTag("catalog15:save"), enabled = valid) {
            Txt(tr("Сохранить версию", "Save version"), 15, bold = true)
        }
    }
}

@Composable
private fun CatalogMuscleMenu15(label: String, selected: Muscle, choose: (Muscle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Pill(label + " · " + selected.label()) { open = true }
        DropdownMenu(open, { open = false }) {
            Muscle.entries.forEach { m ->
                DropdownMenuItem(text = { Txt(m.label()) }, onClick = { choose(m); open = false })
            }
        }
    }
}

internal fun homeEligible15(m: Movement, available: Set<String>): Boolean =
    (m.equipment == "W" && m.id !in setOf("rg018", "rg101", "rg115", "rg116", "rg135")) ||
        (m.id in setOf("rg018", "rg101", "rg115", "rg116", "rg135") && "PU" in available) ||
        (m.equipment != "W" && (m.equipment in available || m.gear in available))

internal fun alternatives15(
    book: ExerciseBook, source: Movement, blocked: Set<String>, equipment: String,
    home: Boolean, homeGear: Set<String>, preferences: Map<String, String>,
): List<Movement> {
    val blockedIds = blocked.mapNotNull { book.find(it)?.id }.toSet()
    return book.visible().filter {
        it.id != source.id && it.muscle == source.muscle &&
            it.id !in blockedIds && it.id !in book.restricted && preferences[it.id] != "avoid" &&
            (equipment.isBlank() || it.gear == equipment) && (!home || homeEligible15(it, homeGear))
    }.sortedWith(
        compareByDescending<Movement> { preferences[it.id] == "preferred" }
            .thenByDescending { it.id in book.stars }.thenBy { it.id },
    )
}

@Composable
fun Alternatives(
    source: Movement, blocked: Set<String>, close: () -> Unit, apply: (Movement, String) -> Unit,
) {
    val book = LocalBook.current
    val store = LocalContext.current.profileStore14()
    val state by store.state.collectAsState(initial = ProfileState14())
    var gear by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var explanation by rememberSaveable { mutableStateOf("") }
    val home = if (place == "") state.settings.facility == "home" else place == "home"
    val options = remember(book, source, blocked, gear, home, state.settings) {
        alternatives15(book, source, blocked, gear, home, state.settings.homeEquip, state.settings.exercisePreferences)
    }
    Sheet(tr("Замена на сегодня", "Swap for today"), close) {
        Txt(source.label(), 18, bold = true)
        Txt(tr("Исходный план и история не изменятся. Вес другого упражнения не переносится.",
            "The original plan and history do not change. Working weights do not carry over."), 14, Muted)
        WrapActions {
            Pill(tr("Зал", "Gym"), !home) { place = "gym"; selected = null }
            Pill(tr("Дом", "Home"), home) { place = "home"; selected = null }
        }
        WrapActions {
            listOf("", "D", "B", "W", "M", "C", "R").forEach { code ->
                Pill(gearTitle(code), gear == code) { gear = code; selected = null }
            }
        }
        val selectedMove = options.find { it.id == selected }
        if (selectedMove != null) {
            val rationale = tr("Та же основная группа", "Same primary muscle") + ": " + source.muscle.label() +
                " · " + gearTitle(selectedMove.gear)
            Txt("→ " + selectedMove.label(), 17, Accent, true)
            Txt(rationale, 13, Muted)
            Field(tr("Причина замены (необязательно)", "Swap reason (optional)"), explanation,
                multiline = true) { explanation = it.take(800) }
            Button({ apply(selectedMove, explanation.trim().ifBlank { rationale }) },
                Modifier.fillMaxWidth().testTag("catalog15:confirm-swap")) {
                Txt(tr("Заменить", "Confirm swap"), 15, bold = true)
            }
        }
        if (options.isEmpty()) Txt(tr("Нет подходящих замен для этой группы и инвентаря.",
            "No alternatives for this group and equipment."), 14, Muted)
        options.forEach { m -> Pill(m.label() + " · " + gearTitle(m.gear), selected == m.id) { selected = m.id } }
    }
}
