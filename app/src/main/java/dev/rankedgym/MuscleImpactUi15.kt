package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate

@Composable
internal fun MuscleImpactPanel15(s: State, date: LocalDate) {
    val weights = remember(s.sets, s.sessions, date) {
        accumulateMuscleImpact15(s.rankWork(), date.minusDays(6), date)
    }
    var groupName by rememberSaveable { mutableStateOf(Muscle.CHEST.name) }
    var showGroups by rememberSaveable { mutableStateOf(false) }
    val group = Muscle.valueOf(groupName)
    val subgroups = BodyTaxonomy15.subgroups(group)
    Panel {
        Txt(tr("Нагрузка по сторонам", "Training by side"), 18, bold = true)
        Txt(tr("7 дней, взвешенные рабочие подходы, не RP.", "7 days, weighted working sets, not RP."), 13, Muted)
        Pill(group.label()) { showGroups = true }
        if (weights.combined.groups.isEmpty()) {
            Txt(tr("Нет рабочих подходов за этот период.", "No working sets in this period."), 14, Muted)
        } else {
            fun value(raw: Double?) = raw?.takeIf { it > 0.0 }?.inputText() ?: "—"
            PairLine(tr("Вместе", "Combined"), value(weights.combined.groups[group]))
            PairLine(tr("Левая", "Left"), value(weights.left.groups[group]))
            PairLine(tr("Правая", "Right"), value(weights.right.groups[group]))
            PairLine(tr("Сторона не записана", "Side not recorded"), value(weights.unspecified.groups[group]))
            if (subgroups.isNotEmpty()) {
                Txt(tr("Подгруппы", "Subgroups"), 15, bold = true)
                subgroups.forEach { part ->
                    PairLine(tr(part.ru, part.en), value(weights.combined.subgroups[part.id]))
                }
                Txt(tr("Если в подходе известна только группа, нагрузка не распределяется по подгруппам.",
                    "If only the group is known, the set is not assigned to individual subgroups."), 13, Muted)
            }
        }
    }
    if (showGroups) Sheet(tr("Группа мышц", "Muscle group"), { showGroups = false }) {
        WrapActions {
            Muscle.entries.forEach { item ->
                Pill(item.label(), group == item) { groupName = item.name; showGroups = false }
            }
        }
    }
}
