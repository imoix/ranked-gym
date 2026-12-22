package dev.rankedgym

data class SetGoal(val reps: Int, val kg: Double? = null, val warm: Boolean = false) :
    java.io.Serializable {
    fun valid() = reps in 1..200 && (kg == null || kg in 0.0..2000.0)
}

data class Target(
    val name: String,
    val sets: Int,
    val reps: Int,
    val kg: Double? = null,
    val steps: List<SetGoal> = emptyList(),
    val movementId: String? = null,
) : java.io.Serializable {
    fun valid() =
        name.isNotBlank() &&
            sets in 1..20 &&
            SetGoal(reps, kg).valid() &&
            (steps.isEmpty() ||
                (steps.all { it.valid() } &&
                    steps.count { !it.warm } == sets &&
                    warmCount() <= 8 &&
                    steps.drop(warmCount()).none { it.warm }))

    fun warmCount() = steps.takeWhile { it.warm }.size

    fun nextIndex(warm: Int, work: Int) =
        if (work == 0) minOf(warm, warmCount()) else minOf(steps.size, warmCount() + work)

    fun expanded() = steps.ifEmpty { List(sets) { SetGoal(reps, kg) } }

    fun replaceWith(other: String, id: String? = null) =
        if ((movementId != null && movementId == id) ||
            (other == name && (id == null || movementId == null)))
            copy(name = other, movementId = id ?: movementId)
        else copy(name = other, kg = null, steps = steps.map { it.copy(kg = null) }, movementId = id)
}

data class PlanDay(val title: String, val items: List<Target>) : java.io.Serializable

fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

fun freshTitle(base: String, titles: List<String>): String {
    if (base !in titles) return base
    var i = 2
    while (true) {
        val suffix = " " + i++
        val candidate = base.take(40 - suffix.length) + suffix
        if (candidate !in titles) return candidate
    }
}
