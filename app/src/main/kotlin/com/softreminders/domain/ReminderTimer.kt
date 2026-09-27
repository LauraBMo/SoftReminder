package com.softreminders.domain

import kotlin.math.roundToInt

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

    /** Default and bounds for the configurable orange threshold. */
    const val DEFAULT_ORANGE_AT = 0.70f
    const val MIN_ORANGE_AT = 0.30f
    const val MAX_ORANGE_AT = 0.95f

    fun clampThreshold(v: Float): Float = v.coerceIn(MIN_ORANGE_AT, MAX_ORANGE_AT)

    /** The threshold bounds as whole percents, for the +/- steppers. */
    val MIN_ORANGE_PERCENT = (MIN_ORANGE_AT * 100).roundToInt()
    val MAX_ORANGE_PERCENT = (MAX_ORANGE_AT * 100).roundToInt()

    /**
     * [fraction] stepped by [deltaPercent] whole percent, snapped onto a whole
     * percent first and clamped to [minPercent]..[maxPercent].
     *
     * The snap is not cosmetic. Almost every percentage this app shows is FLOORED
     * — `(fraction * 100).toInt()` — and 0.70f - 0.01f is 0.68999994f, which floors
     * to 68. So stepping by repeated float subtraction would make a "1%" button
     * move the displayed number by TWO on the first press down from 70%, and the
     * time label above the bar would read 5 h 31 m instead of a round 5 h 36 m.
     * Stepping in whole percents keeps the readout moving by exactly the one
     * percent the button promises.
     */
    fun stepPercent(
        fraction: Float,
        deltaPercent: Int,
        minPercent: Int = 0,
        maxPercent: Int = 100,
    ): Float {
        val pct = ((fraction * 100f).roundToInt() + deltaPercent).coerceIn(minPercent, maxPercent)
        return pct / 100f
    }
}
