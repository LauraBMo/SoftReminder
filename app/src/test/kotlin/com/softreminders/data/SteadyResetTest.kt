package com.softreminders.data

import com.softreminders.domain.Band
import com.softreminders.domain.ReminderTimer
import com.softreminders.domain.bandFor
import com.softreminders.domain.nextBoundaryMs
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The steady-cycle reset rule (kind II): the anchor advances by whole cycles,
 * never to `now`, so the grid a medicine-style rhythm lives on cannot drift.
 * Also pins how the rest of the domain treats the negative elapsed a steady
 * early reset produces: the fraction clamps to 0, the band stays green, and
 * the boundary alarm still points at the (future) orange crossing.
 */
class SteadyResetTest {

    private val start = 1_000_000L
    private val durMs = 8 * 3_600_000L // an 8h cycle

    @Test
    fun earlyReset_waitsOutTheRemainder() {
        // Pill taken at 7.5h of 8h → new start is the old cycle's end,
        // 30 minutes in the future.
        val now = start + durMs - 1_800_000L
        val newStart = steadyResetStart(start, durMs, now)
        assertEquals(start + durMs, newStart)
        assertEquals(-1_800_000L, now - newStart) // "starts in 30 min"
    }

    @Test
    fun lateReset_carriesTheOvershootAsElapsed() {
        // Pill taken at 8.5h → 30 minutes already spent of the new slot.
        val now = start + durMs + 1_800_000L
        val newStart = steadyResetStart(start, durMs, now)
        assertEquals(start + durMs, newStart)
        assertEquals(1_800_000L, now - newStart)
    }

    @Test
    fun exactBoundaryReset_landsAtZero() {
        val now = start + durMs
        assertEquals(0L, now - steadyResetStart(start, durMs, now))
    }

    @Test
    fun veryLateReset_skipsMissedCyclesAndKeepsTheGrid() {
        // 20h into an 8h grid: two slots gone → 4h elapsed of the current one.
        val now = start + 20 * 3_600_000L
        val newStart = steadyResetStart(start, durMs, now)
        assertEquals(start + 2 * durMs, newStart)
        assertEquals(4 * 3_600_000L, now - newStart)
    }

    @Test
    fun resetWhileWaiting_isANoOp() {
        // Already reset (anchor in the future); a second tap must not skip
        // another whole cycle.
        val futureStart = start + durMs
        val now = start + durMs - 900_000L // 15 min before the boundary
        assertEquals(futureStart, steadyResetStart(futureStart, durMs, now))
    }

    @Test
    fun invalidDuration_fallsBackToNow() {
        assertEquals(5_000L, steadyResetStart(start, 0L, 5_000L))
        assertEquals(5_000L, steadyResetStart(start, -60_000L, 5_000L))
    }

    @Test
    fun negativeElapsed_clampsToZeroFraction_andStaysGreen() {
        assertEquals(0f, ReminderTimer.fractionOf(-1_800_000L, 480), 1e-6f)
        assertEquals(Band.GREEN, bandFor(ReminderTimer.fractionOf(-1_800_000L, 480), 0.30f))
    }

    @Test
    fun futureStart_stillSchedulesTheOrangeBoundary() {
        val now = 10_000_000L
        val r = Reminder(
            id = 1L, text = "pill", durationMinutes = 480,
            startTimestamp = now + 1_800_000L, // waiting: starts in 30 min
            orangeThreshold = 0.70f, steadyCycle = true,
        )
        val expectedOrangeAt = r.startTimestamp + (durMs * 0.70f).toLong()
        assertEquals(expectedOrangeAt, nextBoundaryMs(r, now))
    }
}
