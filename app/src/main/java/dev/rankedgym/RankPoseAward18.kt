package dev.rankedgym

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

data class RankPoseAward18(val token: String, val muscle: Muscle, val pose: RigPose18)
class RankPoseCue18(val award: RankPoseAward18?, val consumed: (String) -> Unit)

internal fun rankPoseAward18(
    previous: Map<Muscle, Int>, current: Map<Muscle, Int>,
    priorSession: String?, completedSession: String?,
): RankPoseAward18? {
    if (priorSession == null || completedSession.isNullOrBlank() || completedSession == priorSession) return null
    val raised = current.mapNotNull { (m, rp) ->
        val old = previous[m] ?: return@mapNotNull null // the initial rating is not a promotion
        if (old !in 0..2099 || rp !in 0..2099 || rp / 300 <= old / 300) null
        else Triple(m, rp / 300 - old / 300, rp - old)
    }.sortedWith(compareByDescending<Triple<Muscle, Int, Int>> { it.second }
        .thenByDescending { it.third }.thenBy { it.first.ordinal }).firstOrNull() ?: return null
    return RankPoseAward18(completedSession, raised.first, poseFor18(raised.first))
}

private fun poseFor18(group: Muscle) = when (group) {
    Muscle.QUADS, Muscle.HAMS, Muscle.GLUTES, Muscle.CALVES, Muscle.ADDUCTORS, Muscle.SHINS -> RigPose18.LEG_CHECK
    Muscle.CHEST, Muscle.SHOULDERS, Muscle.TRICEPS -> RigPose18.SIDE_CHEST
    Muscle.LATS, Muscle.BACK, Muscle.TRAPS, Muscle.LOWER -> RigPose18.FRONT_LAT_SPREAD
    else -> RigPose18.FRONT_DOUBLE_BICEPS
}

@Composable
fun rememberRankPoseAward18(timeline: RankUiTimeline): RankPoseCue18 {
    var lastSession by rememberSaveable { mutableStateOf<String?>(null) }
    var lastGroups by rememberSaveable { mutableStateOf("") }
    var pendingSession by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingName by rememberSaveable { mutableStateOf<String?>(null) }
    val snapshot = timeline.snapshot
    LaunchedEffect(snapshot, timeline.date, timeline.today) {
        if (snapshot == null || timeline.date != timeline.today) return@LaunchedEffect
        val previous = lastGroups.split(';').mapNotNull { entry ->
            val group = Muscle.entries.firstOrNull { it.name == entry.substringBefore(':') }
            val score = entry.substringAfter(':', "").toIntOrNull()
            if (group != null && score != null) group to score else null
        }.toMap()
        val current = snapshot.scores.groups.mapValues { (_, grade) -> grade.rp }
        val recentId = snapshot.bodyDiary
        val todaySession = recentId?.takeIf { snapshot.bodyLast == timeline.today }
        rankPoseAward18(previous, current, lastSession, todaySession)?.let { award ->
            pendingSession = award.token
            pendingName = award.muscle.name
        }
        lastSession = recentId ?: ""
        lastGroups = current.entries.joinToString(";") { (group, score) -> group.name + ":" + score }
    }
    val token = pendingSession
    val group = Muscle.entries.firstOrNull { it.name == pendingName }
    val award = if (token != null && group != null && timeline.date == timeline.today)
        RankPoseAward18(token, group, poseFor18(group)) else null
    return RankPoseCue18(award) { shown ->
        if (shown == pendingSession) { pendingSession = null; pendingName = null }
    }
}
