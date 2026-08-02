package com.softreminders.domain

import com.softreminders.data.Reminder

/**
 * Current elapsed fraction of this reminder's countdown, clamped [0,1].
 *
 * A PAUSED reminder reads its frozen offset instead of the clock, so its row
 * keeps showing the percentage it stopped at no matter how long standby lasts.
 */
fun Reminder.elapsedFraction(now: Long = System.currentTimeMillis()): Float =
    pausedElapsedMs
        ?.let { ReminderTimer.fractionOf(it, durationMinutes) }
        ?: ReminderTimer.elapsedFraction(startTimestamp, durationMinutes, now)
