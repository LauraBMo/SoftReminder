package com.softreminders.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ids are creation-time millis, which is unique only as long as no two
 * reminders are made in the same millisecond. The list is keyed by id, so a
 * duplicate is not cosmetic: it crashes the LazyColumn and makes
 * reset/update/delete hit two rows at once.
 */
class ReminderIdTest {

    private fun reminder(id: Long) =
        Reminder(id = id, text = "r", durationMinutes = 60, startTimestamp = id)

    @Test
    fun freeMillisecond_isUsedAsIs() {
        assertEquals(500L, nextReminderId(emptyList(), 500L))
        assertEquals(500L, nextReminderId(listOf(reminder(499L), reminder(501L)), 500L))
    }

    @Test
    fun takenMillisecond_bumpsToTheNextFreeOne() {
        assertEquals(501L, nextReminderId(listOf(reminder(500L)), 500L))
        // A run of taken ids is walked through, not just stepped past once.
        val run = listOf(500L, 501L, 502L).map(::reminder)
        assertEquals(503L, nextReminderId(run, 500L))
    }

    @Test
    fun bumpingNeverCollidesWithLaterIds() {
        // 500 and 501 taken, 502 free even though 503 exists beyond it.
        val existing = listOf(500L, 501L, 503L).map(::reminder)
        assertEquals(502L, nextReminderId(existing, 500L))
    }

    @Test
    fun repeatedAddsInOneMillisecond_allGetDistinctIds() {
        // The real scenario: a restore/import loop faster than the clock ticks.
        var list = emptyList<Reminder>()
        repeat(5) { list = list + reminder(nextReminderId(list, 1_000L)) }
        assertEquals(listOf(1000L, 1001L, 1002L, 1003L, 1004L), list.map { it.id })
        assertEquals(5, list.map { it.id }.toSet().size)
    }
}
