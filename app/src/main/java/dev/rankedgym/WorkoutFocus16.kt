package dev.rankedgym

import androidx.compose.material3.FilterChip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal data class ScopedNoteKey16(val scope: String, val id: String)

internal fun scopedNote16(scope: String, key: String?): ScopedNoteKey16? =
    key?.takeIf { it.isNotBlank() && (scope == "PROGRAM" || scope == "MOVEMENT") }
        ?.let { ScopedNoteKey16(scope, it) }

internal fun List<WorkoutNote16>.text16(key: ScopedNoteKey16): String =
    firstOrNull { it.scope == key.scope && it.ownerId == key.id }?.text.orEmpty()

internal fun noteText16(input: String): String? =
    input.trim().take(1000).takeIf(String::isNotBlank)

/**
 * Keep the calling set editor in composition even while the touch-lock dialog is open.
 * Its saved input, live timer and session observation are not paused or reset by the lock.
 * This composable does not hand program, exercise, workout or set notes to sharing.
 */
@Composable
fun WorkoutFocusActions16(
    session: Session,
    notes: List<WorkoutNote16>,
    programKey: String?,
    movementKey: String?,
    restLabel: String?,
    onModes: (Boolean, Boolean) -> Unit,
    onWellbeing: (Int?) -> Unit,
    onNote: (String, String, String?) -> Unit,
    programLabel: String? = null,
    movementLabel: String? = null,
) {
    val focusManager = LocalFocusManager.current
    var survey by rememberSaveable(session.id) { mutableStateOf(false) }
    var noteScope by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    var noteId by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    var noteLabel by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    val program = scopedNote16("PROGRAM", programKey)
    val movement = scopedNote16("MOVEMENT", movementKey)
    fun openNote(key: ScopedNoteKey16, label: String?) {
        noteScope = key.scope
        noteId = key.id
        noteLabel = label
    }

    WrapActions {
        TextButton({ onModes(!session.focus16, false) }, Modifier.testTag("focus16:toggle"),
            enabled = !session.touchLock16) {
            Txt(if (session.focus16) tr("Фокус включён", "Focus on")
                else tr("Режим фокуса", "Focus mode"), 14, Accent, true)
        }
        TextButton({
            focusManager.clearFocus()
            onModes(session.focus16, true)
        }, Modifier.testTag("focus16:lock"), enabled = !session.touchLock16) {
            Txt(tr("Заблокировать касания", "Lock touches"), 14, Accent, true)
        }
    }
    WrapActions {
        TextButton({ survey = true }, Modifier.testTag("focus16:wellbeing"), enabled = !session.touchLock16) {
            val rating = session.wellbeing16?.let { wellbeingLabel16(it) }
            Txt(if (rating == null) tr("Самочувствие", "Wellbeing")
                else tr("Самочувствие: ", "Wellbeing: ") + rating, 14, Accent)
        }
        if (program != null) TextButton({ openNote(program, programLabel) },
            Modifier.testTag("focus16:note:program"), enabled = !session.touchLock16) {
            Txt(tr("Заметка программы", "Program note"), 14, Accent)
        }
        if (movement != null) TextButton({ openNote(movement, movementLabel) },
            Modifier.testTag("focus16:note:movement"), enabled = !session.touchLock16) {
            Txt(tr("Заметка упражнения", "Exercise note"), 14, Accent)
        }
    }
    if (session.focus16) Txt(tr(
        "Фокус оставляет запись подхода и отдых. Вернуть обычный вид можно этой же кнопкой.",
        "Focus keeps set logging and rest on screen. Use the same button to return to the full view.",
    ), 13, Muted)

    if (session.touchLock16) {
        WorkoutTouchLock16(session, restLabel) { onModes(session.focus16, false) }
    } else {
        if (survey) WorkoutWellbeing16(session.wellbeing16, { survey = false }) {
            onWellbeing(it)
            survey = false
        }
        val key = noteScope?.let { scopedNote16(it, noteId) }
        if (key != null) {
            fun close() { noteScope = null; noteId = null; noteLabel = null }
            WorkoutScopedNote16(key, noteLabel, notes.text16(key), ::close) {
                onNote(key.scope, key.id, it)
                close()
            }
        }
    }
}

