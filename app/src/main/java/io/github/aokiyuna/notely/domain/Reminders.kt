package io.github.aokiyuna.notely.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

enum class Recurrence { NONE, DAILY, WEEKDAYS, WEEKLY, MONTHLY }

/** Reminder for one note. Snoozing moves only the fire time, never the
 * recurrence anchor (daily 09:00 snoozed to 09:10 still recurs at 09:00);
 * [anchorDayOfMonth] preserves e.g. the 31st in short months. */
data class Reminder(
    val noteId: Long,
    val triggerAtMillis: Long,
    val recurrence: Recurrence = Recurrence.NONE,
    val snoozedUntilMillis: Long? = null,
    val enabled: Boolean = true,
    val anchorDayOfMonth: Int? = null,
) {
    val effectiveAtMillis: Long get() = maxOf(triggerAtMillis, snoozedUntilMillis ?: triggerAtMillis)
}

object ReminderScheduler {
    const val MAX_SNOOZE_MINUTES = 7 * 24 * 60

    private fun at(millis: Long, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)

    /** Next fire time strictly after [afterMillis], or null if none remains. */
    fun nextOccurrence(reminder: Reminder, afterMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!reminder.enabled) return null
        if (reminder.effectiveAtMillis > afterMillis) return reminder.effectiveAtMillis
        if (reminder.recurrence == Recurrence.NONE) return null
        // Advance from the anchor and skip missed occurrences rather than
        // firing a burst after the device was off for days.
        var current = at(reminder.triggerAtMillis, zone)
        repeat(10_000) {
            current = advance(current, reminder)
            val millis = current.toInstant().toEpochMilli()
            if (millis > afterMillis) return millis
        }
        return null
    }

    private fun advance(current: ZonedDateTime, reminder: Reminder): ZonedDateTime = when (reminder.recurrence) {
        Recurrence.NONE -> current
        // ZonedDateTime.plusDays keeps the local time across DST changes.
        Recurrence.DAILY -> current.plusDays(1)
        Recurrence.WEEKLY -> current.plusWeeks(1)
        Recurrence.WEEKDAYS -> {
            var next = current.plusDays(1)
            while (next.dayOfWeek == DayOfWeek.SATURDAY || next.dayOfWeek == DayOfWeek.SUNDAY) {
                next = next.plusDays(1)
            }
            next
        }
        Recurrence.MONTHLY -> {
            val anchor = reminder.anchorDayOfMonth ?: current.dayOfMonth
            val month = current.toLocalDate().withDayOfMonth(1).plusMonths(1)
            val date = month.withDayOfMonth(minOf(anchor, month.lengthOfMonth()))
            ZonedDateTime.of(date, current.toLocalTime(), current.zone)
        }
    }

    fun due(reminders: List<Reminder>, nowMillis: Long): List<Reminder> =
        reminders.filter { it.enabled && it.effectiveAtMillis <= nowMillis }.sortedBy { it.effectiveAtMillis }


    fun snooze(reminder: Reminder, nowMillis: Long, minutes: Int): Reminder {
        require(minutes in 1..MAX_SNOOZE_MINUTES) { "Snooze must be 1..$MAX_SNOOZE_MINUTES minutes" }
        val base = maxOf(nowMillis, reminder.effectiveAtMillis)
        return reminder.copy(snoozedUntilMillis = base + minutes * 60_000L)
    }

    /** Marks this occurrence done: rescheduled reminder, or null when
     * finished. Missed occurrences are skipped; completing early still
     * advances past the pending occurrence. */
    fun complete(reminder: Reminder, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Reminder? {
        if (reminder.recurrence == Recurrence.NONE) return null
        val next = nextOccurrence(
            reminder.copy(snoozedUntilMillis = null),
            maxOf(nowMillis, reminder.effectiveAtMillis), zone,
        ) ?: return null
        return reminder.copy(
            triggerAtMillis = next, snoozedUntilMillis = null,
            anchorDayOfMonth = reminder.anchorDayOfMonth ?: at(reminder.triggerAtMillis, zone).dayOfMonth,
        )
    }

    fun isOverdue(reminder: Reminder, nowMillis: Long, graceMillis: Long = 0): Boolean =
        reminder.enabled && reminder.effectiveAtMillis + graceMillis < nowMillis
}
