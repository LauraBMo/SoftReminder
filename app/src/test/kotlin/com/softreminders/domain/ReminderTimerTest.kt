package com.softreminders.domain

import com.softreminders.data.Reminder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-JVM verification of the color math. The bands are SHARP — no blending —
 * so [bandFor] returns one of the exact tokens and we can assert exact ARGB
 * equality. The table pins each band and, crucially, the SHARP boundaries:
 * exactly at the threshold it is already orange; exactly at t=1 it is already red.
 *
 * This asserts [Band.colorInt], the ARGB the classic RemoteViews widget paints,
 * rather than the Compose Color — the row and the tile read the same value, so
 * pinning the one the widget uses covers both. The fourth state, Band.WAITING,
 * is not reachable from a fraction at all: it needs the caller to say so, and it
 * is pinned in [com.softreminders.data.SteadyResetTest].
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
    fun bandFor_matchesSharpBands() {
        for ((t, thr, expected) in cycleTable) {
            val actual = bandFor(t, thr).colorInt
            assertEquals(
                "bandFor(t=$t, thr=$thr) expected #%08X but was #%08X".format(expected, actual),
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

    // ── the +/- steppers (improvement list item 2) ───────────────────────────

    @Test
    fun stepPercent_neverSkipsADisplayedValue() {
        // Every percentage this app shows is FLOORED — (fraction * 100).toInt() —
        // and 0.70f - 0.01f is 0.68999994f, which floors to 68. Stepping by float
        // subtraction would therefore move a "1%" button's number by TWO on the
        // first press down from 70%. This walks a range in both directions and
        // checks each step lands on the integer percent it claims, asserted the
        // same way the UI computes it.
        var f = 0.70f
        for (expected in 69 downTo 60) {
            f = ReminderTimer.stepPercent(f, -1)
            assertEquals(expected, (f * 100).toInt())
            assertEquals(expected / 100f, f, 0f)
        }
        for (expected in 61..70) {
            f = ReminderTimer.stepPercent(f, +1)
            assertEquals(expected, (f * 100).toInt())
            assertEquals(expected / 100f, f, 0f)
        }
    }

    @Test
    fun stepPercent_clampsToTheRangeItIsGiven() {
        // The threshold bar draws 0.30..0.95, so its buttons stop there too: a
        // stepper that could reach 99% would describe a threshold the bar itself
        // refuses to draw. The elapsed bar runs the whole cycle.
        assertEquals(0.30f, ReminderTimer.stepPercent(0.30f, -1, 30, 95), 0f)
        assertEquals(0.95f, ReminderTimer.stepPercent(0.95f, +1, 30, 95), 0f)
        assertEquals(0f, ReminderTimer.stepPercent(0f, -1), 0f)
        assertEquals(1f, ReminderTimer.stepPercent(1f, +1), 0f)
    }

    @Test
    fun stepPercent_snapsAnOffPercentPositionBeforeStepping() {
        // A threshold set by dragging is any float at all: 0.7234 is 72.34%, which
        // snaps to the NEAREST whole percent (72) and steps from there. So the
        // first press after an off-grid position can move by slightly more than
        // 1% — 0.66% up, 1.34% down — and every press after that is exactly one.
        assertEquals(0.73f, ReminderTimer.stepPercent(0.7234f, +1), 0f)
        assertEquals(0.71f, ReminderTimer.stepPercent(0.7234f, -1), 0f)
    }

    @Test
    fun stepPercent_backAndForthReturnsToTheStart() {
        // The buttons are a round trip, not a ratchet: no drift accumulates over
        // a long run of presses in both directions.
        var f = 0.42f
        repeat(13) { f = ReminderTimer.stepPercent(f, -1) }
        repeat(13) { f = ReminderTimer.stepPercent(f, +1) }
        assertEquals(0.42f, f, 0f)
    }
}
