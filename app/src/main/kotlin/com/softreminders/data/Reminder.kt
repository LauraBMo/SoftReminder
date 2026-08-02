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
