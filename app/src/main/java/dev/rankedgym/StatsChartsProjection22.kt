package dev.rankedgym

import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId

/** An actual saved record contributes; null means missing, never an imputed zero. */
data class StatsAmount22(val source: StatsSource22, val value: Double?) {
    init { require(value == null || value.isFinite() && value >= 0.0) }
}

/** Water optionally supplies an authoritative complete feed. Alpha20/21 use saved Entry.water by default. */
data class StatsExtras22(
    val water: List<StatsAmount22>? = null,
    val supplementEnergy: List<StatsAmount22> = emptyList(),
)

fun buildStatsCharts22(
    state: State,
    meals: List<Meal20>,
    span: StatsSpan22,
    legacyZone: ZoneId,
    extras: StatsExtras22 = StatsExtras22(),
): List<StatsTrack22> {
    val workout = statsWorkouts22(state, span, legacyZone)
    return (workout + statsBody22(state.bodyMeasurements, span) +
        statsNutrition22(state.entries, meals, span, extras))
        .sortedWith(compareBy<StatsTrack22>({ it.metric.ordinal }, { it.titleEn.lowercase() }, { it.id }))
}

internal fun statsTrack22(
    id: String, metric: StatsMetric22, unit: StatsUnit22, ru: String, en: String, points: List<StatsPoint22>,
): StatsTrack22? = points.takeIf { it.isNotEmpty() }?.let {
    StatsTrack22(id, metric, unit, ru, en, it.sortedWith(compareBy<StatsPoint22>({ p -> p.day }, { p -> p.id })))
}

internal fun exactStatsDay22(text: String): LocalDate? =
    runCatching { LocalDate.parse(text) }.getOrNull()?.takeIf { it.year in 1..9999 && it.toString() == text }

private data class StatsWorkoutRow22(
    val effort: Effort,
    val day: LocalDate,
    val source: StatsSource22,
    val group: String,
    val labelRu: String,
    val labelEn: String,
    val mass: Double?,
    val reps: Int?,
    val seconds: Int?,
    val metres: Double?,
    val family: String,
)

private fun statsStableToken22(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())
private fun statsZone22(value: String?): String? = value?.takeIf { runCatching { ZoneId.of(it) }.isSuccess }

/** Expose shared, canonical completed-session days to chart and report projections. */
fun statsDiaryDays22(state: State, legacyZone: ZoneId): Map<String, StatsSessionDay22> {
    val zones = statsDiaryZones22(state)
    return state.history.associate { s -> s.id to statsSessionDay22(s.started, zones[s.id], legacyZone) }
}

fun Effort.validStatsEffort22(): Boolean =
    !warmup && kind != SetKind.WARMUP && (typedLoadJson == null || hasValidLoad15()) &&
        (complex16Json == null || runCatching { validateStructure16() }.isSuccess) &&
        (typedLoadJson != null || complex16Json != null || (kg.isFinite() && kg in 0.0..2000.0 &&
            if (kind == SetKind.HOLD) reps in 1..86400 else reps in 1..999))

private fun statsDiaryZones22(state: State): Map<String, String?> {
    val effortsBySession = state.sets.groupBy { it.session }
    return state.history.associate { session ->
        val oldCaptured = effortsBySession[session.id].orEmpty().asSequence().sortedWith(
            compareBy<Effort>({ it.recorded }, { it.id }),
        ).mapNotNull { statsZone22(it.rankZone) }.firstOrNull()
        session.id to (statsZone22(session.diaryZone) ?: oldCaptured)
    }
}

