package com.softreminders.widget

import android.content.Context
import android.content.SharedPreferences

/**
 * Widget-placement bookkeeping, and the one thing it exists for: knowing that the
 * user JUST added a widget, so the app can explain the exact-alarm permission the
 * next time it is open.
 *
 * Why the ask cannot happen AT the moment of placement. Adding a widget calls
 * [SoftReminderProvider.onUpdate], and an AppWidgetProvider is a BroadcastReceiver
 * — which Android 10+ bars from starting an activity. There is also no runtime
 * dialog for this permission: it is a system Settings screen, so a bare "jump
 * there" would be the only possible ask, with nothing to explain itself. Recording
 * the event and asking on the next launch is the one route that both survives the
 * restriction and lets the ask explain WHY first.
 *
 * The known-id set is what makes "every time a widget is added" literal. =onUpdate=
 * also fires for the 30-minute updatePeriodMillis net, for every reboot/clock
 * re-arm, and for a resize — so the ids are the only thing that separates an
 * ADDITION from a refresh. A resize or a periodic tick reconciles the set and arms
 * nothing.
 *
 * Deliberately NOT a "asked once ever" flag: the re-ask path is to remove the
 * widget and add it again, which re-arms this, so declining never leaves a prompt
 * asking forever and never needs a second mechanism to undo it.
 */
object WidgetAsk {

    private const val PREFS = "softreminders_widget"
    private const val KEY_KNOWN_IDS = "known_widget_ids"
    private const val KEY_PENDING = "pending_ask"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Reconcile against the widgets that exist now, arming the ask when one is new.
     *
     * [allIds] MUST be the AUTHORITATIVE set — AppWidgetManager.getAppWidgetIds —
     * and not the ids carried by the broadcast that triggered this. Those are
     * documented as "the IDs for which an update is needed", which is not the same
     * claim as "the IDs that exist": a refresh of one widget would look like the
     * others had just appeared, and arm the ask for a widget nobody added.
     * getAppWidgetIds is the only thing that knows how many exist.
     *
     * The first call after this feature ships seeds the set WITHOUT arming: an
     * existing widget is not one the user just added, so an upgrade must not produce
     * an ask out of nowhere. Only an addition seen against a set we had already
     * recorded counts.
     */
    fun noteWidgets(context: Context, allIds: IntArray) {
        val p = prefs(context)
        val seeded = p.contains(KEY_KNOWN_IDS)
        val known = p.getString(KEY_KNOWN_IDS, "")
            .orEmpty()
            .split(',')
            .mapNotNull { it.toIntOrNull() }
            .toSet()
        val added = seeded && allIds.any { it !in known }

        val editor = p.edit().putString(KEY_KNOWN_IDS, allIds.joinToString(","))
        if (added) editor.putBoolean(KEY_PENDING, true)
        editor.apply()
    }

    /** True while a widget has been added and the ask has not been settled. */
    fun isPending(context: Context): Boolean = prefs(context).getBoolean(KEY_PENDING, false)

    /**
     * Settle the ask: the user acted on it, or the permission is already granted.
     * Only adding a widget again re-arms it, which IS the re-ask path.
     */
    fun clear(context: Context) {
        prefs(context).edit().putBoolean(KEY_PENDING, false).apply()
    }
}
