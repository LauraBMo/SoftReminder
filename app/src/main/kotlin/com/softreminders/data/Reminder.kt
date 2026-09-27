package com.softreminders.data

import com.softreminders.domain.ReminderTimer

/**
 * One countdown reminder in the grid — the frozen data contract (§2).
 *
 * The color is never stored: it is recomputed from [startTimestamp] +
 * [durationMinutes] on every widget update / recomposition by ReminderTimer,
 * so it stays correct across reboot with no running timer.
 */
data class Reminder(
    val id: Long,                        // creation-time millis
    val text: String,                    // ≤ 24 chars, enforced at UI
    val durationMinutes: Int,            // ≥ 1, no upper bound
    val startTimestamp: Long,            // epoch ms; countdown anchor
    val orangeThreshold: Float = ReminderTimer.DEFAULT_ORANGE_AT, // clamped 0.30–0.95
    /**
     * Non-null ⇒ PAUSED (standby), frozen this far into the cycle. Pausing
     * records `now - startTimestamp` here; reactivating replays it as
     * `startTimestamp = now - pausedElapsedMs` and clears this back to null, so
     * the reminder continues from exactly where it stopped rather than
     * restarting. While paused, [startTimestamp] is stale and NOT consulted —
     * keeping its meaning single is the point of storing the offset instead.
     */
    val pausedElapsedMs: Long? = null,
    /**
     * "Steady cycle" (kind II): reset advances the anchor by whole cycles
     * instead of restarting from now, so the cycle keeps a fixed grid — made
     * for medicine-style rhythms where small early/late errors must not
     * accumulate. See [steadyResetStart]. An early reset leaves
     * [startTimestamp] in the FUTURE (elapsed is negative until the grid
     * boundary arrives — shown as "starts in …"); a late reset carries the
     * overshoot in as already-elapsed.
     */
    val steadyCycle: Boolean = false,
    /**
     * The [startTimestamp] that the last EFFECTIVE reset displaced, so that reset
     * can be undone. Non-null ⇒ this reminder has an undo on offer.
     *
     * It is the anchor itself rather than an elapsed offset on purpose: the app's
     * other rewind path ([com.softreminders.data.ReminderStore.restoreElapsed])
     * restores a FRACTION by re-anchoring to now, which for a steady-cycle
     * reminder moves the fixed grid — the one property that kind exists to keep.
     * An anchor restored exactly is correct for both kinds.
     *
     * Written by [afterReset] and retired by [afterUndo]. NOT set by an edit: see
     * [com.softreminders.data.ReminderStore.update], which clears it, because an
     * anchor recorded against an old cycle length no longer describes a sensible
     * position in the new one.
     */
    val previousStartTs: Long? = null,
) {
    val isPaused: Boolean get() = pausedElapsedMs != null
}

/**
 * The steady-cycle reset rule: the new anchor after a reset at [now], for a
 * cycle anchored at [startTimestamp] with period [durationMs].
 *
 * Every reset consumes one dose/slot, so the anchor advances a whole number of
 * cycles — never to `now` — keeping the grid fixed:
 *  - early reset (elapsed < duration): advance ONE cycle → the new start is in
 *    the future and elapsed runs negative until the boundary ("starts in 30 min");
 *  - late reset (duration ≤ elapsed < 2×): advance ONE cycle → the overshoot
 *    becomes already-elapsed time of the new slot;
 *  - very late (k whole cycles missed): advance k cycles, so elapsed always
 *    lands in [0, duration) — missed slots are skipped, the grid never moves;
 *  - already waiting (elapsed < 0, i.e. reset again before the boundary): a
 *    NO-OP — the next dose was already taken, so a second tap must not skip
 *    another whole cycle.
 */
fun steadyResetStart(startTimestamp: Long, durationMs: Long, now: Long): Long {
    if (durationMs <= 0L) return now
    val elapsed = now - startTimestamp
    if (elapsed < 0L) return startTimestamp
    val k = (elapsed / durationMs).coerceAtLeast(1L)
    return startTimestamp + k * durationMs
}