private fun statsWorkouts22(state: State, span: StatsSpan22, legacyZone: ZoneId): List<StatsTrack22> {
    if (state.history.isEmpty()) return emptyList()
    val zones = statsDiaryZones22(state)
    val days = statsDiaryDays22(state, legacyZone)
    // Apply the identical canonical date even when the device has since changed zones.
    val replay = state.copy(sessions = state.sessions.map { session ->
        if (session.id !in zones) session else session.copy(diaryZone = zones[session.id] ?: legacyZone.id)
    })
    val work = replay.rankWork()
    val rankedById = work.associateBy { it.eventId }
    val rows = state.complete.asSequence()
        .filter(Effort::validStatsEffort22)
        .mapNotNull { e ->
            val day = days[e.session] ?: return@mapNotNull null
            if (span.through?.let { day.date > it } == true || day.date.year !in 1..9999) return@mapNotNull null
            val w = rankedById[e.id]
            statsWorkoutRow22(e, day, w?.movement, w?.equipment)
        }.toList()
    val out = mutableListOf<StatsTrack22>()
    for ((cohort, xs) in rows.groupBy { it.group }) {
        val label = xs.maxWith(compareBy<StatsWorkoutRow22>({ it.day }, { it.effort.recorded }, { it.effort.id }))
        fun points(selector: (StatsWorkoutRow22) -> Double?) =
            xs.filter { it.day in span }.mapNotNull { e -> selector(e)?.let { statsWorkPoint22(e, it) } }
        fun add(code: String, metric: StatsMetric22, unit: StatsUnit22, data: List<StatsPoint22>,
            ru: String = label.labelRu, en: String = label.labelEn) {
            statsTrack22(code + ":" + cohort, metric, unit, ru, en, data)?.let(out::add)
        }
        add("workout:mass", StatsMetric22.WORKOUT_LOAD, StatsUnit22.KG, points { it.mass })
        add("workout:reps", StatsMetric22.REPS, StatsUnit22.REPS, points { it.reps?.toDouble() })
        add("workout:time", StatsMetric22.WORKOUT_TIME, StatsUnit22.SECONDS, points { it.seconds?.toDouble() })
        add("workout:distance", StatsMetric22.WORKOUT_DISTANCE, StatsUnit22.METRES, points { it.metres })
        add("workout:e1rm", StatsMetric22.ESTIMATED_STRENGTH, StatsUnit22.KG, points { it.effort.estimate() })
        fun prs(code: String, unit: StatsUnit22, ru: String, en: String, selector: (StatsWorkoutRow22) -> Double?) {
            val highs = statsRecordHighs22(xs.mapNotNull { e ->
                selector(e)?.let { StatsOrderedResult22(statsWorkPoint22(e, it), e.effort.recorded) }
            }, span)
            add("records:" + code, StatsMetric22.RECORDS, unit, highs, label.labelRu + " · " + ru, label.labelEn + " · " + en)
        }
        prs("e1rm", StatsUnit22.KG, "расчётный 1ПМ", "estimated 1RM") { it.effort.estimate() }
        prs("reps", StatsUnit22.REPS, "повторения с весом тела", "bodyweight reps") {
            if (it.family == "BODYWEIGHT" && it.effort.eligible()) it.reps?.toDouble() else null
        }
        prs("hold", StatsUnit22.SECONDS, "длительность удержания", "hold duration") {
            if (it.family.endsWith("HOLD") && !it.effort.assisted && !it.effort.techniqueViolation)
                it.seconds?.toDouble() else null
        }
    }
    val sources = rows.associate { it.effort.id to it.source }
    val workByDay = work.filter { it.date in span && it.eventId in sources }.groupBy { it.date }
    val rankAt = if (workByDay.isEmpty()) emptyMap() else Ranks.history(work, workByDay.keys, replay.rankPolicy13())
    if (rankAt.isNotEmpty()) {
        val body = workByDay.mapNotNull { (day, dayWork) ->
            rankAt[day]?.body?.let { StatsPoint22("body-rp:" + day, day, it.toDouble(), false,
                dayWork.mapNotNull { s -> sources[s.eventId] }) }
        }
        statsTrack22("rank:body", StatsMetric22.RANK, StatsUnit22.RP, "Общий RP", "Overall RP", body)?.let(out::add)
    }

    val byMuscle = mutableMapOf<Muscle, MutableList<Work>>()
    work.filter { it.eventId in sources }.forEach { w ->
        w.factors.forEach { (muscle, share) ->
            if (share.isFinite() && share in 0.0..1.0 && share != 0.0)
                byMuscle.getOrPut(muscle) { mutableListOf() }.add(w)
        }
    }
    for ((m, all) in byMuscle) {
        val relevant = all.filter { it.date in span }.groupBy { it.date }
        val sets = relevant.map { (day, dayWork) ->
            StatsPoint22("sets:" + day, day, dayWork.sumOf { it.factors.getValue(m) }, false,
                dayWork.mapNotNull { sources[it.eventId] })
        }
        statsTrack22("muscle:" + m.name, StatsMetric22.MUSCLE_SETS, StatsUnit22.WEIGHTED_SETS, m.ru, m.en, sets)?.let(out::add)
        val rp = relevant.mapNotNull { (day, dayWork) ->
            rankAt[day]?.groups?.get(m)?.rp?.let { StatsPoint22("rp:" + day, day, it.toDouble(), false,
                dayWork.mapNotNull { s -> sources[s.eventId] }) }
        }
        statsTrack22("rank:" + m.name, StatsMetric22.RANK, StatsUnit22.RP, m.ru, m.en, rp)?.let(out::add)
        val obs = replay.observations.asSequence().filter { it.groupId == null || it.groupId == m.name }
            .mapNotNull { o -> exactStatsDay22(o.day)?.takeIf { it in span }?.let { it to o } }
            .groupBy({ it.first }, { it.second })
        val raw = rankRecoverySets(all, m).sortedWith(compareBy({ it.date }, { it.eventId }))
        val observedDays = (relevant.keys + obs.keys).sorted()
        var fromIndex = 0
        var endIndex = 0
        val rec = observedDays.mapNotNull { day ->
            while (endIndex < raw.size && raw[endIndex].date <= day) endIndex++
            while (fromIndex < endIndex && raw[fromIndex].date < day.minusDays(6)) fromIndex++
            val window = if (fromIndex < endIndex) raw.subList(fromIndex, endIndex)
                else raw.getOrNull(endIndex - 1)?.let(::listOf).orEmpty()
            val estimate = Recovery13.estimate(window, day, replay.recoveryContext13(m, day)) ?: return@mapNotNull null
            val refs = window.mapNotNull { sources[it.eventId] } + obs[day].orEmpty().map { o ->
                StatsSource22(StatsSourceKind22.RECOVERY_OBSERVATION, o.id, day,
                    "Наблюдение восстановления", "Recovery observation")
            }
            if (refs.isEmpty()) null else StatsPoint22("recovery:" + day, day, estimate.score.toDouble(), false, refs)
        }
        statsTrack22("recovery:" + m.name, StatsMetric22.RECOVERY, StatsUnit22.PERCENT, m.ru, m.en, rec)?.let(out::add)
    }
    return out
}

