package dev.rankedgym

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

const val MOTIVATION_23_RECENT_MS = 45 * 60 * 1000L
const val MOTIVATION_23_MINS = 24 * 60

data class Motivation23Quiet(val start: Int, val end: Int) {
    init { require(start in 0 until MOTIVATION_23_MINS && end in 0 until MOTIVATION_23_MINS && start != end) }

    fun includes(minute: Int): Boolean =
        if (start < end) minute in start until end else minute >= start || minute < end
}

data class Motivation23Slot(val day: LocalDate, val atMs: Long)

/** One occurrence per civil day. A DST gap is skipped; a repeated clock time uses its first offset. */
fun motivation23DailySlot(day: LocalDate, minute: Int, zone: ZoneId): Motivation23Slot? {
    require(minute in 0 until MOTIVATION_23_MINS)
    val time = day.atStartOfDay().plusMinutes(minute.toLong())
    val offset = zone.rules.getValidOffsets(time).firstOrNull() ?: return null
    return Motivation23Slot(day, time.toInstant(offset).toEpochMilli())
}

fun motivation23NextSlot(
    minute: Int, afterMs: Long, zone: ZoneId, quiet: Motivation23Quiet?, lastConsumed: LocalDate? = null,
): Motivation23Slot? {
    require(minute in 0 until MOTIVATION_23_MINS)
    if (quiet?.includes(minute) == true) return null
    val local = Instant.ofEpochMilli(afterMs).atZone(zone).toLocalDate()
    // A manual clock rollback does not repeat reminders. Ignore an implausible persisted horizon
    // rather than scheduling a long chain of needless future alarms.
    val first = if (lastConsumed != null && lastConsumed >= local) lastConsumed.plusDays(1) else local
    if (first > local.plusDays(14)) return null
    return (0L..3L).asSequence().mapNotNull { motivation23DailySlot(first.plusDays(it), minute, zone) }
        .firstOrNull { it.atMs > afterMs }
}

fun motivation23MayPost(
    slot: Motivation23Slot, minute: Int, atMs: Long, zone: ZoneId, quiet: Motivation23Quiet?,
    lastConsumed: LocalDate?, appCanNotify: Boolean, inWorkout: Boolean,
): Boolean {
    if (!appCanNotify || inWorkout || (lastConsumed != null && slot.day <= lastConsumed) ||
        atMs < slot.atMs || atMs - slot.atMs > MOTIVATION_23_RECENT_MS) return false
    val local: ZonedDateTime = Instant.ofEpochMilli(atMs).atZone(zone)
    val nowMinute = local.hour * 60 + local.minute
    return local.toLocalDate() == slot.day && quiet?.includes(minute) != true &&
        quiet?.includes(nowMinute) != true && motivation23DailySlot(slot.day, minute, zone) == slot
}

/** Notification settings permit times, not quantities or health/fitness information. */
fun motivation23ParseTime(text: String): Int? {
    if (!text.matches(Regex("[0-9]{1,2}:[0-9]{2}"))) return null
    val (h, m) = text.split(':').map(String::toInt)
    return if (h in 0..23 && m in 0..59) 60 * h + m else null
}
