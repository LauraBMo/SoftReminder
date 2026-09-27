package com.softreminders.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Duplicating a reminder: same settings, FRESH start, and nothing inherited that
 * describes a history the copy never had.
 *
 * The two inheritance claims are the ones worth pinning, because both would be
 * plausible-looking bugs: a copy that kept the original's [Reminder.previousStartTs]
 * would offer to undo a reset it never received, and a copy of a PAUSED reminder
 * that stayed paused would arrive switched off.
 */
class DuplicateTest {

    private val now = 5_000_000L

    private val source = Reminder(
        id = 11L,
        text = "MediPsi",
        durationMinutes = 1440,
        startTimestamp = 1_000L,
        orangeThreshold = 0.903f,
        steadyCycle = true,
        previousStartTs = 900L,
    )

    @Test
    fun duplicate_keepsTheSettingsAndTheTitle() {
        val copy = source.duplicated(newId = 99L, now = now)
        assertEquals("MediPsi", copy.text)
        assertEquals(1440, copy.durationMinutes)
        assertEquals(0.903f, copy.orangeThreshold, 1e-6f)
        assertTrue("steady cycle is a kind, not a history", copy.steadyCycle)
    }

    @Test
    fun duplicate_startsFresh_atNow() {
        val copy = source.duplicated(newId = 99L, now = now)
        assertEquals(now, copy.startTimestamp)
        assertNotEquals("and not where the original is", source.startTimestamp, copy.startTimestamp)
    }

    @Test
    fun duplicate_getsANewId() {
        val copy = source.duplicated(newId = 99L, now = now)
        assertEquals(99L, copy.id)
        assertNotEquals(source.id, copy.id)
    }

    @Test
    fun duplicate_inheritsNoUndo() {
        // The source has one on offer; the copy must not, because it has no reset
        // of its own to undo.
        assertNull(source.duplicated(newId = 99L, now = now).previousStartTs)
    }

    @Test
    fun duplicateOfAPausedReminder_isActive() {
        val paused = source.copy(pausedElapsedMs = 60_000L)
        val copy = paused.duplicated(newId = 99L, now = now)
        assertNull(copy.pausedElapsedMs)
        assertFalse("a copy arrives running, not switched off", copy.isPaused)
    }

    @Test
    fun duplicate_reportsNoUndo_evenWhenTheOriginalWasJustReset() {
        // The closest to a real sequence: reset, then duplicate. The copy still has
        // nothing to undo, and the ORIGINAL keeps its offer untouched.
        val reset = source.afterReset(now)
        val copy = reset.duplicated(newId = 99L, now = now)
        assertNull(copy.previousStartTs)
        assertEquals("the original's offer is unaffected", 1_000L, reset.previousStartTs)
    }
}
