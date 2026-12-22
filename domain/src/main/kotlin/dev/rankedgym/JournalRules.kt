package dev.rankedgym

object JournalRules {
    fun remaining(plan: List<String>, completed: List<String>): List<Int> {
        val counts = completed.groupingBy { it }.eachCount().toMutableMap()
        return plan.indices.filter { index ->
            val name = plan[index]
            val count = counts[name] ?: 0
            if (count > 0) counts[name] = count - 1
            count == 0
        }
    }

    fun elapsed(recorded: Long, start: Long): Long? =
        if (recorded < 0 || start < recorded) null else (start - recorded) / 1000

    fun valid(rir: Int?, rpe: Int?) =
        (rir == null || rir in 0..5) &&
            (rpe == null || rpe in 1..10) &&
            (rir == null || rpe == null)
}
