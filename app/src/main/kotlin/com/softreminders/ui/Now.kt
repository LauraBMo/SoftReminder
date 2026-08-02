package com.softreminders.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.softreminders.data.Reminder
import kotlinx.coroutines.delay

/** Never tick faster than this — below a second nothing legible changes. */
private const val MIN_INTERVAL_MS = 1_000L

/** Never tick slower than this — the Phase 1 value, all a multi-day cycle needs. */
private const val MAX_INTERVAL_MS = 30_000L

/**
 * How often the UI clock must sample so the displayed percentage moves in steps
 * of about ONE POINT: 1% of a cycle is `durationMinutes * 600` ms.
 *
 * A fixed 30s (what this used to be) is fine for a multi-day reminder, where 30s
 * is 0.03% of the cycle, but it is 10% of a five-minute one — which is exactly
 * why short reminders felt like they jumped in coarse steps while long ones
 * looked smooth. [shortestActiveMinutes] is the shortest cycle actually on
 * screen; null (nothing active) means nothing is moving, so tick as slowly as
 * allowed.
 */
fun tickIntervalFor(shortestActiveMinutes: Int?): Long {
    if (shortestActiveMinutes == null || shortestActiveMinutes <= 0) return MAX_INTERVAL_MS
    return (shortestActiveMinutes * 600L).coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)
}

/**
 * A "now" that actually advances, for anything whose appearance is a function of
 * the clock (row tint, elapsed percentage).
 *
 * Without this the config screen reads System.currentTimeMillis() during
 * composition and then never recomposes — [com.softreminders.data.ReminderStore]'s
 * StateFlow only emits on a mutation — so a warm resume showed percentages frozen
 * at whenever the screen last composed. A cold start looked correct, which is
 * exactly what hid the bug.
 *
 * The rate adapts to the shortest ACTIVE reminder being displayed (see
 * [tickIntervalFor]); paused reminders are excluded because a frozen percentage
 * never moves no matter how fast we sample. Ticks only while STARTED, and
 * [repeatOnLifecycle] restarts the loop on every resume, so returning to the app
 * samples immediately rather than a whole interval late.
 */
@Composable
fun rememberNow(reminders: List<Reminder>): Long {
    val owner = LocalLifecycleOwner.current
    val intervalMs = tickIntervalFor(
        reminders.filter { !it.isPaused }.minOfOrNull { it.durationMinutes },
    )
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(owner, intervalMs) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(intervalMs)
            }
        }
    }
    return now
}