/** An app dialog, not an Android/device lock. Nothing underneath receives accidental taps. */
@Composable
fun WorkoutTouchLock16(session: Session, restLabel: String?, onUnlock: () -> Unit) {
    // A recreated lock always starts on the safer first ("request unlock") state.
    var confirming by remember(session.id) { mutableStateOf(false) }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    .background(CardBg, shape).border(1.dp, GlassEdge, shape)
                    .verticalScroll(rememberScrollState()).padding(22.dp)
                    .testTag("focus16:shield"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Txt(tr("Касания заблокированы", "Touches locked"), 21, White, true,
                    Modifier.semantics { heading() })
                Txt(session.title, 16, White)
                if (!restLabel.isNullOrBlank()) Txt(restLabel, 20, Accent, true)
                Txt(tr(
                    "Подходы не изменятся, таймер продолжит работу. Эта блокировка действует только в дневнике.",
                    "Sets cannot change while locked. The timer keeps running. Only the workout diary is locked.",
                ), 14, Muted)
                if (!confirming) {
                    OutlinedButton({ confirming = true },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus16:unlock-request")) {
                        Txt(tr("Разблокировать касания", "Unlock touches"), 15, White, true)
                    }
                } else {
                    Txt(tr("Вернуть управление дневником?", "Restore control of the diary?"), 15, White, true)
                    OutlinedButton({ confirming = false },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus16:keep-locked")) {
                        Txt(tr("Оставить заблокированным", "Keep locked"), 15, White)
                    }
                    Button(onClick = onUnlock,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus16:unlock-confirm")) {
                        Txt(tr("Да, открыть дневник", "Yes, open diary"), 15, White, true)
                    }
                }
            }
        }
    }
}

@Composable
fun WorkoutWellbeingBadge16(value: Int?) {
    value?.takeIf { it in 1..5 }?.let { PairLine(tr("Самочувствие", "Wellbeing"), wellbeingLabel16(it)) }
}

@Composable
private fun wellbeingLabel16(n: Int): String = when (n) {
    1 -> tr("Очень плохое", "Very poor")
    2 -> tr("Плохое", "Poor")
    3 -> tr("Обычное", "Okay")
    4 -> tr("Хорошее", "Good")
    5 -> tr("Отличное", "Very good")
    else -> tr("Не отмечено", "Not recorded")
}

@Composable
private fun WorkoutWellbeing16(current: Int?, close: () -> Unit, choose: (Int?) -> Unit) {
    var value by rememberSaveable { mutableStateOf(current) }
    Sheet(tr("Самочувствие", "Wellbeing"), close) {
        Txt(tr(
            "Необязательная отметка только для этой тренировки. Это не оценка здоровья и не меняет RP.",
            "An optional note for this workout only. It does not assess your health or change RP.",
        ), 14, Muted)
        WrapActions {
            (1..5).forEach { n ->
                FilterChip(
                    selected = value == n, onClick = { value = n },
                    label = { Txt(wellbeingLabel16(n), 14) },
                    modifier = Modifier.testTag("focus16:wellbeing:" + n),
                )
            }
        }
        Button({ choose(value) },
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus16:wellbeing-save"),
            enabled = (value ?: 0) in 1..5) { Txt(tr("Сохранить", "Save"), 15, White, true) }
        if (current != null)
            TextButton({ choose(null) }, Modifier.testTag("focus16:wellbeing-clear")) {
                Txt(tr("Убрать отметку", "Clear rating"), 14, Accent)
            }
        TextButton(close, Modifier.testTag("focus16:wellbeing-skip")) {
            Txt(tr("Не сейчас", "Not now"), 14, Muted)
        }
    }
}

@Composable
private fun WorkoutScopedNote16(
    key: ScopedNoteKey16, label: String?, initial: String, close: () -> Unit, save: (String?) -> Unit,
) {
    var value by rememberSaveable(key.scope, key.id) { mutableStateOf(initial) }
    val title = if (key.scope == "PROGRAM") tr("Заметка программы", "Program note")
        else tr("Заметка упражнения", "Exercise note")
    Sheet(title, close) {
        if (!label.isNullOrBlank()) Txt(label, 17, White, true)
        Txt(tr(
            "Эта заметка сохраняется для этого раздела. Она не попадает в отчёт или запрос к ИИ.",
            "This note stays with this item. It is not included in reports or AI requests.",
        ), 14, Muted)
        Field(title, value, Modifier.fillMaxWidth().testTag("focus16:note-input"), multiline = true) {
            value = it.take(1000)
        }
        Button({ save(noteText16(value)) },
            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("focus16:note-save")) {
            Txt(tr("Сохранить заметку", "Save note"), 15, White, true)
        }
        if (initial.isNotBlank()) TextButton({ save(null) }, Modifier.testTag("focus16:note-clear")) {
            Txt(tr("Убрать заметку", "Remove note"), 14, Accent)
        }
    }
}