private fun statsWorkPoint22(row: StatsWorkoutRow22, value: Double) =
    StatsPoint22(row.effort.id, row.day, value, false, listOf(row.source))

private fun statsWorkoutRow22(e: Effort, day: StatsSessionDay22, identity: String?, equipment: String?): StatsWorkoutRow22 {
    val movement = e.movement()
    val ru = movement?.name ?: e.name.ifBlank { "Упражнение" }
    val en = movement?.en ?: e.name.ifBlank { "Exercise" }
    val gear = equipment ?: movement?.equipment ?: "?"
    val typed = e.typedLoad15()
    val side = e.side15 ?: TrainingSide15.UNSPECIFIED
    val family = when {
        e.complex16Json != null -> "COMPLEX_" + e.kind.name
        typed != null -> typed.kind.name
        e.kind == SetKind.HOLD -> "LEGACY_HOLD"
        e.kg > 0.0 -> "LEGACY_MASS"
        else -> "LEGACY_REPS"
    }
    val mass = if (e.complex16Json != null) null else if (typed != null) typed.mass?.let {
        it * requireNotNull(typed.massUnit).kgPerUnit / if (typed.entry == MassEntry15.PAIR_TOTAL) 2.0 else 1.0
    } else e.kg.takeIf { e.complex16Json == null && e.kind != SetKind.HOLD && it.isFinite() && it > 0.0 }
    val massBasis = when (typed?.entry) {
        MassEntry15.PAIR_TOTAL, MassEntry15.PER_DUMBBELL -> "DUMBBELL"
        MassEntry15.EQUIPMENT -> "EQUIPMENT"
        null -> null
    }
    val reps = e.repCount().takeIf { it > 0 }
    val seconds = typed?.seconds ?: e.reps.takeIf { typed == null && e.kind == SetKind.HOLD && it > 0 }
    val metres = typed?.distanceMetres()
    val repsMode = typed?.arms ?: e.arms
    val tags = listOf(identity ?: e.movementId ?: "legacy:" + e.name.trim(), gear, family, massBasis.orEmpty(),
        repsMode?.name.orEmpty(), side.name, typed?.band.orEmpty(), e.assisted.toString(), e.techniqueViolation.toString())
    val group = tags.joinToString(":") { statsStableToken22(it) }
    val familyNames = statsFamilyLabels22(family)
    val sideRu = when (side) {
        TrainingSide15.LEFT -> "левая"; TrainingSide15.RIGHT -> "правая"; TrainingSide15.BOTH -> "обе стороны"
        TrainingSide15.UNSPECIFIED -> "сторона не задана"
    }
    val sideEn = when (side) {
        TrainingSide15.LEFT -> "left"; TrainingSide15.RIGHT -> "right"; TrainingSide15.BOTH -> "both sides"
        TrainingSide15.UNSPECIFIED -> "side unrecorded"
    }
    val gearLabels = statsGearLabels22(gear)
    val commonRu = listOf(ru, gearLabels.first, familyNames.first, sideRu) + listOfNotNull(
        "на гантель".takeIf { massBasis == "DUMBBELL" }, "поочерёдно".takeIf { repsMode == Arms.ALTERNATE },
        "две руки".takeIf { repsMode == Arms.BOTH }, typed?.band, "с помощью".takeIf { e.assisted },
        "техника отмечена".takeIf { e.techniqueViolation },
    )
    val commonEn = listOf(en, gearLabels.second, familyNames.second, sideEn) + listOfNotNull(
        "per dumbbell".takeIf { massBasis == "DUMBBELL" }, "alternating".takeIf { repsMode == Arms.ALTERNATE },
        "both arms".takeIf { repsMode == Arms.BOTH }, typed?.band, "assisted".takeIf { e.assisted },
        "technique flagged".takeIf { e.techniqueViolation },
    )
    val measurements = listOfNotNull(
        typed?.mass?.let { "$it ${typed.massUnit?.name}" } ?: mass?.let { "$it kg" },
        typed?.reps?.let { "$it reps" }, typed?.seconds?.let { "$it s" },
        typed?.distance?.let { "$it ${typed.distanceUnit?.name}" },
    )
    val manualRu = if (typed == null) listOfNotNull(reps?.let { "$it повт." }, seconds?.let { "$it с" })
        else emptyList()
    val manualEn = if (typed == null) listOfNotNull(reps?.let { "$it reps" }, seconds?.let { "$it s" })
        else emptyList()
    val extraRu = if (day.usedLegacyZone) listOf("Дата по текущей зоне: старая запись") else emptyList()
    val extraEn = if (day.usedLegacyZone) listOf("Date uses fallback zone: legacy record") else emptyList()
    val source = StatsSource22(StatsSourceKind22.WORKOUT_EFFORT, e.id, day.date, ru, en,
        (measurements + manualRu + extraRu).joinToString(" · ").ifBlank { null },
        (measurements + manualEn + extraEn).joinToString(" · ").ifBlank { null }, e.session)
    return StatsWorkoutRow22(e, day.date, source, group, commonRu.joinToString(" · "), commonEn.joinToString(" · "),
        mass, reps, seconds, metres, family)
}

