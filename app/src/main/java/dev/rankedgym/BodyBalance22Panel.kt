package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun BodyBalance22Panel(value:BodyBalance22,onBodyTimeline:(()->Unit)?=null) {
    var allGroups by rememberSaveable { mutableStateOf(false) }
    fun percent(v:Double?)=v?.times(100)?.fmt()?.plus("%") ?: "—"
    fun exposure(v:Double?)=v?.fmt() ?: "—"
    Panel {
        Txt(tr("Баланс тела","Body Balance"),17,bold=true)
        Txt(tr("Сравнение игровых RP и записанной нагрузки по сторонам, не норма тела.",
            "Compares game RP and recorded side workload, not a physical symmetry standard."),13,Muted)
        PairLine(tr("Взвешенное среднее RP","Weighted average RP"),percent(value.weightedAverage))
        PairLine(tr("Среднее отклонение","Mean absolute deviation"),percent(value.weightedDeviation))
        PairLine(tr("Группы с RP","Groups with RP"),"${value.ratedGroups} / ${value.groups.size}")
        PairLine(tr("Веса доступных групп","Available group weight"),"${value.knownWeight} / ${value.possibleWeight}")
        Txt(tr("Доля шкалы RP считается от 2099. Грудь, широчайшие, квадрицепсы, задняя поверхность бедра, ягодицы и спина весят 2; остальные группы — 1.",
            "RP is scaled against 2099. Chest, lats, quads, hamstrings, glutes and back have weight 2; other groups have weight 1."),13,Muted)
        PairLine(tr("Группы с известными Л и П","Groups with both L and R recorded"),value.pairedGroups.toString())
        PairLine(tr("Доля левой стороны (Л + П)","Left share (L + R)"),percent(value.weightedLeftFraction))
        Txt(tr("Взвешенные подходы: Л — левая, П — правая, ? — сторона не записана. «—» означает нет данных, не 0.",
            "Weighted sets: L — left, R — right, ? — side not recorded. '—' means unknown, not 0."),13,Muted)
        val known=value.groups.filter { it.rankPoints!=null || it.leftExposure!=null ||
            it.rightExposure!=null || it.unassignedExposure!=null }
        if(known.isEmpty())Txt(tr("Пока нет групп для сравнения.","No groups to compare yet."),13,Muted)
        (if(allGroups)value.groups else known).forEach { group ->
            val rank=group.rankPoints?.let { "$it RP" } ?: "—"
            val left=tr("Л","L")
            val right=tr("П","R")
            PairLine(group.muscle.label(),"$rank · $left ${exposure(group.leftExposure)} · $right ${exposure(group.rightExposure)} · ? ${exposure(group.unassignedExposure)}")
        }
        WrapActions {
            if(known.size<value.groups.size)Pill(
                if(allGroups)tr("Скрыть группы без данных","Hide unknown groups")
                else tr("Все группы","All groups"),allGroups){allGroups=!allGroups}
            if(onBodyTimeline!=null)Pill(tr("История измерений","Measurement timeline")){onBodyTimeline()}
        }
    }
}
