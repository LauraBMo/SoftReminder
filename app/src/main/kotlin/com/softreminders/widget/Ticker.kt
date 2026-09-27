package com.softreminders.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.softreminders.data.ReminderStore
import com.softreminders.domain.nextBoundaryMs
import com.softreminders.domain.useExactAlarms

/**
 * Boundary tick scheduler — the efficient, battery-cheap [B] path.
 *
 * With sharp bands a color changes only at a boundary, so we set ONE alarm at the
 * soonest one across all reminders: the wait-to-green flip of a steady-cycle
 * reminder reset early, the orange crossing, or done (see [nextBoundaryMs]). The
 * interactive reset repaint does not depend on this at all.
 *
 * INEXACT BY DEFAULT, exact only when the user has granted the exact-alarm
 * special access (branch exact-alarm; see [useExactAlarms]). The default path
 * needs no permission at all, which on targetSdk 36 is a real battery and
 * permission win on OnePlus.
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
        // Never plain set(RTC, …): that is non-wakeup and Doze parks it until the
        // next maintenance window, which on OxygenOS could mean never. Both
        // branches below are Doze-honored wakeups.
        if (useExactAlarms(Build.VERSION.SDK_INT, grantedExactAlarms(am))) {
            // EXPERIMENTAL, branch exact-alarm. Only reachable while the special
            // access is granted; see the manifest note for why that is
            // SCHEDULE_EXACT_ALARM and never USE_EXACT_ALARM. Still a WAKEUP alarm,
            // so Doze rate-limits it like any other: the grant buys punctuality
            // while the device is AWAKE, not fidelity in a pocket.
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(context))
        } else {
            // The inexact default. Rate-limited to roughly one per 9 min per app,
            // and our boundaries are hours-to-days apart - but its WINDOW is the
            // measured hour, which is what the exact branch above is buying.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(context))
        }
    }

    /**
     * The special access, re-read on EVERY arm rather than cached. It is a
     * per-user toggle that can be revoked at any moment, and this check is the
     * only thing standing between [AlarmManager.setExactAndAllowWhileIdle] and a
     * SecurityException. Guarded on 31 for the call itself, since the method does
     * not exist below it; [useExactAlarms] carries the rest of the rule.
     */
    private fun grantedExactAlarms(am: AlarmManager): Boolean =
        Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms()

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
