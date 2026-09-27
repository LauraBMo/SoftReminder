package com.softreminders.data

import com.softreminders.domain.Band
import com.softreminders.domain.ReminderTimer
import com.softreminders.domain.bandFor
import com.softreminders.domain.nextBoundaryMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The steady-cycle reset rule (kind II): the anchor advances by whole cycles,
 * never to `now`, so the grid a medicine-style rhythm lives on cannot drift.
 * Also pins how the rest of the domain treats the negative elapsed a steady
 * early reset produces: the fraction STILL clamps to 0 — that clamp is what keeps
 * every displayed percentage in range — but the BAND does not read plain green. A
 * reminder whose anchor is still ahead has already had its dose taken, and must
 * not look like one that has just started. Since 2026-09-25 the wait is Green
 * PLUS A MARK rather than a colour of its own, so WAITING and GREEN paint the
 * same ARGB and are told apart by their value and by `showsDoneMark`. The
 * boundary alarm is aimed at the wait→green flip at the grid boundary as well as
 * at the orange and red crossings, because that flip still clears the mark and
 * nothing else would have painted it.
 */
class SteadyResetTest {

    private val start = 1_000_000L
    private val durMs = 8 * 3_600_000L // an 8h cycle

    /** A "now" well clear of [start], so a future anchor reads as genuinely ahead. */
    private val now = 10_000_000L

    /** A steady-cycle reminder reset early: starts in 30 min, so it is WAITING. */
    private fun waiting() = Reminder(
        id = 1L, text = "pill", durationMinutes = 480,
        startTimestamp = now + 1_800_000L,
        orangeThreshold = 0.70f, steadyCycle = true,
    )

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

    // ── the wait phase (improvement list: early click colours differently) ────

    @Test
    fun negativeElapsed_clampsToZeroFraction_butReadsAsWaiting() {
        // The clamp is load-bearing and stays: it is what keeps every percentage
        // this app displays inside [0,100].
        assertEquals(0f, ReminderTimer.fractionOf(-1_800_000L, 480), 1e-6f)

        // But the fraction cannot CARRY the wait — 0 is also "just started" — so
        // the band takes the fact separately. Same number, same PAINTED colour
        // since the mark replaced the wait's own token, and the fraction-only form
        // is untouched by it (waiting defaults to false).
        assertEquals(Band.GREEN, bandFor(0f, 0.70f))
        assertEquals(Band.WAITING, bandFor(waiting(), now))
    }

    @Test
    fun waiting_isNotForAnOrdinaryReminderWithAnAnchorAheadOfNow() {
        // A wall clock that jumps BACKWARDS leaves a normal reminder with its
        // anchor briefly ahead of now. Nothing has been taken, so it must not
        // claim to be waiting — only a steady cycle holds a slot open.
        val jumped = waiting().copy(steadyCycle = false)
        assertEquals(Band.GREEN, bandFor(jumped, now))
    }

    @Test
    fun aPausedReminder_isNeverWaiting() {
        // Pausing WHILE waiting records a negative offset (now - startTimestamp is
        // negative then), so this shape is reachable. Standby still wins: the row
        // is grey, outside the cycle, and its tile is gone from the widget.
        assertEquals(Band.GREEN, bandFor(waiting().copy(pausedElapsedMs = -1_800_000L), now))
    }

    @Test
    fun theWaitEndsSharply_atTheGridBoundary() {
        // One ms either side of the boundary, and neither is a blend: the step is
        // exactly like every other boundary in this app, only it is the MARK that
        // steps here, not the colour (both sides are Green).
        assertEquals(Band.WAITING, bandFor(waiting().copy(startTimestamp = now + 1L), now))
        assertEquals(Band.GREEN, bandFor(waiting().copy(startTimestamp = now), now))
        assertEquals(Band.GREEN, bandFor(waiting().copy(startTimestamp = now - 1L), now))
    }

    @Test
    fun waitingBand_sharesGreensColour_butNeverItsValue() {
        // The wait is GREEN PLUS A MARK since 2026-09-25, so the two painting the
        // same ARGB is the design. This test asserted the opposite until then
        // ("it must not be Green", the regression that would have left the rest of
        // this file green) — the guard is now inverted, and the reason is below.
        assertEquals(0xFFB8CFA3.toInt(), Band.WAITING.colorInt)
        assertEquals(Band.GREEN.colorInt, Band.WAITING.colorInt)

        // What replaces that guard, and the reason the two may NEVER be merged into
        // one value: the widget repaints by diffing each tile's Band against
        // BandCache. Collapse the wait into GREEN and the boundary repaint is
        // skipped as a no-op, so the check stays on a tile whose cycle has already
        // restarted, until the 30-minute net happens to fire.
        assertNotEquals(Band.GREEN, Band.WAITING)

        // And the mark hangs off exactly one band. If a second band ever claims it,
        // a tile paints a check for a state that was never a wait.
        assertEquals(listOf(Band.WAITING), Band.entries.filter { it.showsDoneMark }.toList())
    }

    @Test
    fun aWaitingReminder_schedulesItsWaitToGreenBoundary() {
        // THE FLIP THE TICK HAS TO BE AIMED AT. Without this the orange case
        // claims a waiting reminder, because its anchor is in the future and so
        // `now < startTimestamp < orangeAt`. The tick would then arrive when the
        // band was already orange, and the tile would jump the wait state ->
        // orange with green never painted. Seen on the phone before this existed.
        assertEquals(waiting().startTimestamp, nextBoundaryMs(waiting(), now))
    }

    @Test
    fun theWaitBoundaryIsScheduledOnlyWhileWaiting() {
        // Past the boundary, the schedule moves on to the change that is actually
        // next rather than re-arming the one just crossed.
        val justPast = waiting().copy(startTimestamp = now - 60_000L)
        val orangeAt = justPast.startTimestamp + (durMs * 0.70f).toLong()
        assertEquals(orangeAt, nextBoundaryMs(justPast, now))

        // An ORDINARY reminder with an anchor ahead of now (a backwards clock
        // jump) has no colour change at that instant - it is green either side -
        // so nothing is aimed at it. This is what gates the case on isWaiting
        // rather than on the raw comparison.
        val jumped = waiting().copy(steadyCycle = false)
        val jumpedOrangeAt = jumped.startTimestamp + (durMs * 0.70f).toLong()
        assertEquals(jumpedOrangeAt, nextBoundaryMs(jumped, now))
    }
}
