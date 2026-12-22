package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

fun Double.inputText() = toBigDecimal().stripTrailingZeros().toPlainString()

@Composable
fun RatingPicker(rpe: Boolean, score: Int?, switch: (Boolean) -> Unit, select: (Int?) -> Unit) {
    WrapActions {
        listOf(false, true).forEach { mode ->
            Pill(if (mode) "RPE" else "RIR", mode == rpe) {
                if (mode != rpe) {
                    switch(mode)
                    select(null)
                }
            }
        }
        Txt(
            if (rpe) tr("Усилие · 10 максимум", "Effort · 10 max")
            else tr("Повторы в запасе", "Reps in reserve"),
            13,
            Muted,
        )
    }
    val values = if (rpe) 10 downTo 1 else 0..5
    values.chunked(if (rpe) 5 else 6).forEach { row ->
        WrapActions {
            row.forEach { n ->
                Pill(if (!rpe && n == 5) "5+" else n.toString(), score == n) {
                    select(if (score == n) null else n)
                }
            }
        }
    }
}

@Composable
fun NoteInput(text: String, workout: Boolean, update: (String) -> Unit) {
    Field(
        if (workout) tr("Заметка к тренировке", "Workout note")
        else tr("Заметка к подходу", "Set note"),
        text,
        multiline = true,
    ) {
        update(it.take(1000))
    }
}

@Composable
fun SetDetails(item: Effort, update: (Effort) -> Unit) {
    val prefs = LocalContext.current.prefs()
    var mode by
        remember(item.id) {
            mutableStateOf(
                item.rpe != null || item.rir == null && prefs.getBoolean("useRpe", false)
            )
        }
    RatingPicker(mode, item.rpe ?: item.rir, { mode = it }) { n ->
        update(item.copy(rir = if (mode) null else n, rpe = if (mode) n else null))
    }
    Field(
        tr("Отдых после, с", "Rest after, sec"),
        item.restSec?.toString().orEmpty(),
        number = true,
    ) {
        if (it.isEmpty() || it.toLongOrNull() != null)
            update(item.copy(restSec = it.toLongOrNull()))
    }
    if (!item.warmup) SetRecordFlags(
        item.assisted,
        item.techniqueViolation,
        { update(item.copy(assisted = it)) },
        { update(item.copy(techniqueViolation = it)) },
    )
    NoteInput(item.note.orEmpty(), false) { update(item.copy(note = it.ifBlank { null })) }
}

@Composable
fun SetRecordFlags(
    assisted: Boolean,
    techniqueViolation: Boolean,
    toggleAssisted: (Boolean) -> Unit,
    toggleTechniqueViolation: (Boolean) -> Unit,
) {
    WrapActions {
        androidx.compose.material3.FilterChip(
            selected = assisted,
            onClick = { toggleAssisted(!assisted) },
            label = { Txt(tr("С помощью", "Assisted"), 13) },
        )
        androidx.compose.material3.FilterChip(
            selected = techniqueViolation,
            onClick = { toggleTechniqueViolation(!techniqueViolation) },
            label = { Txt(tr("Нарушена техника", "Form issue"), 13) },
        )
    }
    if (assisted || techniqueViolation)
        Txt(tr("Подход останется в дневнике, но не даст рекорд.", "Saved in the diary, but not eligible for records."), 13, Muted)
}

@Composable
fun SetRow(item: Effort) {
    androidx.compose.foundation.layout.Column {
        val typed = effortLoadLabel15(item)
        val staged = item.complex16()
        if(staged != null) {
            Txt(exercise(item.name)?.label() ?: item.name,15,bold=true)
            Txt(workoutKind16(staged.kind) + " · " + staged.stages.size + tr(" этапа"," stages"),14,Muted)
            staged.stages.forEachIndexed { i, step ->
                val rest = step.restAfterSeconds?.let { tr(" · отдых ", " · rest ") + clock(it.toLong()) }.orEmpty()
                Txt("${i+1}. ${step.mass.inputText()} ${step.unit.name} × ${step.repetitions}$rest",13,Muted)
            }
            item.rir?.let { Txt("RIR $it",13,Muted) }
            item.rpe?.let { Txt("RPE $it",13,Muted) }
        } else if (typed == null) EffortLine(item)
        else {
            Txt(exercise(item.name)?.label() ?: item.name, 15, bold = true)
            Txt(typed, 14, Muted)
            if (item.warmup) Txt(tr("Разминка", "Warm-up"), 13, Muted)
            else if (item.kind !in listOf(SetKind.WORK, SetKind.HOLD)) Txt(item.kind.title(), 13, Muted)
            item.rir?.let { Txt("RIR $it", 13, Muted) }
            item.rpe?.let { Txt("RPE $it", 13, Muted) }
        }
        item.link16()?.let {
            Txt(groupKind16(it.kind) + tr(" · раунд "," · round ") + it.round + tr(" · позиция "," · slot ") + it.slot,13,Muted)
        }
        if (typed == null && staged == null && item.movement()?.dumbbell == true)
            Txt(
                tr("За гантель", "Per dumbbell") +
                    (item.arms?.let { " · " + it.title() } ?: "") +
                    (if (item.arms == Arms.ALTERNATE) tr(" · на руку", " · per arm") else ""),
                13,
                Muted,
            )
        item.restSec?.let { Txt(tr("Отдых · ", "Rest · ") + clock(it), 13, Accent) }
        if (item.assisted) Txt(tr("С помощью", "Assisted"), 13, Muted)
        if (item.techniqueViolation) Txt(tr("Нарушена техника", "Form issue"), 13, Muted)
        item.note?.let { Txt(it, 14, Muted, lines = 1000) }
    }
}
