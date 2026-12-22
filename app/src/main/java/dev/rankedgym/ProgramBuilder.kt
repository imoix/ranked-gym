package dev.rankedgym

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit

@Composable
fun targetText(t: Target): String {
    val m = LocalBook.current.find(t.name)
    if (t.steps.isNotEmpty())
        return t.sets.toString() +
            tr(" раб.", " work") +
            (if (t.warmCount() > 0) " + " + t.warmCount() + tr(" разм.", " warm") else "")
    val unit = if (m?.defaultKind() == SetKind.HOLD) tr(" с", " s") else ""
    return "${t.sets} × ${t.reps}" +
        unit +
        (t.kg?.let { " · " + it.inputText() + tr(" кг", " kg") } ?: "")
}

@Composable
fun PlanLine(t: Target) {
    val book = LocalBook.current
    val m = book.find(t.name)
    val label = m?.label() ?: t.name
    val warning = m?.id in book.hidden
    Txt(label, 15, if (warning) Accent else White, true)
    t.steps.forEach { Txt(goalText(it, m?.defaultKind() == SetKind.HOLD), 14, Muted) }
    Txt(
        targetText(t) + (if (warning) tr(" · исключено", " · excluded") else ""),
        14,
        if (warning) Accent else Muted,
    )
}

@Composable
private fun Ask(title: String, action: String, close: () -> Unit, apply: () -> Unit) {
    Sheet(title, close) {
        Primary(action) {
            apply()
            close()
        }
        Pill(tr("Отмена", "Cancel")) { close() }
    }
}

@Composable
private fun SaveAs(initial: String, used: Set<String>, close: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val label = name.trim()
    Sheet(tr("Сохранить в библиотеку", "Save to library"), close) {
        Field(tr("Название", "Name"), name) { name = it.take(40) }
        if (label in used)
            Txt(
                tr("Сохранённая копия будет заменена.", "This will overwrite the saved copy."),
                14,
                Accent,
            )
        Primary(
            if (label in used) tr("Перезаписать", "Overwrite") else tr("Сохранить", "Save"),
            label.isNotEmpty() && label.none { it.isISOControl() },
        ) {
            save(label)
            close()
        }
    }
}

@Composable
private fun Order(index: Int, size: Int, move: (Int) -> Unit) {
    if (index > 0) Pill(tr("↑ Выше", "↑ Up")) { move(index - 1) }
    if (index < size - 1) Pill(tr("↓ Ниже", "↓ Down")) { move(index + 1) }
}

