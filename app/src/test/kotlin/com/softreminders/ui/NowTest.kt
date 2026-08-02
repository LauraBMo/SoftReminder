package com.softreminders.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The UI clock's rate rule. The percentage on a row moves only when the clock
 * samples, so the sample period has to be a fraction of the CYCLE, not a fixed
 * wall-clock value: at a flat 30s a five-minute reminder stepped 10 points at a
 * time. The target is ~1% per tick, floored at 1s and capped at the 30s that
 * multi-day cycles were already happy with.
 */
class NowTest {

    @Test
    fun interval_isOnePercentOfTheCycle_inTheAdaptiveRange() {
        // 1% of the cycle == durationMinutes * 600 ms, while that lands in range.
        assertEquals(3_000L, tickIntervalFor(5))    // 5 min  → 3s
        assertEquals(9_000L, tickIntervalFor(15))   // 15 min → 9s
        assertEquals(30_000L, tickIntervalFor(50))  // 50 min → exactly the cap
    }

    @Test
    fun interval_clampsToTheCapForLongCycles() {
        assertEquals(30_000L, tickIntervalFor(60))     // 1 hour
        assertEquals(30_000L, tickIntervalFor(1440))   // 1 day
        assertEquals(30_000L, tickIntervalFor(10080))  // 1 week
        // No overflow on an absurd cycle length.
        assertEquals(30_000L, tickIntervalFor(Int.MAX_VALUE))
    }

    @Test
    fun interval_clampsToTheFloorForVeryShortCycles() {
        // 1 min would be 600ms; we never sample faster than 1s.
        assertEquals(1_000L, tickIntervalFor(1))
        assertEquals(1_200L, tickIntervalFor(2))
    }

    @Test
    fun interval_fallsBackToTheCapWhenNothingIsRunning() {
        // null = no ACTIVE reminders on screen (empty list, or all paused):
        // nothing's percentage can move, so sample as rarely as allowed.
        assertEquals(30_000L, tickIntervalFor(null))
        // Defensive: a non-positive duration is not a reason to spin.
        assertEquals(30_000L, tickIntervalFor(0))
        assertEquals(30_000L, tickIntervalFor(-5))
    }
}
