package com.softreminders.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Reordering: moving a reminder to an index in the list the user is looking at.
 *
 * The whole feature is this one function. The list order IS the display order —
 * nothing in the app sorts it, and [ReminderJson] writes the array in order — so
 * there is no order field to keep in step and no migration for already-saved
 * reminders. That is worth pinning, because the obvious "add an order column"
 * design would need exactly the migration this one avoids.
 *
 * The index semantics are the fiddly part and the reason these tests exist:
 * [toIndex] is a position in the FINAL list, which is what a drag computes from how
 * many row-heights the finger travelled.
 *
 * ⚠ THE IDS HERE ARE 11/22/33/44 ON PURPOSE. The first version of this file used
 * ids 1,2,3,4 with lists of four, so id 3 sat at index 2 — and `moved(3L, 3)` then
 * meant "move the third reminder to the end", not "leave it alone". The test failed
 * and the FUNCTION was right. Keep the ids from colliding with the indices.
 */
class ReorderTest {

    private fun list(vararg ids: Long) =
        ids.map { Reminder(id = it, text = "r$it", durationMinutes = 60, startTimestamp = 1_000L) }

    private fun idsOf(l: List<Reminder>) = l.map { it.id }

    @Test
    fun moved_down_landsAtTheTargetIndex() {
        // 11 is at index 0; to index 2 means it ends up THIRD, with 22 and 33
        // shuffled up behind it.
        assertEquals(listOf(22L, 33L, 11L, 44L), idsOf(list(11L, 22L, 33L, 44L).moved(11L, 2)))
    }

    @Test
    fun moved_up_landsAtTheTargetIndex() {
        assertEquals(listOf(11L, 44L, 22L, 33L), idsOf(list(11L, 22L, 33L, 44L).moved(44L, 1)))
    }

    @Test
    fun moved_toTheFirstAndLastSlots() {
        assertEquals(listOf(44L, 11L, 22L, 33L), idsOf(list(11L, 22L, 33L, 44L).moved(44L, 0)))
        assertEquals(listOf(11L, 22L, 44L, 33L), idsOf(list(11L, 22L, 33L, 44L).moved(44L, 2)))
        // 33 is already at index 2, so index 2 is a no-op — the case that made the
        // id/index collision above so easy to get wrong. assertSame needs the list
        // built ONCE: `moved` returns the instance it was called on, so comparing
        // two separately-built lists would fail even when the behaviour is right.
        val original = list(11L, 22L, 33L, 44L)
        assertSame(original, original.moved(33L, 2))
    }

    @Test
    fun aNoOpMove_returnsTheSameListInstance() {
        // Not merely equal: same object, so a drag that ends where it started does
        // not hand the store a new list, and commit() does no work at all.
        val original = list(11L, 22L, 33L)
        assertSame(original, original.moved(22L, 1))
    }

    @Test
    fun anUnknownId_orAnOutOfRangeIndex_changesNothing() {
        val original = list(11L, 22L, 33L)
        assertSame(original, original.moved(99L, 0))
        assertSame(original, original.moved(11L, 3))
        assertSame(original, original.moved(11L, -1))
    }

    @Test
    fun everyoneElseKeepsTheirRelativeOrder() {
        // The failure this catches is a reorder that moves the right row but
        // reshuffles its neighbours.
        assertEquals(listOf(11L, 33L, 44L, 55L, 22L), idsOf(list(11L, 22L, 33L, 44L, 55L).moved(22L, 4)))
    }

    @Test
    fun movingEveryRowInTurn_canReachAnyOrder() {
        // A drag sequence, as the store would see it: two moves that reverse the
        // list, which is the strongest thing a user can ask for with three rows.
        var l: List<Reminder> = list(11L, 22L, 33L)
        l = l.moved(33L, 0)
        assertEquals(listOf(33L, 11L, 22L), idsOf(l))
        l = l.moved(22L, 1)
        assertEquals(listOf(33L, 22L, 11L), idsOf(l))
    }

    @Test
    fun aSingleRowList_cannotBeMoved() {
        val one = list(11L)
        assertSame(one, one.moved(11L, 0))
    }
}
