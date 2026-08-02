package com.softreminders.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.softreminders.data.Reminder
import com.softreminders.ui.theme.Green
import com.softreminders.ui.theme.Orange
import com.softreminders.ui.theme.Red

/**
 * The sharp 3-band color state of a tile. The palette is single-sourced from
 * the theme tokens; the classic RemoteViews widget uses [colorInt] (ARGB Int),
 * Compose uses [color] — so widget tiles and config rows never drift.
 */
enum class Band(val color: Color) {
    GREEN(Green), ORANGE(Orange), RED(Red);

    val colorInt: Int = color.toArgb()
}

/**
 * THE band rule — the single home of the sharp boundaries (Checkpoint A: "the
 * color change has to be sharp, no gradient"):
 *   green  while t < orangeThreshold (clamped)
 *   orange while orangeThreshold ≤ t < 1
 *   red    once t ≥ 1 (timer over), held until reset
 */
fun bandFor(t: Float, orangeThreshold: Float): Band {
    val oAt = ReminderTimer.clampThreshold(orangeThreshold)
    return when {
        t >= 1f -> Band.RED
        t >= oAt -> Band.ORANGE
        else -> Band.GREEN
    }
}

/** The tile's band right now. */
fun bandFor(r: Reminder, now: Long = System.currentTimeMillis()): Band =
    bandFor(r.elapsedFraction(now), r.orangeThreshold)

/**
 * Epoch-ms of this reminder's next color change (orange or red crossing), or
 * null if it is already finished. Used to schedule the inexact boundary tick.
 */
fun nextBoundaryMs(r: Reminder, now: Long = System.currentTimeMillis()): Long? {
    // A paused reminder has no upcoming boundary — it will never cross one until
    // it is reactivated, and reactivating re-arms the tick anyway. Ticker reads
    // the store's activeSnapshot() itself, so paused reminders never reach it;
    // this guard keeps the function honest for any other caller.
    if (r.isPaused) return null
    if (r.durationMinutes <= 0 || r.startTimestamp <= 0L) return null
    val durMs = r.durationMinutes.toLong() * 60_000L
    val orangeAt = r.startTimestamp + (durMs * ReminderTimer.clampThreshold(r.orangeThreshold)).toLong()
    val doneAt = r.startTimestamp + durMs
    return when {
        now < orangeAt -> orangeAt
        now < doneAt -> doneAt
        else -> null
    }
}
