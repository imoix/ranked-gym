package dev.rankedgym

object Rest {
    fun remaining(deadline: Long, now: Long) = ((deadline - now).coerceAtLeast(0) + 999) / 1000

    fun shift(deadline: Long, seconds: Int, now: Long): Long =
        (deadline + seconds * 1000L).takeIf { it > now } ?: 0L

    fun matches(active: String?, deadline: Long, session: String?, planned: Long) =
        active != null && active == session && deadline > 0 && deadline == planned
}
