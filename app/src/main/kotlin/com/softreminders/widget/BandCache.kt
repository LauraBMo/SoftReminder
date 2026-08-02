package com.softreminders.widget

import com.softreminders.domain.Band
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-widget last-rendered band for each tile slot. The tick path diffs against
 * this so an unchanged tile costs zero IPC, and a tick where nothing moved is a
 * full no-op. Seeded by every full push; a slot is null when its tile is unused.
 */
object BandCache {
    private val byWidget = ConcurrentHashMap<Int, Array<Band?>>()

    fun of(widgetId: Int): Array<Band?> =
        byWidget.getOrPut(widgetId) { arrayOfNulls(SoftReminderProvider.MAX_REMINDERS) }

    fun clear(widgetId: Int) {
        byWidget.remove(widgetId)
    }
}
