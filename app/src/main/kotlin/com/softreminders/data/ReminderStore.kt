package com.softreminders.data

import android.content.Context
import com.softreminders.domain.ReminderTimer
import com.softreminders.widget.SoftReminderProvider
import com.softreminders.widget.Ticker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The single owner of reminder state and the keystone of the widget↔config
 * merge (§2). SharedPreferences + org.json is the *entire* persistence layer —
 * no database. The whole list lives under one JSON key.
 *
 * Reactivity: [reminders] is a StateFlow the Compose UI collects. Every mutator
 * updates it synchronously (so reads stay consistent and add() can return the
 * new row), then dispatches widget invalidation off the main thread.
 *
 * App-side mutations repaint the classic RemoteViews widget via
 * [SoftReminderProvider.refreshAll] and re-arm the boundary tick. The widget's
 * OWN tap-reset does not go through here — the provider recolors the tapped tile
 * synchronously and calls [resetInPlace] + [persist] directly (the instant path).
 */
class ReminderStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    // Default (background pool) so invalidation starts on a free worker rather
    // than queueing behind the app's own UI work on the main thread during add.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _reminders = MutableStateFlow(load())
    /** Updated after every mutation, in insertion order. */
    val reminders: StateFlow<List<Reminder>> = _reminders.asStateFlow()

    private fun load(): List<Reminder> = ReminderJson.decode(prefs.getString(KEY_REMINDERS, null))

    // ── reads ────────────────────────────────────────────────────────────────

    /** Pure in-memory read — never touches disk. The full list, paused included. */
    fun snapshot(): List<Reminder> = _reminders.value

    /**
     * The list the WIDGET paints: paused reminders are hidden entirely.
     *
     * ⚠ Widget tap handlers must resolve a tile by its reminder [Reminder.id],
     * not by list index. The tap's PendingIntent carries an id and the handler
     * re-finds the row in the CURRENT snapshot, so a delete or pause between
     * paint and tap can no longer reset the WRONG reminder.
     */
    fun activeSnapshot(): List<Reminder> = _reminders.value.filter { !it.isPaused }

    // ── writes ─────────────────────────────────────────────────────────────

    /**
     * Adds a new reminder. [elapsedMs] lets it start partway into its cycle
     * (0 = fresh): startTimestamp is set so that much has already elapsed.
     */
    fun add(
        text: String,
        durationMinutes: Int,
        orangeThreshold: Float,
        elapsedMs: Long,
        steadyCycle: Boolean,
    ): Reminder {
        val now = System.currentTimeMillis()
        // The id is derived INSIDE the transform, against the list this add
        // actually lands on, so a collision cannot slip through a retry.
        val newList = commit { list ->
            list + Reminder(
                id = nextReminderId(list, now),
                text = text,
                durationMinutes = durationMinutes,
                startTimestamp = now - elapsedMs,
                orangeThreshold = ReminderTimer.clampThreshold(orangeThreshold),
                steadyCycle = steadyCycle,
            )
        }
        return newList.last()
    }

    /**
     * Updates a reminder's metadata — text, duration, threshold, cycle mode — and
     * deliberately LEAVES THE COUNTDOWN ALONE: startTimestamp and pausedElapsedMs
     * are untouched. The edit screen captures its target when it opens, so anything
     * that moves the countdown while the screen sits open (a widget tap-reset, or
     * just time passing) would be replayed as a stale position on save. Restoring
     * a position is a separate, explicit action — see [restoreElapsed], driven
     * only by the screen's elapsed slider.
     */
    fun update(
        id: Long,
        text: String,
        durationMinutes: Int,
        orangeThreshold: Float,
        steadyCycle: Boolean,
    ) {
        commit { list ->
            list.map {
                if (it.id == id) {
                    it.copy(
                        text = text,
                        durationMinutes = durationMinutes,
                        orangeThreshold = ReminderTimer.clampThreshold(orangeThreshold),
                        steadyCycle = steadyCycle,
                        // An edit RETIRES any undo on offer. The recorded anchor was
                        // a position in the OLD cycle, so against a changed length
                        // or threshold it can describe a nonsensical place - before
                        // the cycle began, or past its end. Dropping the offer is the
                        // only way undo can never produce that; the cost is that a
                        // reset cannot be undone across an edit, which is a sequence
                        // nobody has asked for.
                        previousStartTs = null,
                    )
                } else {
                    it
                }
            }
        }
    }

    /**
     * Restores a reminder's countdown position from the edit screen's elapsed
     * slider: startTimestamp is set so [elapsedMs] has elapsed. This is the ONLY
     * edit path that moves the anchor, and it runs only when the user actually
     * drags the bar (e.g. to undo an accidental reset) — a deliberate capability,
     * per user request, kept separate from [update] so an untouched save can never
     * rewind the countdown on its own.
     *
     * The position is in MILLISECONDS, not minutes: minute granularity is a fifth
     * of a five-minute cycle, so a coarser unit would snap short reminders' clocks.
     *
     * Restoring on a PAUSED reminder keeps it paused and writes the new position to
     * the frozen offset instead, so it cannot silently restart a standby clock.
     */
    fun restoreElapsed(id: Long, elapsedMs: Long) {
        val now = System.currentTimeMillis()
        commit { list ->
            list.map {
                if (it.id == id) {
                    it.copy(
                        startTimestamp = if (it.isPaused) it.startTimestamp else now - elapsedMs,
                        pausedElapsedMs = if (it.isPaused) elapsedMs else null,
                    )
                } else {
                    it
                }
            }
        }
    }

    /**
     * Restarts a reminder's countdown (back to green). For a paused reminder
     * that means rewinding the frozen offset to zero — it stays in standby.
     * A STEADY-CYCLE reminder does not restart from now: the anchor advances
     * by whole cycles so the grid holds — see [steadyResetStart].
     */
    fun reset(id: Long) {
        val now = System.currentTimeMillis()
        commit { list ->
            list.map { if (it.id == id) it.afterReset(now) else it }
        }
    }

    /**
     * Undo the last reset on [id]: put its anchor back exactly, and retire the
     * offer. A no-op where nothing is on offer.
     *
     * Deliberately NOT [restoreElapsed]: that one restores a FRACTION by
     * re-anchoring to now, which for a steady-cycle reminder moves the fixed grid
     * it exists to keep. Here the anchor itself goes back, which is the only shape
     * that is right for both kinds.
     */
    fun undoReset(id: Long) {
        commit { list ->
            list.map { if (it.id == id) it.afterUndo() else it }
        }
    }

    /**
     * Duplicate [id]: a fresh copy, inserted directly AFTER the original so it
     * appears where the user was looking rather than at the end of the list.
     *
     * The new id is derived INSIDE the transform, against the list this copy
     * actually lands on, for the same reason [add] does it there: a collision
     * cannot slip through a retry. The transform stays pure — nothing is captured
     * from it — because it may be re-run under CAS contention.
     */
    fun duplicate(id: Long) {
        val now = System.currentTimeMillis()
        commit { list ->
            val at = list.indexOfFirst { it.id == id }
            if (at < 0) {
                list
            } else {
                list.toMutableList().apply {
                    add(at + 1, list[at].duplicated(nextReminderId(list, now), now))
                }
            }
        }
    }

    /**
     * Reorder: move [id] so it sits at [toIndex]. The list order IS the display
     * order — nothing sorts it — so this one commit is the entire persistence of a
     * drag, and no reminder needs an order field.
     */
    fun move(id: Long, toIndex: Int) {
        commit { list -> list.moved(id, toIndex) }
    }

    /**
     * Standby: freeze the reminder where it is. The timer stops, the row greys
     * out, and its tile leaves the widget — but nothing is deleted.
     */
    fun pause(id: Long) {
        val now = System.currentTimeMillis()
        commit { list ->
            list.map { r ->
                if (r.id == id && !r.isPaused) {
                    val elapsed = now - r.startTimestamp
                    // A steady-cycle reminder can legitimately be BEFORE its start
                    // ("starts in 30 min"); freezing must keep that negative offset
                    // or reactivation would land at 0% instead of back in the wait.
                    r.copy(pausedElapsedMs = if (r.steadyCycle) elapsed else elapsed.coerceAtLeast(0L))
                } else {
                    r
                }
            }
        }
    }

    /** Reactivate: continue from exactly where [pause] froze it, not from zero. */
    fun resume(id: Long) {
        val now = System.currentTimeMillis()
        commit { list ->
            list.map {
                val frozen = it.pausedElapsedMs
                if (it.id == id && frozen != null) {
                    it.copy(startTimestamp = now - frozen, pausedElapsedMs = null)
                } else {
                    it
                }
            }
        }
    }

    /**
     * IN-MEMORY reset only — updates the list + StateFlow, no disk, no widget
     * refresh. The widget provider calls this on a tile tap, paints the tile
     * green synchronously itself, then calls [persist] async. Keeping disk and
     * widget-refresh off this path is what makes the tap instant.
     */
    fun resetInPlace(id: Long, now: Long = System.currentTimeMillis()) {
        _reminders.update { list ->
            list.map {
                // !isPaused guard: a paused reminder has no tile to tap, so this is
                // unreachable in practice - it keeps the fast path from ever
                // resurrecting a standby reminder's clock behind the user's back.
                // The reset is [afterReset], the same function the app row's path
                // uses, so the two cannot drift.
                if (it.id != id || it.isPaused) it else it.afterReset(now)
            }
        }
    }

    /** Persist the current in-memory list to prefs (off the paint path). */
    suspend fun persist() = withContext(Dispatchers.IO) {
        prefs.edit().putString(KEY_REMINDERS, ReminderJson.encode(_reminders.value)).apply()
    }

    fun delete(id: Long) {
        commit { list -> list.filterNot { it.id == id } }
    }

    // ── the one write path: emit → persist → invalidate off-main ─────────────

    /**
     * Applies [transform] to the list, then persists and invalidates.
     *
     * It takes a TRANSFORM rather than a finished list so the read-modify-write
     * is atomic ([MutableStateFlow.update] is a CAS loop). Callers used to build
     * the new list from `_reminders.value` and hand it over, which is a lost
     * update waiting to happen: writers genuinely run on different threads here
     * — widget taps arrive on the broadcast/IO path, app edits on the main
     * thread, and the OS's 30-minute refresh on its own. [transform] may
     * therefore be re-run under contention, so it must stay pure.
     */
    private fun commit(transform: (List<Reminder>) -> List<Reminder>): List<Reminder> {
        val committed = _reminders.updateAndGet(transform)
        // Encode from the CURRENT value rather than this call's own result, so an
        // interleaved commit's changes are never written back out of date.
        val latest = _reminders.value
        prefs.edit().putString(KEY_REMINDERS, ReminderJson.encode(latest)).apply()
        scope.launch {
            SoftReminderProvider.refreshAll(appContext)
            // Ticker reads this store itself; the emit above happened before this
            // launch, so it sees (at least) this commit's value.
            Ticker.scheduleNextBoundary(appContext)
        }
        // This call's OWN result, so add() can identify the row it just appended
        // even if another commit has landed since.
        return committed
    }

    companion object {
        const val PREFS_NAME = "softreminders_prefs"
        const val KEY_REMINDERS = "reminders"

        @Volatile
        private var instance: ReminderStore? = null

        /** Process-wide singleton so app and widget share one StateFlow. */
        fun get(context: Context): ReminderStore =
            instance ?: synchronized(this) {
                instance ?: ReminderStore(context).also { instance = it }
            }
    }
}
