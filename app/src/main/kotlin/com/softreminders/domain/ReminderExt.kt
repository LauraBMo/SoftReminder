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

/**
 * True while a steady-cycle reminder waits out the rest of its grid slot after
 * an EARLY reset: the anchor is in the future, so elapsed runs negative and the
 * new cycle has not begun. The row says so in words ("starts in 30 min"); the
 * band says it in colour ([Band.WAITING] — green, modified), so "already
 * handled" registers at a glance and not only on reading.
 *
 * Gated on [Reminder.steadyCycle] on purpose. Only a steady-cycle reset can leave
 * the anchor ahead of now, so the guard costs nothing today — and it stops a wall
 * clock that jumps BACKWARDS from painting an ordinary reminder as "already
 * handled" when in fact nothing has been taken.
 */
fun Reminder.isWaiting(now: Long = System.currentTimeMillis()): Boolean =
    steadyCycle && !isPaused && startTimestamp > now
