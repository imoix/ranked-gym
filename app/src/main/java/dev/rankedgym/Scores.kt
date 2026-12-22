package dev.rankedgym

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Suppress("UNUSED_PARAMETER")
fun State.scores(c: Context, date: LocalDate): Scores =
    Ranks.calculate(rankWork(), date, rankPolicy13())

private val rankPalette =
    listOf(0xfff05454, 0xfffc9036, 0xffeec848, 0xff50db86, 0xff468dfa, 0xffae63ff, 0xffffc036).map { Color(it) }
private val noScoreTint = Color(0xffaaa7b5)

fun rankTint(points: Int?): Color =
    points?.let { rankPalette[it.coerceIn(0, 2099) / 300] } ?: noScoreTint

fun recoveryTint(estimate: RecoveryEstimate13?): Color =
    estimate?.let { rankPalette[it.band.ordinal] } ?: noScoreTint

@Composable
fun rankLabel(points: Int?): String {
    val rank = Metrics.rank(points) ?: return tr("Без оценки", "Unrated")
    val names = if (LocalEnglish.current)
        listOf("Poor", "Fair", "Good", "Excellent", "Amazing", "Incredible", "Impossible")
    else
        listOf("Плохо", "Нормально", "Хорошо", "Отлично", "Изумительно", "Невероятно", "Невозможно")
    return names[rank.first] + " " + listOf("I", "II", "III")[rank.second - 1]
}

@Composable
fun RankBar(points: Int?, compact: Boolean = false) {
    val color = rankTint(points)
    val percent = Metrics.rank(points)?.third ?: 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Txt(rankLabel(points), if (compact) 16 else 20, color, true, Modifier.weight(1f))
        if (points != null) Txt("$points RP  ·  $percent%", 14, White, true)
    }
    if (points != null)
        LinearProgressIndicator(
            progress = { percent / 100f },
            color = color,
            trackColor = Line,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
        )
}

@Composable
fun ScoreDetails(timeline: RankUiTimeline, onDiary: (String) -> Unit, onPolicy: (() -> Unit)? = null) {
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var showBody by rememberSaveable { mutableStateOf(false) }
    Panel {
        Txt(tr("Общий ранг", "Overall rank"), 17, bold = true)
        if (timeline.snapshot == null) Txt(tr("Рейтинг рассчитывается…", "Calculating rank…"), 14, Muted)
        else RankBar(timeline.scores.body)
        WrapActions {
            RankTimelinePicker(timeline)
            Pill(tr("История тела", "Body rank history")) { showBody = true }
            if (onPolicy != null) Pill(tr("Перерывы и пределы", "Breaks and limits"), action = onPolicy)
        }
        if (timeline.snapshot != null) {
            val rated = timeline.scores.groups.size
            Txt(tr("Игровая оценка: $rated из 20 групп.", "Game score: $rated of 20 groups."), 13, Muted)
            Muscle.entries.forEach { m ->
                val points = timeline.scores.groups[m]?.rp
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { group = m.name }.padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(m.label(), 14, White, mod = Modifier.weight(1f))
                    val labels = rankLabel(points)
                    Txt(if (points == null) labels else "$labels · $points RP", 13, rankTint(points), true)
                }
            }
        }
    }
    group?.let(Muscle::valueOf)?.let { m ->
        Sheet(m.label(), { group = null }) {
            RankTimelinePicker(timeline)
            RankHistoryDetails(timeline, m) { group = null; onDiary(it) }
        }
    }
    if (showBody) Sheet(tr("История тела", "Body rank history"), { showBody = false }) {
        RankTimelinePicker(timeline)
        RankHistoryDetails(timeline, null) { showBody = false; onDiary(it) }
    }
}
