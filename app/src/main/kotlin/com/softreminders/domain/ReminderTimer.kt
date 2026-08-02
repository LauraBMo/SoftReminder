package com.softreminders.domain

import androidx.compose.ui.graphics.Color

/**
 * Timer logic + color progression.
 *
 * There is no ticking timer: given the saved start timestamp and duration, we
 * compute the elapsed fraction t ∈ [0,1] on demand and map it to one of three
 * SHARP bands (see [bandFor] in Band.kt — the single home of the boundaries).
 * Widget tiles and config row tints share that one color rule.
 */
object ReminderTimer {

    /** Elapsed fraction, clamped to [0,1]. Returns 0 if duration is invalid. */
    fun elapsedFraction(
        startTimestamp: Long,
        durationMinutes: Int,
        now: Long = System.currentTimeMillis(),
    ): Float {
        if (startTimestamp <= 0L) return 0f
        return fractionOf(now - startTimestamp, durationMinutes)
    }

    /**
     * Fraction of the cycle represented by [elapsedMs], clamped to [0,1]. Split
     * out because a PAUSED reminder has no live anchor to subtract from — it
     * carries its elapsed milliseconds directly (Reminder.pausedElapsedMs).
     */
    fun fractionOf(elapsedMs: Long, durationMinutes: Int): Float {
        if (durationMinutes <= 0) return 0f
        val durationMs = durationMinutes.toLong() * 60_000L
        return (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    /** Compose-side color for elapsed fraction [t] — the sharp band's token. */
    fun cycleColor(t: Float, orangeThreshold: Float = DEFAULT_ORANGE_AT): Color =
        bandFor(t, orangeThreshold).color

    /** Default and bounds for the configurable orange threshold. */
    const val DEFAULT_ORANGE_AT = 0.70f
    const val MIN_ORANGE_AT = 0.30f
    const val MAX_ORANGE_AT = 0.95f

    fun clampThreshold(v: Float): Float = v.coerceIn(MIN_ORANGE_AT, MAX_ORANGE_AT)
}
