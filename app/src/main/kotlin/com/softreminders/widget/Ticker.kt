package com.softreminders.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.softreminders.data.ReminderStore
import com.softreminders.domain.nextBoundaryMs

/**
 * Boundary tick scheduler — the efficient, battery-cheap [B] path.
 *
 * With sharp bands a color only changes at 2 instants per reminder, so we set
 * ONE INEXACT alarm at the soonest upcoming boundary across all reminders. It
 * needs NO exact-alarm permission on targetSdk 36 — a real battery + permission
 * win on OnePlus. The interactive reset repaint does not depend on this at all.
 *
 * How inexact, measured (dumpsys alarm, OxygenOS): windowLength 3600000 — the OS
 * may batch the firing up to an HOUR late, not the "~30s" the v3 notes claimed.
 * That is why the 30-min updatePeriodMillis net exists: in practice it, not this
 * alarm, is what bounds how stale a tile can look.
 *
 * This is a CHAIN — each firing schedules the next — so a single dropped alarm
 * used to stop the widget updating forever. Two things guard that now: the
 * alarm is [AlarmManager.setAndAllowWhileIdle] (see below), and the widget also
 * carries a non-zero updatePeriodMillis as an independent self-healing net.
 */
object Ticker {

    const val ACTION_TICK = "com.softreminders.action.TICK"
    private const val REQ_CODE = 7012

    /**
     * (Re)arms the one alarm at the soonest upcoming boundary, or cancels it if
     * none exists. Reads [ReminderStore] itself rather than taking a list, so no
     * caller can hand it a stale or differently-filtered view of the reminders —
     * the store's current active list IS the schedule's input, by construction.
     */
    fun scheduleNextBoundary(context: Context, now: Long = System.currentTimeMillis()) {
        val reminders = ReminderStore.get(context).activeSnapshot()
        val next = reminders.mapNotNull { nextBoundaryMs(it, now) }.minOrNull()
        if (next == null) {
            cancel(context)
            return
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = next.coerceAtLeast(now + 1_000L)
        // Still INEXACT and still permission-free — never setExact*. But NOT plain
        // set(RTC, …): that is non-wakeup and Doze parks it until the next
        // maintenance window, which on OxygenOS could mean never. setAndAllowWhileIdle
        // is the one inexact alarm Doze honors; it is rate-limited to roughly one
        // per 9 min per app, and our boundaries are hours-to-days apart.
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(context))
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, SoftReminderProvider::class.java).setAction(ACTION_TICK)
        return PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
