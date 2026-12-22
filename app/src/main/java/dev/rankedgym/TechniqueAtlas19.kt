package dev.rankedgym

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

data class TechniqueClipPhase19(val label: TechniqueWords19, val fraction: Float)

/** A renderer can supply an authored asset only after validating it locally. */
data class TechniqueClipSpec19(
    val movementId: String,
    val equipment: String,
    val durationMillis: Long,
    val phases: List<TechniqueClipPhase19>,
    val assetRevision: String,
) {
    fun supports(m: Movement): Boolean =
        movementId == m.id && equipment == m.equipment && byCode[m.id]?.muscle == m.muscle &&
            valid()
    fun valid(): Boolean =
        movementId.isNotBlank() && equipment.isNotBlank() && assetRevision.isNotBlank() &&
            durationMillis in 250L..180_000L && phases.size in 2..16 && phases.first().fraction == 0f &&
            phases.all { it.fraction.isFinite() && it.fraction in 0f..1f &&
                it.label.ru.isNotBlank() && it.label.en.isNotBlank() } &&
            phases.zipWithNext().all { (a,b) -> a.fraction < b.fraction }
}

data class TechniqueClipFrame19(
    val fraction: Float,
    val rotationDegrees: Float,
    val highlight: Boolean,
)

data class TechniqueProgress19(val fraction: Float, val playing: Boolean)

fun advanceTechnique19(
    playing: Boolean, current: Float, deltaMillis: Double, durationMillis: Long, speed: Float, repeat: Boolean,
): TechniqueProgress19 {
    val at = current.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    if (!playing || !deltaMillis.isFinite() || deltaMillis <= 0 ||
        durationMillis <= 0 || speed !in .25f..2f) return TechniqueProgress19(at, playing)
    val next = at + deltaMillis / durationMillis * speed
    return if (repeat) TechniqueProgress19((next % 1.0).toFloat(), true)
        else TechniqueProgress19(next.coerceAtMost(1.0).toFloat(), next < 1.0)
}

/**
 * Standalone sheet. Keep Training in composition when opening: the playback lifecycle does not
 * mutate inputs or timer, and pausing video never pauses rest.
 */
@Composable
fun TechniqueAtlas19(
    movement: Movement,
    close: () -> Unit,
    clip: TechniqueClipSpec19? = null,
    renderClip: (@Composable (TechniqueClipFrame19, () -> Unit) -> Unit)? = null,
) {
    val content = movement.releaseTechniqueText19()
    val english = LocalEnglish.current
    val usable = clip?.takeIf { it.supports(movement) && renderClip != null }
    var failed by remember(movement.id, clip?.assetRevision) { mutableStateOf(false) }
    val book = LocalBook.current
    val store = LocalContext.current.profileStore14()
    val profile by store.state.collectAsState(initial = ProfileState14())
    Sheet(tr("Техника", "Technique") + " · " + movement.label(), close) {
        if (usable != null && !failed && renderClip != null) {
            Txt(tr("Черновой 3D-показ. Проверки инструктором пока нет.",
                "Draft 3D demonstration. Not yet reviewed by an instructor."), 14, Accent, true,
                Modifier.testTag("tech19:clip-unreviewed"))
            TechniquePlayer19(usable, renderClip) { failed = true }
        } else {
            Txt(
                if (failed || (clip != null && usable == null))
                    if (content != null) tr("Клип не открылся. Текст остаётся доступен.", "The clip couldn't open. Text remains available.")
                    else tr("Клип не открылся. Дневник остаётся доступен.", "The clip couldn't open. The diary remains available.")
                else tr("Готового 3D-клипа для этого движения пока нет.", "No finished 3D clip is available for this movement yet."),
                14, Muted, mod = Modifier.testTag("tech19:no-clip"),
            )
        }

        if (content == null) {
            Txt(tr(
                "Для этой карточки и оборудования текста пока нет. Инструкция от другого упражнения не подставляется.",
                "No text is available for this card and equipment yet. Instructions from a different exercise are not substituted.",
            ), 15, White, mod = Modifier.testTag("tech19:no-text"))
        } else {
            Txt(tr(
                "Черновик для взрослых. Сверен с открытым источником, независимой проверки инструктором пока нет.",
                "Adult exercise draft. Checked against a public reference, but not yet independently reviewed by an instructor.",
            ), 14, Accent, true, Modifier.testTag("tech19:draft"))
            listOf(
                tr("Оборудование и настройка", "Equipment and setup") to content.setup,
                tr("Исходное положение", "Starting position") to content.position,
                tr("Движение", "Movement phases") to content.movement,
                tr("Дыхание", "Breathing") to content.breathing,
                tr("Амплитуда", "Range of motion") to content.range,
                tr("Частые ошибки", "Common mistakes") to content.mistakes,
                tr("Что учесть", "Precautions") to content.limits,
            ).forEach { (heading, words) ->
                Txt(heading, 16, White, true)
                Txt(words.inLanguage(english), 15)
            }
            val alternate = book.resolve(content.alternativeId)
            if (alternate != null && alternate.id !in book.hidden && alternate.id !in book.restricted &&
                alternate.muscle == movement.muscle && profile.settings.exercisePreferences[alternate.id] != "avoid" &&
                (profile.settings.facility != "home" || homeEligible15(alternate, profile.settings.homeEquip))) {
                Txt(tr("Вариант для этой группы", "Alternative for this group"), 16, White, true)
                Txt(alternate.label() + " · " + gearTitle(alternate.gear), 15)
                Txt(tr("Проверь наличие инвентаря и свои ограничения. Вес и настройки не переносятся.",
                    "Check your equipment and restrictions. Do not transfer the load or settings."), 13, Muted)
            }
            Txt(tr("Источник: ", "Source: ") + content.source.organization + " · " + content.sourceCheckedOn, 13, Muted)
            Txt(content.source.url, 12, Muted)
        }
    }
}

