package dev.rankedgym

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun workoutKind16(kind: ComplexKind16): String = when(kind) {
    ComplexKind16.DROP_SET -> tr("Дроп-сет", "Drop set")
    ComplexKind16.REST_PAUSE -> tr("Rest-pause", "Rest-pause")
    ComplexKind16.CLUSTER -> tr("Кластер", "Cluster")
}
@Composable
internal fun groupKind16(kind: GroupKind16): String = when(kind) {
    GroupKind16.SUPERSET -> tr("Суперсет", "Superset")
    GroupKind16.CIRCUIT -> tr("Круг", "Circuit")
}

@Composable
internal fun SetStructureEditor16(
    link: LinkPosition16?, complex: ComplexWorkoutSet16?, activeGroups: List<LinkPosition16>,
    weight: Double?, count: Int?, canStage: Boolean, close: () -> Unit,
    apply: (LinkPosition16?, ComplexWorkoutSet16?) -> Unit,
) {
    Sheet(tr("Связка и этапы", "Group and stages"), close) {
        var groupRaw by rememberSaveable { mutableStateOf(link?.kind?.name) }
        var groupId by rememberSaveable { mutableStateOf(link?.id ?: uid()) }
        var round by rememberSaveable { mutableStateOf((link?.round ?: 1).toString()) }
        var slot by rememberSaveable { mutableStateOf((link?.slot ?: 1).toString()) }
        fun choose(p: LinkPosition16) {
            groupRaw = p.kind.name
            groupId = p.id
            round = p.round.toString()
            val used = activeGroups.filter { it.id == p.id && it.round == p.round }.map { it.slot }
            slot = ((1..32).firstOrNull { it !in used } ?: 33).toString()
        }
        val group = groupRaw?.let(GroupKind16::valueOf)
        val none = tr("Нет", "None")
        Txt(tr("Связка", "Group"),18,bold=true)
        WrapActions {
            Pill(none, group == null) { groupRaw = null }
            GroupKind16.entries.forEach { k ->
                Pill(groupKind16(k), group == k) {
                    if (group != k) { groupRaw = k.name; groupId = uid(); round = "1"; slot = "1" }
                }
            }
        }
        if (activeGroups.isNotEmpty()) {
            Txt(tr("Добавить в существующую связку", "Join an existing group"), 14)
            WrapActions {
                activeGroups.groupBy { it.id }.values.forEach { all ->
                    val p = all.maxWith(compareBy({ it.round }, { it.slot }))
                    Pill(groupKind16(p.kind) + " · " + p.id.take(6), groupId == p.id) { choose(p) }
                }
            }
        }
        if (group != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(tr("Раунд", "Round"), round, Modifier.weight(1f), true) { round = it.take(2) }
            Field(tr("Позиция", "Slot"), slot, Modifier.weight(1f), true) { slot = it.take(2) }
        }
        data class Draft(val id:String,val mass:String,val unit:String,val reps:String,val rest:String)
        fun entry(d: Draft): String = listOf(d.id,d.mass,d.unit,d.reps,d.rest).joinToString("|")
        fun parse(x:String): Draft {
            val p=x.split('|',limit=5)
            return Draft(p[0],p[1],p[2],p[3],p[4])
        }
        fun fresh() = Draft(uid(),(weight?.takeIf { it >= 0 } ?: 0.0).inputText(),StageMass16.KG.name,
            (count?.takeIf{ it > 0 } ?: 1).toString(),"")
        var complexRaw by rememberSaveable { mutableStateOf(complex?.kind?.name) }
        var rows by rememberSaveable {
            mutableStateOf(ArrayList(complex?.stages.orEmpty().map { entry(Draft(it.id,it.mass.inputText(),
                it.unit.name,it.repetitions.toString(),it.restAfterSeconds?.toString().orEmpty())) }))
        }
        val shape = complexRaw?.let(ComplexKind16::valueOf)
        if (canStage || complex != null) {
            Txt(tr("Этапы одного подхода", "Stages within one set"),18,bold=true)
            WrapActions {
                Pill(none, shape == null) { complexRaw = null }
                ComplexKind16.entries.forEach { k ->
                    Pill(workoutKind16(k), shape == k) {
                        complexRaw = k.name
                        if (rows.isEmpty()) rows = arrayListOf(entry(fresh()),entry(fresh()))
                    }
                }
            }
        }
        if (shape != null) {
            val drafts=rows.map(::parse)
            drafts.forEachIndexed { index, draft ->
                key(draft.id) {
                    fun change(d:Draft) { rows = ArrayList(rows.toMutableList().also { it[index]=entry(d) }) }
                    Panel {
                        Txt(tr("Этап ", "Stage ") + (index+1),16,bold=true)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Field(tr("Вес", "Weight"),draft.mass,Modifier.weight(1f),true) {
                                change(draft.copy(mass=it.replace("|","").take(14)))
                            }
                            Field(tr("Повторы", "Reps"),draft.reps,Modifier.weight(1f),true) {
                                change(draft.copy(reps=it.filter(Char::isDigit).take(3)))
                            }
                            Field(tr("Пауза, с", "Rest, s"),draft.rest,Modifier.weight(1f),true) {
                                change(draft.copy(rest=it.filter(Char::isDigit).take(4)))
                            }
                        }
                        WrapActions {
                            StageMass16.entries.forEach { u ->
                                Pill(u.name, draft.unit == u.name) { change(draft.copy(unit=u.name)) }
                            }
                            if (rows.size > 2) Pill(tr("Убрать этап", "Remove stage")) {
                                rows=ArrayList(rows.filterIndexed { i, _ -> i!=index })
                            }
                        }
                    }
                }
            }
            if(rows.size<20) Pill(tr("Добавить этап","Add stage")) { rows=ArrayList(rows + entry(fresh())) }
        }
        val typedLink = if (group == null) null else runCatching {
            LinkPosition16(groupId, group, round.toInt(), slot.toInt())
        }.getOrNull()
        val typedSet = if (shape == null) null else runCatching {
            ComplexWorkoutSet16(shape, rows.map(::parse).map {
                StrengthStage16(it.id, requireNotNull(it.mass.num()), StageMass16.valueOf(it.unit),
                    it.reps.toInt(), if(it.rest.isBlank()) null else it.rest.toInt())
            })
        }.getOrNull()
        val free = typedLink == null || typedLink == link ||
            activeGroups.none { it.id==typedLink.id && it.round==typedLink.round && it.slot==typedLink.slot }
        if (!free) Txt(tr("Позиция уже занята", "This position is occupied"), 14)
        Primary(tr("Применить", "Apply"), free && (group == null || typedLink != null) && (shape == null || typedSet != null)) {
            apply(typedLink,typedSet); close()
        }
    }
}