/**
 * The reminder after a RESET at [now], recording the anchor it displaced in
 * [Reminder.previousStartTs] so the reset can be undone.
 *
 * Both reset paths (the app row's circle, and a widget tile's tap) go through
 * here. They used to carry their own copy of this when-block, which is exactly
 * how two paths that must agree stop agreeing.
 *
 *  - PAUSED: a reset only zeroes the frozen offset — the anchor does not move, so
 *    nothing is recorded and any earlier offer is left standing.
 *  - STEADY CYCLE: the anchor advances whole cycles ([steadyResetStart]). Resetting
 *    again before the boundary is a deliberate NO-OP, and the previous offer is
 *    left standing rather than cleared, because this field means "the anchor the
 *    last EFFECTIVE reset displaced" — undo must always have something real to do.
 *  - ORDINARY: the anchor becomes [now].
 */
fun Reminder.afterReset(now: Long): Reminder {
    if (isPaused) return copy(pausedElapsedMs = 0L)
    val next = if (steadyCycle) {
        steadyResetStart(startTimestamp, durationMinutes * 60_000L, now)
    } else {
        now
    }
    return if (next == startTimestamp) this else
        copy(startTimestamp = next, previousStartTs = startTimestamp)
}

/**
 * Undo the last reset: put the anchor back exactly, and retire the offer so the
 * same reset cannot be undone twice. A no-op when nothing is on offer.
 */
fun Reminder.afterUndo(): Reminder =
    previousStartTs?.let { copy(startTimestamp = it, previousStartTs = null) } ?: this

/**
 * A copy of this reminder for the duplicate action: same title, cycle length,
 * threshold and kind — and a FRESH start at [now], with [newId].
 *
 * Fresh rather than mirroring the original's position, because a copy is a new
 * reminder: carrying over a half-elapsed dose would be actively wrong for the
 * medicine schedules this app is mostly used for. And it deliberately does not
 * inherit [previousStartTs] — it has no reset of its own to undo, so offering to
 * rewind a countdown that never ran would be a lie.
 *
 * A paused original produces an ACTIVE copy: "duplicate" means "another one of
 * these", and a copy that arrived switched off would be a surprise.
 */
fun Reminder.duplicated(newId: Long, now: Long): Reminder = copy(
    id = newId,
    startTimestamp = now,
    pausedElapsedMs = null,
    previousStartTs = null,
)

/**
 * The list with [id] moved so that it ends up AT [toIndex], or unchanged when it is
 * already there, the id is absent, or the target is outside the list.
 *
 * `removeAt` then `add`, in that order: the removal is what frees the slot, and
 * after it [toIndex] is still a valid insertion point because the target index is
 * expressed in the list the caller is looking at.
 *
 * The list ORDER is the whole of the reordering feature — nothing sorts the list
 * anywhere in the app, and [ReminderJson] writes the array in order — so there is
 * no order field to keep in step, and no migration for the reminders that already
 * exist.
 */
fun List<Reminder>.moved(id: Long, toIndex: Int): List<Reminder> {
    val from = indexOfFirst { it.id == id }
    if (from < 0 || toIndex !in indices || from == toIndex) return this
    return toMutableList().apply { add(toIndex, removeAt(from)) }
}

/**
 * An id for a new reminder: [now], or the first free millisecond after it.
 *
 * The id is creation-time millis, which is unique only if no two reminders are
 * ever created in the same millisecond. A human tapping "save" cannot do that,
 * but anything programmatic (a restore, an import, a seeded test) trivially can
 * — and a duplicate id is not a cosmetic problem: the list is keyed by id, so it
 * crashes the LazyColumn, and reset/update/delete would act on both rows at once.
 * Bumping keeps the "roughly when it was made" meaning intact.
 */
fun nextReminderId(existing: List<Reminder>, now: Long): Long {
    val taken = existing.mapTo(HashSet()) { it.id }
    var id = now
    while (id in taken) id++
    return id
}