@Composable
private fun TechniquePlayer19(
    clip: TechniqueClipSpec19,
    render: @Composable (TechniqueClipFrame19, () -> Unit) -> Unit,
    onBroken: () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var playing by remember(clip.assetRevision) { mutableStateOf(false) }
    var fraction by rememberSaveable(clip.assetRevision) { mutableFloatStateOf(0f) }
    var speed by rememberSaveable(clip.assetRevision) { mutableFloatStateOf(1f) }
    var looping by rememberSaveable(clip.assetRevision) { mutableStateOf(true) }
    var rotation by rememberSaveable(clip.assetRevision) { mutableFloatStateOf(if (clip.movementId == TechniqueLowCable19.MOVEMENT_ID) 62f else 0f) }
    var highlighted by rememberSaveable(clip.assetRevision) { mutableStateOf(true) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            foreground = event == Lifecycle.Event.ON_RESUME || lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) {
                foreground = false
                playing = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(playing, foreground, speed, looping, clip.assetRevision) {
        var previous = 0L
        while (playing && foreground) withFrameNanos { frame ->
            if (previous != 0L) {
                val elapsed = (frame - previous).coerceAtMost(250_000_000L) / 1_000_000.0
                val next = advanceTechnique19(playing, fraction, elapsed, clip.durationMillis, speed, looping)
                fraction = next.fraction
                playing = next.playing
            }
            previous = frame
        }
    }

    val sceneName = tr("3D-показ техники", "3D technique view")
    Box(Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 330.dp)
        .clip(RoundedCornerShape(18.dp)).background(Ink)
        .semantics { contentDescription = sceneName }.testTag("tech19:clip")) {
        render(TechniqueClipFrame19(fraction, rotation, highlighted)) { playing = false; onBroken() }
    }
    val english = LocalEnglish.current
    val active = clip.phases.last { it.fraction <= fraction.coerceIn(0f, 1f) }
    Txt(tr("Фаза: ", "Phase: ") + active.label.inLanguage(english), 15, Accent, true)
    val seek = tr("Момент клипа", "Clip position")
    Slider(value = fraction, onValueChange = { playing = false; fraction = it },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = seek }.testTag("tech19:seek"))
    WrapActions {
        TextButton({ if (foreground) { if (fraction >= 1f) fraction = 0f; playing = !playing } },
            Modifier.testTag("tech19:play"), enabled = foreground) {
            Txt(if (playing) tr("Пауза", "Pause") else tr("Воспроизвести", "Play"), 14, Accent)
        }
        listOf(.5f, 1f, 1.5f).forEach { rate ->
            FilterChip(speed == rate, { speed = rate }, label = {
                val word = when(rate) { .5f -> tr("0,5×", "0.5×"); 1f -> "1×"; else -> tr("1,5×", "1.5×") }
                Txt(word, 14)
            })
        }
        FilterChip(looping, { looping = !looping }, label = { Txt(tr("Повтор", "Repeat"), 14) },
            modifier = Modifier.testTag("tech19:repeat"))
        FilterChip(highlighted, { highlighted = !highlighted },
            label = { Txt(tr("Подсветка", "Highlight"), 14) },
            modifier = Modifier.testTag("tech19:highlight"))
    }
    WrapActions {
        Pill(tr("Повернуть влево", "Rotate left")) { rotation = (rotation + 315f) % 360f }
        Pill(tr("Повернуть вправо", "Rotate right")) { rotation = (rotation + 45f) % 360f }
        if (rotation != 0f) Pill(tr("Сбросить ракурс", "Reset view")) { rotation = 0f }
    }
    WrapActions {
        clip.phases.forEachIndexed { index, phase ->
            TextButton({ playing = false; fraction = phase.fraction },
                Modifier.testTag("tech19:phase:" + index)) {
                Txt(phase.label.inLanguage(english), 14, if (phase == active) Accent else White)
            }
        }
    }
}