private fun statsGearLabels22(code: String) = when (code) {
    "B" -> "Штанга" to "Barbell"
    "D" -> "Гантели" to "Dumbbells"
    "S" -> "Одна гантель" to "One dumbbell"
    "P" -> "Пара гантелей" to "Dumbbell pair"
    "C" -> "Блок" to "Cable"
    "M" -> "Тренажёр" to "Machine"
    "W" -> "Вес тела" to "Bodyweight"
    "R" -> "Резинка" to "Band"
    else -> "Инвентарь не записан" to "Equipment unrecorded"
}

private fun statsFamilyLabels22(family: String) = when (family) {
    "EXTERNAL" -> "внешний вес" to "external mass"
    "BODYWEIGHT" -> "без внешнего веса" to "no external mass"
    "BODY_PLUS_EXTERNAL" -> "добавленный вес" to "added mass"
    "COUNTERWEIGHT" -> "компенсация" to "counterweight"
    "BAND" -> "резинка" to "band"
    "HOLD" -> "удержание" to "hold"
    "DISTANCE" -> "дистанция" to "distance"
    "WEIGHT_AND_TIME" -> "вес и время" to "mass and time"
    "WEIGHT_AND_DISTANCE" -> "вес и дистанция" to "mass and distance"
    "LEGACY_MASS" -> "старый вес, способ учёта не записан" to "legacy mass, convention unrecorded"
    "LEGACY_REPS" -> "старые повторения" to "legacy reps"
    "LEGACY_HOLD" -> "старые удержания" to "legacy holds"
    "COMPLEX_DROP" -> "дроп-сет" to "drop set"
    "COMPLEX_REST_PAUSE" -> "отдых-пауза" to "rest-pause"
    "COMPLEX_CLUSTER" -> "кластер" to "cluster"
    else -> "составной подход" to "structured set"
}