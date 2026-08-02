package com.softreminders.domain

import androidx.compose.ui.graphics.toArgb
import com.softreminders.data.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-JVM verification of the color math. The model is now THREE SHARP BANDS
 * (no blending — Checkpoint A), so cycleColor returns one of the exact tokens
 * and we can assert exact ARGB equality. The table pins each band and, crucially,
 * the SHARP boundaries: exactly at the threshold it is already orange; exactly at
 * t=1 it is already red.
 */
class ReminderTimerTest {

    private val green = 0xFFB8CFA3.toInt()
    private val orange = 0xFFEFC788.toInt()
    private val red = 0xFFD97B6C.toInt() // Clay

    // (t, threshold, expected band)
    private val cycleTable = listOf(
        Triple(0.00f, 0.70f, green),
        Triple(0.69f, 0.70f, green),   // just below threshold → still green
        Triple(0.70f, 0.70f, orange),  // AT threshold → already orange (sharp)
        Triple(0.85f, 0.70f, orange),
        Triple(0.999f, 0.70f, orange), // just before done → still orange
        Triple(1.00f, 0.70f, red),     // AT done → already red (sharp)
        Triple(1.50f, 0.70f, red),     // clamps to 1 → red
        Triple(0.29f, 0.30f, green),   // just below min threshold
        Triple(0.30f, 0.30f, orange),  // at min threshold
        Triple(0.94f, 0.95f, green),   // just below max threshold
        Triple(0.95f, 0.95f, orange),  // at max threshold
        Triple(0.10f, 0.10f, green),   // threshold clamps up to 0.30 → 0.10 still green
    )

    @Test
    fun cycleColor_matchesSharpBands() {
        for ((t, thr, expected) in cycleTable) {
            val actual = ReminderTimer.cycleColor(t, thr).toArgb()
            assertEquals(
                "cycleColor(t=$t, thr=$thr) expected #%08X but was #%08X".format(expected, actual),
                expected,
                actual,
            )
        }
    }

    @Test
    fun elapsedFraction_clampsToUnitInterval() {
        val start = 1_000_000L
        val durMin = 10 // 600_000 ms
        assertEquals(0f, ReminderTimer.elapsedFraction(start, durMin, start - 5_000L), 0f)
        assertEquals(0f, ReminderTimer.elapsedFraction(start, durMin, start), 0f)
        assertEquals(0.5f, ReminderTimer.elapsedFraction(start, durMin, start + 300_000L), 1e-6f)
        assertEquals(1f, ReminderTimer.elapsedFraction(start, durMin, start + 600_000L), 0f)
        // Overrun clamps to 1 (NOT 1.5) — the reference-widget curve, not repo-config's.
        assertEquals(1f, ReminderTimer.elapsedFraction(start, durMin, start + 6_000_000L), 0f)
    }

    @Test
    fun elapsedFraction_invalidInputsReturnZero() {
        assertEquals(0f, ReminderTimer.elapsedFraction(0L, 10, 5_000L), 0f)
        assertEquals(0f, ReminderTimer.elapsedFraction(1_000L, 0, 5_000L), 0f)
        assertEquals(0f, ReminderTimer.elapsedFraction(1_000L, -3, 5_000L), 0f)
    }

    // ── standby (v4 pause/reactivate) ────────────────────────────────────────

    private fun reminder(start: Long, durMin: Int = 10, paused: Long? = null) =
        Reminder(id = 1L, text = "r", durationMinutes = durMin, startTimestamp = start, pausedElapsedMs = paused)

    @Test
    fun pausedReminder_fractionIsFrozenAsTheClockRuns() {
        val start = 1_000_000L
        val r = reminder(start, paused = 300_000L) // 5 min into a 10 min cycle
        assertEquals(0.5f, r.elapsedFraction(start), 1e-6f)
        assertEquals(0.5f, r.elapsedFraction(start + 600_000L), 1e-6f)
        // A week later it is still exactly half way — that is the whole point.
        assertEquals(0.5f, r.elapsedFraction(start + 604_800_000L), 1e-6f)
    }

    @Test
    fun pausedReminder_hasNoNextBoundary() {
        val start = 1_000_000L
        // Same reminder, active vs paused: active has a boundary, paused does not.
        assertEquals(start + 420_000L, nextBoundaryMs(reminder(start), start))
        assertNull(nextBoundaryMs(reminder(start, paused = 0L), start))
        assertNull(nextBoundaryMs(reminder(start, paused = 300_000L), start))
    }

    @Test
    fun pauseThenResume_roundTripsThePosition() {
        val start = 1_000_000L
        val active = reminder(start)
        val pausedAt = start + 300_000L
        // pause(): freeze now - startTimestamp …
        val paused = active.copy(pausedElapsedMs = pausedAt - active.startTimestamp)
        // … resume() much later: replay the offset against the new now.
        val resumedAt = pausedAt + 999_999_999L
        val resumed = paused.copy(
            startTimestamp = resumedAt - paused.pausedElapsedMs!!,
            pausedElapsedMs = null,
        )
        assertFalse(resumed.isPaused)
        // Standby cost it nothing: still exactly where it stopped.
        assertEquals(0.5f, resumed.elapsedFraction(resumedAt), 1e-6f)
    }

    @Test
    fun pausedReminder_stillClampsAnOverrunOffset() {
        // Paused while already overdue → pinned at 1, same as the active path.
        assertEquals(1f, reminder(1_000L, paused = 6_000_000L).elapsedFraction(1_000L), 0f)
    }
}