@Composable
fun ProgramBuilder(close: () -> Unit) {
    val prefs = LocalContext.current.prefs()
    val book = LocalBook.current
    val original = remember { prefs.plan() }
    var days by rememberSaveable { mutableStateOf(original) }
    var shelf by remember { mutableStateOf(readShelf(prefs.getString("programShelf", null), book)) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var seed by rememberSaveable { mutableStateOf(PlanDay("", emptyList())) }
    var screen by rememberSaveable { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<Int?>(null) }
    var delete by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var undo by remember { mutableStateOf<List<PlanDay>?>(null) }
    var savedMessage by remember { mutableStateOf("") }
    val raw = remember(days) { planJson(days) }
    val valid =
        remember(days, book) {
            days.isNotEmpty() &&
                days.available(book) &&
                runCatching { parsePlan(raw, book) }.isSuccess
        }
    fun store(next: ProgramShelf) {
        prefs.edit { putString("programShelf", next.encode(book)) }
        shelf = next
    }
    fun load(next: List<PlanDay>) {
        savedMessage = ""
        undo = days
        days = next
        screen = ""
    }
    fun exit() {
        if (days != original) discard = true else close()
    }
    fun add(day: PlanDay) {
        seed = day.copy(title = freshTitle(day.title, days.map { it.title }))
        editing = days.size
        screen = ""
    }
    Sheet(tr("Мой план", "My plan"), ::exit) {
        WrapActions {
            Pill(tr("Библиотека", "Programs")) { screen = "library" }
            Pill("JSON") { screen = "json" }
            if (days.isNotEmpty()) Pill(tr("С нуля", "New")) { load(emptyList()) }
            if (undo != null)
                Pill(tr("Отменить загрузку", "Undo load")) {
                    days = undo!!
                    undo = null
                }
        }
        if (days.isEmpty()) {
            Txt(
                tr(
                    "Добавь день или начни с шаблона. До подтверждения действует прежний цикл.",
                    "Add a day or start from a template. Your current rotation stays active until you apply.",
                ),
                15,
                Muted,
            )
            val ppl = templates(book).filter { it.title in split }
            if (ppl.isNotEmpty()) Primary(tr("Взять шаблон PPL", "Use PPL template")) { load(ppl) }
        } else {
            PairLine(tr("Дней в цикле", "Days per cycle"), days.size.toString())
            days.forEachIndexed { i, day ->
                Panel {
                    Txt("${i+1}  ·  " + day.title, 18, bold = true)
                    Txt(
                        tr("Упражнения · ", "Exercises · ") +
                            day.items.size +
                            "   /   " +
                            tr("Подходы · ", "Sets · ") +
                            day.items.sumOf { it.sets },
                        14,
                        Muted,
                    )
                    if (!listOf(day).available(book))
                        Txt(
                            tr("Замени исключённые упражнения", "Replace excluded exercises"),
                            14,
                            Accent,
                        )
                    WrapActions {
                        Pill(tr("Изменить", "Edit"), true) {
                            seed = day
                            editing = i
                        }
                        Order(i, days.size) {
                            days = days.moved(i, it)
                            undo = null
                        }
                        if (days.size < 31) Pill(tr("Копия", "Copy")) { add(day) }
                        Pill(tr("Убрать", "Remove")) { remove = i }
                    }
                }
            }
        }
        if (days.size < 31)
            WrapActions {
                Pill(tr("+ День", "+ Day"), true) { add(PlanDay("", emptyList())) }
                Pill(tr("Шаблоны дней", "Day templates")) { screen = "templates" }
            }
        if (savedMessage.isNotEmpty())
            Txt(tr("Сохранено · ", "Saved · ") + savedMessage, 14, Accent)
        if (days.isNotEmpty()) {
            if (raw.length > 50000)
                Txt(
                    tr(
                        "Сократи план до 50 000 символов JSON.",
                        "Shorten the plan to 50,000 JSON characters.",
                    ),
                    14,
                    Accent,
                )
            Primary(tr("Проверить план", "Review plan"), valid) { screen = "review" }
            if (valid) Pill(tr("Сохранить копию", "Save a copy")) { screen = "save" }
        }
        if (original.isNotEmpty())
            Pill(tr("Вернуть цикл PPL", "Restore PPL rotation")) { screen = "reset" }
    }
    editing?.let { i ->
        DayBuilder(
            seed,
            days.filterIndexed { j, _ -> i != j }.map { it.title },
            { editing = null },
            { title, day ->
                store(shelf.copy(days = shelf.days + (title to planJson(listOf(day)))))
            },
            shelf.days.keys,
        ) { day ->
            days = days.toMutableList().apply { if (i == size) add(day) else set(i, day) }
            editing = null
            undo = null
        }
    }
    remove?.let { i ->
        Ask(days[i].title, tr("Убрать день", "Remove day"), { remove = null }) {
            days = days.filterIndexed { j, _ -> i != j }
            undo = null
        }
    }
    if (discard)
        Ask(
            tr("Выйти без применения?", "Discard changes?"),
            tr("Выйти", "Discard"),
            { discard = false },
            close,
        )
    val back = { screen = "" }
    when (screen) {
        "json" -> PlanEditor({ load(it) }, back)
        "reset" ->
            Ask(
                tr("Вернуть цикл без целей?", "Restore rotation without targets?"),
                tr("Вернуть PPL", "Restore PPL"),
                back,
            ) {
                prefs.edit {
                    putString("priorPlan", prefs.getString("plan", null))
                    remove("plan")
                }
                close()
            }
        "save" ->
            SaveAs("", shelf.programs.keys, back) { n ->
                store(shelf.copy(programs = shelf.programs + (n to raw)))
                savedMessage = n
            }
        "review" ->
            Sheet(tr("Предпросмотр", "Review"), back) {
                Txt(
                    tr(
                        "Новый цикл заменит текущий. История останется.",
                        "The new rotation replaces your current plan. Workout history stays intact.",
                    ),
                    14,
                    Muted,
                )
                days.forEach { day ->
                    Txt(day.title, 18, Accent, true)
                    day.items.forEach { PlanLine(it) }
                }
                Primary(tr("Применить план", "Apply plan"), valid) {
                    val prior = prefs.getString("plan", null)
                    prefs.edit {
                        if (prior != null && prior != raw) putString("priorPlan", prior)
                        putString("plan", raw)
                    }
                    close()
                }
            }
        "templates",
        "library" -> {
            val isDay = screen == "templates"
            Sheet(
                if (isDay) tr("Шаблоны дней", "Day templates") else tr("Программы", "Programs"),
                back,
            ) {
                val entries = if (isDay) shelf.days else shelf.programs
                if (isDay) {
                    Txt(tr("Готовые примеры · 3 × 10", "Starting examples · 3 × 10"), 14, Muted)
                    WrapActions { templates(book).forEach { d -> Pill(d.title) { add(d) } } }
                } else {
                    prefs.getString("priorPlan", null)?.let { previous ->
                        Pill(tr("Предыдущий план", "Previous plan")) {
                            load(parsePlan(previous, book))
                        }
                    }
                }
                if (entries.isEmpty())
                    Txt(
                        if (isDay)
                            tr(
                                "Сохрани день как шаблон в редакторе дня.",
                                "Save a template from the day editor.",
                            )
                        else
                            tr(
                                "Сохрани копию программы, чтобы открыть её здесь.",
                                "Save a copy of a program to see it here.",
                            ),
                        14,
                        Muted,
                    )
                entries.forEach { (name, json) ->
                    HorizontalDivider(color = Line)
                    Txt(name, 16, bold = true)
                    WrapActions {
                        Pill(if (isDay) tr("Добавить", "Add") else tr("Открыть", "Open"), true) {
                            val loaded = parsePlan(json, book)
                            if (isDay) add(loaded.single()) else load(loaded)
                        }
                        Pill(tr("Удалить", "Delete")) { delete = isDay to name }
                    }
                }
            }
        }
    }
    delete?.let { (isDay, n) ->
        Ask(n, tr("Удалить из библиотеки", "Delete from library"), { delete = null }) {
            store(
                if (isDay) shelf.copy(days = shelf.days - n)
                else shelf.copy(programs = shelf.programs - n)
            )
        }
    }
}

@Composable
internal fun DayBuilder(
    seed: PlanDay,
    titles: List<String>,
    close: () -> Unit,
    saveTemplate: (String, PlanDay) -> Unit,
    templates: Set<String>,
    locked: Boolean = false,
    fits: (PlanDay) -> Boolean = { true },
    apply: (PlanDay) -> Unit,
) {
    val book = LocalBook.current
    var title by rememberSaveable { mutableStateOf(seed.title) }
    var rows by rememberSaveable { mutableStateOf(seed.items) }
    var picker by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by rememberSaveable { mutableStateOf<Pair<Int, Target>?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    val day = PlanDay(title.trim(), rows)
    val valid =
        day.title.isNotBlank() &&
            day.title !in titles &&
            day.title.none { it.isISOControl() } &&
            rows.isNotEmpty()
    fun exit() {
        if (day != seed) discard = true else close()
    }
    Sheet(tr("День программы", "Training day"), ::exit) {
        if (locked) Txt(title, 18, Accent, true)
        else Field(tr("Название дня", "Day title"), title) { title = it.take(40) }
        if (day.title in titles)
            Txt(tr("Такой день уже есть", "Day title already used"), 14, Accent)
        rows.forEachIndexed { i, t ->
            HorizontalDivider(color = Line)
            PlanLine(t)
            WrapActions {
                Pill(tr("Цель", "Target"), true) { editing = i to t }
                Order(i, rows.size) { rows = rows.moved(i, it) }
                Pill(tr("Заменить", "Replace")) { picker = i }
                Pill(tr("Убрать", "Remove")) { rows = rows.filterIndexed { j, _ -> j != i } }
            }
        }
        if (rows.size < 30) Pill(tr("+ Упражнение", "+ Exercise"), true) { picker = rows.size }
        val fitsWeek = remember(day) { fits(day) }
        if (!fitsWeek)
            Txt(
                tr(
                    "Превышен размер недели. Уменьши число упражнений или подходов.",
                    "Week too large. Reduce exercises or sets.",
                ),
                14,
                Accent,
            )
        Primary(tr("Готово", "Done"), valid && fitsWeek) { apply(day) }
        if (!locked && valid && listOf(day).available(book))
            Pill(tr("Сохранить как шаблон", "Save as template")) { saving = true }
        if (saved.isNotEmpty())
            Txt(tr("Шаблон сохранён · ", "Template saved · ") + saved, 14, Accent)
    }
    if (saving)
        SaveAs(day.title, templates, { saving = false }) {
            saveTemplate(it, day)
            saved = it
        }
    if (discard)
        Ask(
            tr("Отменить изменения дня?", "Discard day changes?"),
            tr("Отменить изменения", "Discard"),
            { discard = false },
            close,
        )
    picker?.let { i ->
        MovementPicker(catalogue, emptyList(), { picker = null }) { m ->
            val old = rows.getOrNull(i)
            val next =
                if (old == null || book.find(old.name)?.defaultKind() != m.defaultKind())
                    Target(m.name, old?.sets ?: 3, if (m.defaultKind() == SetKind.HOLD) 30 else 10)
                else old.replaceWith(m.name)
            editing = i to next
            picker = null
        }
    }
    editing?.let { (i, t) ->
        val m = book.find(t.name)!!
        var sets by rememberSaveable { mutableStateOf(t.sets.toString()) }
        var reps by rememberSaveable { mutableStateOf(t.reps.toString()) }
        var weight by rememberSaveable { mutableStateOf(t.kg?.inputText().orEmpty()) }
        var custom by rememberSaveable { mutableStateOf(t.steps.isNotEmpty()) }
        var detail by rememberSaveable { mutableStateOf(false) }
        var plates by remember { mutableStateOf(false) }
        val duplicate = rows.withIndex().any { it.index != i && it.value.name == m.name }
        val next = Target(m.name, sets.toIntOrNull() ?: 0, reps.toIntOrNull() ?: 0, weight.num())
        val ok =
            next.valid() &&
                (weight.isBlank() || next.kg != null) &&
                !duplicate &&
                m.id !in book.hidden
        Sheet(m.label(), { editing = null }) {
            if (duplicate)
                Txt(
                    tr("Упражнение уже есть в этом дне.", "This exercise is already in this day."),
                    14,
                    Accent,
                )
            if (m.id in book.hidden)
                Txt(
                    tr(
                        "Упражнение исключено. Выбери замену.",
                        "Excluded exercise. Choose a replacement.",
                    ),
                    14,
                    Accent,
                )
            if (!custom) {
                Field(tr("Подходы", "Sets"), sets, number = true) { sets = it }
                Field(countTitle(m.defaultKind(), null), reps, number = true) { reps = it }
                Field(weightTitle(m), weight, number = true) { weight = it }
                Txt(
                    tr(
                        "1–20 подходов, 1–200 повторов или секунд. Вес необязателен, для гантелей укажи вес одной.",
                        "1–20 sets, 1–200 reps or seconds. Weight is optional. Enter the weight of one dumbbell.",
                    ),
                    14,
                    Muted,
                )
                if (m.equipment == "B") Pill(tr("Блины", "Plates")) { plates = true }
            } else {
                PlanLine(t)
                Pill(tr("Одинаковые подходы", "Uniform sets")) { custom = false }
            }
            if ((custom || ok) && !duplicate && m.id !in book.hidden)
                Pill(tr("По подходам", "Individual sets"), true) { detail = true }
            if (!custom)
                Primary(tr("Сохранить цель", "Save target"), ok) {
                    rows = rows.toMutableList().apply { if (i == size) add(next) else set(i, next) }
                    editing = null
                }
            if (plates) Plates(weight, { plates = false }) { weight = it.inputText() }
            if (detail)
                IndividualTargets(if (custom) t else next, m, { detail = false }) { updated ->
                    rows =
                        rows.toMutableList().apply {
                            if (i == size) add(updated) else set(i, updated)
                        }
                    editing = null
                }
            Pill(tr("Выбрать другое", "Choose another")) {
                editing = null
                picker = i
            }
        }
    }
}
