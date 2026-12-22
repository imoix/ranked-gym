package dev.rankedgym

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.*
import kotlinx.coroutines.delay

@Composable
fun MovementPicker(
    choices: List<Movement>,
    prior: List<Effort>,
    close: () -> Unit,
    browse: Boolean = false,
    choose: (Movement) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val book = LocalBook.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var card by remember { mutableStateOf<Movement?>(null) }
    var creating by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf<Movement?>(null) }
    val context = LocalContext.current
    val prefs = context.prefs()
    val profileStore = context.profileStore14()
    val profile by profileStore.state.collectAsState(initial = ProfileState14())
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(.86f)
                .padding(14.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardBg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(tr("Упражнения", "Exercises"), 22, bold = true, mod = Modifier.weight(1f))
                Orb(Mark.CLOSE, tr("Назад", "Back"), action = close)
            }
            Field(tr("Поиск или своё название", "Search or type a new name"), search,
                Modifier.fillMaxWidth().testTag("catalog15:search")) {
                search = it
            }
            var gear by rememberSaveable { mutableStateOf("") }
            var focus by rememberSaveable { mutableStateOf<Muscle?>(null) }
            var filters by rememberSaveable { mutableStateOf(false) }
            var homeOnly by rememberSaveable { mutableStateOf(false) }
            var compatibleOnly by rememberSaveable { mutableStateOf(false) }
            var preferredOnly by rememberSaveable { mutableStateOf(false) }
            val filtered =
                remember(choices, book, gear, focus, mode, search, homeOnly, compatibleOnly, preferredOnly, profile.settings) {
                    val order = choices.mapIndexed { i, m -> m.id to i }.toMap()
                    book.all
                        .sortedBy { order[it.id] ?: Int.MAX_VALUE }
                        .sortedByDescending { it.id in book.stars }
                        .filter {
                            (gear == "" || it.gear == gear) &&
                                (focus == null || it.muscle == focus) &&
                                book.matches(it, search) &&
                                (!homeOnly || homeEligible15(it, profile.settings.homeEquip)) &&
                                (!compatibleOnly || it.id !in book.restricted && profile.settings.exercisePreferences[it.id] != "avoid") &&
                                (!preferredOnly || it.id in book.stars || profile.settings.exercisePreferences[it.id] == "preferred") &&
                                when (mode) {
                                    3 -> it.id in book.hidden
                                    2 -> it.id.startsWith("own-") && it.id !in book.hidden
                                    1 -> it.id in book.stars && it.id !in book.hidden
                                    else -> it.id !in book.hidden
                                }
                        }
                }
            WrapActions {
                Pill(tr("+ Своё", "+ New")) {
                    source = null
                    creating = true
                }
                listOf(
                        tr("Все", "All"),
                        tr("Избранное", "Favorites"),
                        tr("Свои", "Custom"),
                        tr("Скрытые", "Hidden"),
                    )
                    .forEachIndexed { i, label -> Pill(label, mode == i) { mode = i } }
            }
            Strip {
                Pill(
                    tr("Фильтры", "Filters") + " · " + filtered.size,
                    gear != "" || focus != null || homeOnly || compatibleOnly || preferredOnly,
                ) {
                    filters = true
                }
                if (gear != "") Pill(gearTitle(gear) + " ×", true) { gear = "" }
                focus?.let { Pill(it.label() + " ×", true) { focus = null } }
            }
            if (filters)
                Sheet(tr("Фильтры", "Filters"), { filters = false }) {
                    Txt(tr("Оборудование", "Equipment"), 16, bold = true)
                    WrapActions {
                        listOf("", "D", "B", "W", "M", "C", "R").forEach { code ->
                            Pill(gearTitle(code), gear == code) { gear = code }
                        }
                    }
                    Txt(tr("Место и предпочтения", "Location and preferences"), 16, bold = true)
                    WrapActions {
                        Pill(tr("Только домашний инвентарь", "Home equipment only"), homeOnly) { homeOnly = !homeOnly }
                        Pill(tr("Без отмеченных ограничений", "No marked restrictions"), compatibleOnly) { compatibleOnly = !compatibleOnly }
                        Pill(tr("Только предпочитаемые", "Preferred only"), preferredOnly) { preferredOnly = !preferredOnly }
                    }
                    Txt(tr("Мышцы", "Muscles"), 16, bold = true)
                    WrapActions {
                        Pill(tr("Все", "All"), focus == null) { focus = null }
                        Muscle.entries.forEach { m -> Pill(m.label(), focus == m) { focus = m } }
                    }
                    Primary(tr("Показать", "Show") + " · " + filtered.size) { filters = false }
                }
            if (filtered.isEmpty()) Txt(tr("Совпадений нет", "No matches"), 14, Muted)
            LazyColumn {
                if (
                    prior.isNotEmpty() &&
                        mode == 0 &&
                        search.isBlank() &&
                        gear == "" &&
                        focus == null && !homeOnly && !compatibleOnly && !preferredOnly
                )
                    item {
                        Strip {
                            prior
                                .distinctBy { it.movementId ?: it.name }
                                .forEach { e ->
                                    val m = e.movementId?.let(book::resolve) ?: book.find(e.name)
                                    if (m != null && m.id !in book.hidden && m.id !in book.restricted &&
                                        profile.settings.exercisePreferences[m.id] != "avoid") {
                                        Pill(m.label()) { if (browse) card = m else choose(m) }
                                    }
                                }
                        }
                    }
                items(filtered, key = { it.id }) { m ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).testTag("catalog15:row:" + m.id)
                                .clickable { if (browse || mode == 3) card = m else choose(m) }
                                .padding(vertical = 12.dp)
                        ) {
                            Txt(m.label(), 16, bold = true)
                            Txt(m.muscle.label() + " · " + gearTitle(m.gear), 13, Muted)
                        }
                        if (!browse) {
                            val info =
                                tr("Прогресс и настройки", "Progress and options") +
                                    " · " +
                                    m.label()
                            Box(
                                Modifier.padding(end = 4.dp).semantics(mergeDescendants = true) {
                                    contentDescription = info
                                }
                            ) {
                                Pill("•••") { card = m }
                            }
                        }
                        val favorite =
                            (if (m.id in book.stars) tr("Убрать из избранного", "Unfavorite")
                            else tr("В избранное", "Favorite")) + " · " + m.label()
                        Box(
                            Modifier.semantics(mergeDescendants = true) {
                                contentDescription = favorite
                            }
                        ) {
                            Pill(if (m.id in book.stars) "★" else "☆", m.id in book.stars) {
                                prefs.updateBook(
                                    book.copy(
                                        stars =
                                            if (m.id in book.stars) book.stars - m.id
                                            else book.stars + m.id
                                    )
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = Line)
                }
            }
        }
    }
    card?.let { m ->
        ProgressCard(
            m,
            { card = null },
            {
                card = null
                source = m
                creating = true
            },
        )
    }
    if (creating)
        CreateMovement(if (source == null) search else "", source, { creating = false }) { m ->
            creating = false
            if (browse) {
                mode = 2
                search = ""
                card = m
            } else choose(m)
        }
}

