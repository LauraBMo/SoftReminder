package com.softreminders.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.softreminders.data.Reminder
import com.softreminders.ui.theme.Green
import com.softreminders.ui.theme.Orange
import com.softreminders.ui.theme.Red

/**
 * The sharp color state of a tile. The palette is single-sourced from the theme
 * tokens; the classic RemoteViews widget uses [colorInt] (ARGB Int), Compose
 * uses [color], so widget tiles and config rows never drift.
 *
 * [WAITING] is NOT a phase of the cycle. The clock never produces it — only a
 * steady-cycle reset does — and the grid boundary always returns it to [GREEN].
 * It means "this dose is already taken and the next slot has not begun": reset
 * again before the boundary and nothing more happens.
 *
 * It is GREEN PLUS A MARK, not a fourth colour. The row says the wait in WORDS
 * ("starts in 30 min"); a tile has no room for words, so it draws a small
 * translucent check ([showsDoneMark]) over the green. Keep those two halves in
 * step: the mark is the tile's entire account of the state.
 *
 * The wait WAS a fourth colour until 2026-09-25 — the same green shifted cool to
 * hue 146° (0xFFA6CFB8) — and it was retired for two reasons. The colour-blind
 * margin was thin: at that hue the one cue a deuteranopic eye has is Blue>Red
 * against Green's Red>Blue, a 3-unit margin at 125° that is gone by 110°, on a
 * tile that is colour-ONLY and has no second line to fall back on. And a hue the
 * user has to be taught is a poor fit for that same tile. A shape needs no
 * teaching. Note the retirement went the opposite way from the guard that stood
 * here before: "it must not be Green" was the regression the old test pinned,
 * and it is now the design — what replaced it is the diff invariant below.
 *
 * It stays a member here, and must stay a distinct VALUE, even sharing [GREEN]'s
 * colour. Unlike [com.softreminders.ui.theme.Standby] it DOES reach the widget —
 * a waiting reminder has a live tile — so it cannot be a UI-layer tint. And the
 * widget repaints by diffing each tile's Band against
 * [com.softreminders.widget.BandCache]: a wait that collapsed into the GREEN
 * value would never repaint when the boundary passed, and the check would sit on
 * the tile until the 30-minute net. That is what
 * [com.softreminders.data.SteadyResetTest] pins.
 *
 * Accepted caveat: the widget's repaint floor is its 30-minute
 * updatePeriodMillis (the platform minimum — exact alarms are unavailable), so a
 * wait SHORTER than that can leave [WAITING] on a tile whose reminder is already
 * running again. The app row ticks per second and is always right. At the
 * day-scale cycles this feature exists for, the lag is a small fraction of the
 * wait; on a minute-scale test cycle it cannot be shown at all.
 */
enum class Band(val color: Color) {
    WAITING(Green), GREEN(Green), ORANGE(Orange), RED(Red);

    val colorInt: Int = color.toArgb()

    /**
     * True while a wait is on: the tile draws its check. The ROW ignores this —
     * its "starts in ..." line is the same fact in words, and two cues for one
     * state on one surface is noise.
     */
    val showsDoneMark: Boolean get() = this == WAITING
}

/**
 * THE band rule — the single home of the sharp boundaries (Checkpoint A: "the
 * color change has to be sharp, no gradient"):
 *   waiting while [waiting] — green with the tile's check, not a cycle phase: a
 *           steady-cycle reminder reset before its slot, the anchor still ahead
 *           of now, the dose already taken
 *   green  while t < orangeThreshold (clamped)
 *   orange while orangeThreshold ≤ t < 1
 *   red    once t ≥ 1 (timer over), held until reset
 *
 * [waiting] is a caller-supplied fact and NOT something [t] can express: the
 * fraction clamps at 0, so "waiting" and "just started" are the same number —
 * which is exactly why they used to look identical. It is checked first because
 * it is a precondition on the whole rule: waiting implies elapsed < 0, hence
 * t == 0. [isWaiting] is the only thing that decides it.
 */
fun bandFor(t: Float, orangeThreshold: Float, waiting: Boolean = false): Band {
    if (waiting) return Band.WAITING
    val oAt = ReminderTimer.clampThreshold(orangeThreshold)
    return when {
        t >= 1f -> Band.RED
        t >= oAt -> Band.ORANGE
        else -> Band.GREEN
    }
}

/** The tile's band right now. */
fun bandFor(r: Reminder, now: Long = System.currentTimeMillis()): Band =
    bandFor(r.elapsedFraction(now), r.orangeThreshold, r.isWaiting(now))

/**
 * Epoch-ms of this reminder's next color change, or null if it is already
 * finished. Used to schedule the boundary tick.
 *
 * Three instants can qualify and every one of them is a real colour change: the
 * wait-to-green boundary of a steady-cycle reminder reset early, then the orange
 * crossing, then done.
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
        // THE WAIT-TO-GREEN FLIP, and the reason this case is first. A waiting
        // reminder's anchor is in the FUTURE, so `now < startTimestamp < orangeAt`
        // and the orange case below would have claimed it — aiming the tick at an
        // instant LATER than the boundary itself. The tick would then arrive when
        // the band is already orange, and the tile would jump the wait state ->
        // orange without plain green ever being painted at all. Gated on [isWaiting]
        // rather than on the raw `now < startTimestamp`, so the wait is defined in
        // exactly one place and a backwards clock jump on an ordinary reminder -
        // which causes no colour change at that instant - does not aim a tick.
        r.isWaiting(now) -> r.startTimestamp
        now < orangeAt -> orangeAt
        now < doneAt -> doneAt
        else -> null
    }
}
