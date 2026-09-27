package com.softreminders.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Resetting a reminder, and undoing that reset.
 *
 * The important claim here is the ANCHOR: undo puts `startTimestamp` back exactly,
 * and does NOT restore a fraction of the cycle by re-anchoring to now. That
 * distinction is the whole reason [Reminder.previousStartTs] stores a timestamp
 * instead of an offset, and it is not theoretical - the app's other rewind path
 * ([com.softreminders.data.ReminderStore.restoreElapsed]) works the second way, and
 * for a steady-cycle reminder it would move the fixed grid, which is the one
 * property that kind exists to keep. [undoRestoresTheAnchor_notAnElapsedFraction]
 * is written to fail against that implementation.
 *
 * Pure JVM: these are the [Reminder.afterReset] / [Reminder.afterUndo] functions,
 * the single home both reset paths (the app row's circle and a widget tile's tap)
 * now go through.
 */
class ResetUndoTest {

    private val start = 1_000_000L
    private val durMs = 8 * 3_600_000L

    private fun ordinary(anchor: Long = start) = Reminder(
        id = 1L, text = "water", durationMinutes = 480, startTimestamp = anchor,
    )

    private fun steady(anchor: Long = start) = Reminder(
        id = 2L, text = "pill", durationMinutes = 480, startTimestamp = anchor,
        steadyCycle = true,
    )

    @Test
    fun reset_recordsTheAnchorItDisplaced() {
        val now = start + durMs / 2
        val after = ordinary().afterReset(now)
        assertEquals(now, after.startTimestamp)
        assertEquals(start, after.previousStartTs)
    }

    @Test
    fun undoRestoresTheAnchor_notAnElapsedFraction() {
        val resetNow = start + durMs / 2
        val undoNow = resetNow + 5_000L     // the undo happens later, as it must
        val undone = ordinary().afterReset(resetNow).afterUndo()

        assertEquals("the anchor is back, exactly", start, undone.startTimestamp)
        assertNull("the offer is retired", undone.previousStartTs)

        // What a fraction-restoring undo would have produced: the same POSITION in
        // the cycle, re-anchored to the moment of the undo. Deliberately a different
        // instant, so this test fails against that implementation rather than
        // passing by accident - which is the whole reason the field is an anchor.
        val atUndoTime = undoNow - (resetNow - start)
        assertNotEquals("a re-anchoring undo would land here", atUndoTime, undone.startTimestamp)
    }

    @Test
    fun steadyReset_recordsTheOldAnchor_andUndoPutsTheGridBack() {
        val resetNow = start + durMs - 1_800_000L // 30 min before the boundary
        val reset = steady().afterReset(resetNow)
        assertEquals(start + durMs, reset.startTimestamp) // one whole cycle on
        assertEquals(start, reset.previousStartTs)

        val undone = reset.afterUndo()
        assertEquals(start, undone.startTimestamp)
        // The grid is what steady cycle is FOR, so the boundary instants must be
        // untouched. Any re-anchoring undo would land between them and shift every
        // future dose; this modulo is what catches that.
        assertEquals("the anchor is still on the grid", 0L, (undone.startTimestamp - start) % durMs)
    }

    @Test
    fun steadyReset_whileAlreadyWaiting_isANoOp_thatLeavesTheOfferStanding() {
        // Reset twice before the boundary: the second is deliberate no-op so a
        // double tap cannot skip a dose. Since nothing moved, the FIRST reset's
        // undo must still be on offer - clearing it would trade a real undo for
        // nothing.
        val now = start + durMs / 2
        val once = steady().afterReset(now)          // anchor -> start + durMs
        val twice = once.afterReset(now + 1_000L)    // still waiting: no-op
        assertEquals(once.startTimestamp, twice.startTimestamp)
        assertEquals("the first reset's undo survives the no-op", start, twice.previousStartTs)
        assertEquals(start, twice.afterUndo().startTimestamp)
    }

    @Test
    fun undoTwice_cannotRewindTwice() {
        val now = start + durMs / 2
        val undone = ordinary().afterReset(now).afterUndo().afterUndo()
        assertEquals(start, undone.startTimestamp)
        assertNull(undone.previousStartTs)
    }

    @Test
    fun undoWithNothingOnOffer_changesNothing() {
        val untouched = ordinary()
        assertEquals(untouched, untouched.afterUndo())
    }

    @Test
    fun resetOnAPausedReminder_zeroesTheOffsetAndRecordsNothing() {
        // A reset while paused only restarts the FROZEN offset; the anchor does not
        // move, so there is nothing to undo and no offer is invented.
        val paused = Reminder(
            id = 3L, text = "water", durationMinutes = 480,
            startTimestamp = start, pausedElapsedMs = durMs / 3,
        )
        val after = paused.afterReset(start + durMs * 5)
        assertEquals(0L, after.pausedElapsedMs)
        assertEquals("anchor untouched", start, after.startTimestamp)
        assertNull(after.previousStartTs)
    }

    @Test
    fun anOrdinaryResetAtTheAnchorItself_isANoOp() {
        // next == anchor, so nothing moved and nothing is recorded. The same guard
        // that makes the steady double-tap a no-op, not a special case for it.
        val r = Reminder(id = 4L, text = "x", durationMinutes = 1, startTimestamp = 42L)
        val after = r.afterReset(42L)
        assertEquals(r, after)
        assertNull(after.previousStartTs)
    }
}
