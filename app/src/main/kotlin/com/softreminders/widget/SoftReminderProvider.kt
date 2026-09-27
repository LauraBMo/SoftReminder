package com.softreminders.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.softreminders.MainActivity
import com.softreminders.R
import com.softreminders.data.Reminder
import com.softreminders.data.ReminderStore
import com.softreminders.domain.Band
import com.softreminders.domain.bandFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Classic RemoteViews widget (replaces the Glance widget, which routed every
 * repaint through a throttled CoroutineWorker + full recomposition + whole-tree
 * IPC — 1–3s on OxygenOS). Every repaint here is a partiallyUpdateAppWidget of
 * one/few tiles' color filter, so a tap paints in well under 100ms.
 *
 * Adaptive shape without losing that: the layout is ONE fixed [SLOTS]-slot
 * scaffold ([SROWS] rows × [SCOLS] cols). From the widget's size we pick how many
 * COLUMNS to fill and hide the rest, so the same scaffold renders a single
 * column (up to [SROWS]), a single row (up to [SCOLS]), or a square grid (up to
 * [SCOLS]×[SCOLS]) — while tile ids stay fixed so partial-recolor still works.
 *
 * Two repaint classes:
 *  [A] reset (tap): PendingIntent broadcast → recolor ONE tile to its new band
 *      synchronously (green for a fresh start; a steady-cycle reset can land
 *      later in the cycle), then persist + re-arm the tick async.
 *  [B] boundary tick: inexact alarm → diff each tile's band vs [BandCache] →
 *      one batched partial update for only the changed tiles.
 */
class SoftReminderProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, widgetIds: IntArray) {
        val now = System.currentTimeMillis()
        // Placement bookkeeping BEFORE painting: onUpdate is also the 30-minute net,
        // every re-arm, and a resize, so it is only by comparing ids that an
        // addition can be told from a refresh. The AUTHORITATIVE list is passed, not
        // `widgetIds`, because the system delivers subsets — see [WidgetAsk].
        WidgetAsk.noteWidgets(context, allWidgetIds(context))
        val reminders = ReminderStore.get(context).activeSnapshot()
        widgetIds.forEach { pushFull(context, mgr, it, reminders, now) }
        Ticker.scheduleNextBoundary(context, now)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        mgr: AppWidgetManager,
        widgetId: Int,
        newOptions: Bundle,
    ) {
        // Resize → re-pick columns and re-lay the grid.
        pushFull(context, mgr, widgetId, ReminderStore.get(context).activeSnapshot(), System.currentTimeMillis())
    }

    override fun onDeleted(context: Context, widgetIds: IntArray) {
        widgetIds.forEach { BandCache.clear(it) }
        // Reconcile the placement set AFTER the removal, because widget ids are
        // recycled: a stale id left in the set would make a later widget that
        // reuses it look like one we had already seen, and swallow its ask.
        WidgetAsk.noteWidgets(context, allWidgetIds(context))
        if (allWidgetIds(context).isEmpty()) Ticker.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent) // dispatches onUpdate / onDeleted
        when (intent.action) {
            ACTION_RESET -> handleReset(context, intent)
            Ticker.ACTION_TICK -> handleTick(context)
            // A manual clock/timezone change leaves the pending alarm pointing at
            // the wrong instant, so re-arm from scratch alongside reboot/reinstall.
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            // The exact-alarm grant changed. Documented as sent when the user
            // GRANTS it, and the pending alarm was armed under the old precision,
            // so it needs re-arming at the new one. A revoke sends nothing, and
            // does not need to: Ticker re-reads the grant on every arm and falls
            // back on its own. This path matters because the grant is usually
            // given from system settings, with the app not running.
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            -> handleReArm(context)
        }
    }

    /** [A] the instant path. Recolor synchronously, then persist + re-arm async. */
    private fun handleReset(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || reminderId < 0) return

        val now = System.currentTimeMillis()
        val store = ReminderStore.get(context)
        val reminders = store.activeSnapshot()
        val index = reminders.indexOfFirst { it.id == reminderId }
        if (index < 0) return // reminder no longer exists
        // Total reminders are uncapped; MAX_REMINDERS is only the widget's visible
        // cap. A tap can resolve past it if the list shifted since paint (e.g. a
        // paused reminder reactivated ahead of this one) — guard as handleTick does,
        // or BandCache[index] (and FILL_IDS via recolor) would overflow.
        if (index >= MAX_REMINDERS) return
        val mgr = AppWidgetManager.getInstance(context)

        store.resetInPlace(reminderId, now)                                 // in-memory only
        // The new band is USUALLY green, but a steady-cycle reminder's reset
        // advances the anchor by whole cycles, so a reset BEFORE its slot leaves
        // the anchor in the future and the tile goes Band.WAITING - the same green
        // with the wait check on it - until the grid boundary. A very late reset
        // can land already inside the orange zone. So compute it, don't assume.
        // The `?:` covers only the reminder being deleted between the lookup above
        // and here. Nothing is waiting in that case, so green is the neutral
        // default; WAITING would put the wait check on a reminder that is gone.
        val band = store.activeSnapshot().firstOrNull { it.id == reminderId }
            ?.let { bandFor(it, now) } ?: Band.GREEN
        BandCache.of(widgetId)[index] = band
        recolor(context, widgetId, columnsOf(mgr, widgetId), listOf(index to band)) // INSTANT

        val pending = goAsync()
        ioScope.launch {
            try {
                store.persist()
                Ticker.scheduleNextBoundary(context, now)
            } finally {
                pending.finish()
            }
        }
    }

    /** [B] diff bands, batch a single partial update for changed tiles, reschedule. */
    private fun handleTick(context: Context) {
        val pending = goAsync()
        ioScope.launch {
            try {
                val now = System.currentTimeMillis()
                val mgr = AppWidgetManager.getInstance(context)
                val reminders = ReminderStore.get(context).activeSnapshot()
                allWidgetIds(context).forEach { widgetId ->
                    val cache = BandCache.of(widgetId)
                    if (cache.all { it == null }) {
                        // COLD CACHE. [BandCache] lives only in process memory, and
                        // Android reclaims this process routinely — certainly across
                        // the multi-day cycles this app is for. An empty cache does
                        // not mean "no tiles are visible", it means "we no longer
                        // know what the launcher is showing", and the diff below
                        // would then skip every tile and paint nothing at all. That
                        // is what froze tiles green for days: the alarm fired on
                        // time, and the handler deliberately did nothing.
                        // Repaint in full instead — it also re-seeds the cache, so
                        // subsequent ticks are cheap partial updates again.
                        // (Not a partial update with a geometry-based visibility
                        // test: partiallyUpdateAppWidget is only honored once a full
                        // update has been delivered for this widget id, and we can't
                        // prove one has been since the launcher last rebound.)
                        pushFull(context, mgr, widgetId, reminders, now)
                    } else {
                        val changes = ArrayList<Pair<Int, Band>>()
                        reminders.forEachIndexed { i, r ->
                            if (i < MAX_REMINDERS && cache[i] != null) { // only visible tiles
                                val b = bandFor(r, now)
                                if (cache[i] != b) {
                                    cache[i] = b
                                    changes += i to b
                                }
                            }
                        }
                        recolor(context, widgetId, columnsOf(mgr, widgetId), changes)
                    }
                }
                Ticker.scheduleNextBoundary(context, now)
            } finally {
                pending.finish()
            }
        }
    }

    /** Reboot / app-update / clock change: repaint everything, re-arm the lost alarm. */
    private fun handleReArm(context: Context) {
        val pending = goAsync()
        ioScope.launch {
            try {
                val now = System.currentTimeMillis()
                val mgr = AppWidgetManager.getInstance(context)
                val reminders = ReminderStore.get(context).activeSnapshot()
                allWidgetIds(context).forEach { pushFull(context, mgr, it, reminders, now) }
                Ticker.scheduleNextBoundary(context, now)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        // Physical scaffold in res/layout/widget_softreminder.xml.
        private const val SCOLS = 4
        private const val SROWS = 6
        private const val SLOTS = SCOLS * SROWS // 24
        /** Max reminders shown at once (the 4×4 square is the largest shape). */
        const val MAX_REMINDERS = 16
        private const val TILE_DP = 58
        private const val DEFAULT_COLS = 2
        private const val DEFAULT_ROWS = 2

        const val ACTION_RESET = "com.softreminders.action.RESET"
        private const val EXTRA_WIDGET_ID = "widget_id"
        private const val EXTRA_REMINDER_ID = "reminder_id"

        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val CONTAINER_IDS = intArrayOf(
            R.id.tile_container_0, R.id.tile_container_1, R.id.tile_container_2, R.id.tile_container_3,
            R.id.tile_container_4, R.id.tile_container_5, R.id.tile_container_6, R.id.tile_container_7,
            R.id.tile_container_8, R.id.tile_container_9, R.id.tile_container_10, R.id.tile_container_11,
            R.id.tile_container_12, R.id.tile_container_13, R.id.tile_container_14, R.id.tile_container_15,
            R.id.tile_container_16, R.id.tile_container_17, R.id.tile_container_18, R.id.tile_container_19,
            R.id.tile_container_20, R.id.tile_container_21, R.id.tile_container_22, R.id.tile_container_23,
        )
        private val FILL_IDS = intArrayOf(
            R.id.tile_fill_0, R.id.tile_fill_1, R.id.tile_fill_2, R.id.tile_fill_3,
            R.id.tile_fill_4, R.id.tile_fill_5, R.id.tile_fill_6, R.id.tile_fill_7,
            R.id.tile_fill_8, R.id.tile_fill_9, R.id.tile_fill_10, R.id.tile_fill_11,
            R.id.tile_fill_12, R.id.tile_fill_13, R.id.tile_fill_14, R.id.tile_fill_15,
            R.id.tile_fill_16, R.id.tile_fill_17, R.id.tile_fill_18, R.id.tile_fill_19,
            R.id.tile_fill_20, R.id.tile_fill_21, R.id.tile_fill_22, R.id.tile_fill_23,
        )
        // The wait check, painted between the fill and the title (layout order),
        // in the same paint order here. Its visibility is the ONLY thing that
        // makes Band.WAITING different from Band.GREEN on a tile — the fill colour
        // is identical — so every paint path below must set it, and [recolor] has
        // to do it on a partial update too or a check would outlive its wait.
        private val MARK_IDS = intArrayOf(
            R.id.tile_mark_0, R.id.tile_mark_1, R.id.tile_mark_2, R.id.tile_mark_3,
            R.id.tile_mark_4, R.id.tile_mark_5, R.id.tile_mark_6, R.id.tile_mark_7,
            R.id.tile_mark_8, R.id.tile_mark_9, R.id.tile_mark_10, R.id.tile_mark_11,
            R.id.tile_mark_12, R.id.tile_mark_13, R.id.tile_mark_14, R.id.tile_mark_15,
            R.id.tile_mark_16, R.id.tile_mark_17, R.id.tile_mark_18, R.id.tile_mark_19,
            R.id.tile_mark_20, R.id.tile_mark_21, R.id.tile_mark_22, R.id.tile_mark_23,
        )
        private val TEXT_IDS = intArrayOf(
            R.id.tile_text_0, R.id.tile_text_1, R.id.tile_text_2, R.id.tile_text_3,
            R.id.tile_text_4, R.id.tile_text_5, R.id.tile_text_6, R.id.tile_text_7,
            R.id.tile_text_8, R.id.tile_text_9, R.id.tile_text_10, R.id.tile_text_11,
            R.id.tile_text_12, R.id.tile_text_13, R.id.tile_text_14, R.id.tile_text_15,
            R.id.tile_text_16, R.id.tile_text_17, R.id.tile_text_18, R.id.tile_text_19,
            R.id.tile_text_20, R.id.tile_text_21, R.id.tile_text_22, R.id.tile_text_23,
        )

        /** App-side mutations (add/update/delete/reset) repaint the widget here. */
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val now = System.currentTimeMillis()
            val reminders = ReminderStore.get(context).activeSnapshot()
            allWidgetIds(context).forEach { pushFull(context, mgr, it, reminders, now) }
        }

        private fun allWidgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, SoftReminderProvider::class.java))

        // ── shape from size ──────────────────────────────────────────────────

        /** Columns to fill, from the widget's min width (never overflows: actual ≥ min). */
        private fun columnsOf(mgr: AppWidgetManager, widgetId: Int): Int {
            val w = mgr.getAppWidgetOptions(widgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            return if (w <= 0) DEFAULT_COLS else (w / TILE_DP).coerceIn(1, SCOLS)
        }

        private fun rowsOf(mgr: AppWidgetManager, widgetId: Int): Int {
            val h = mgr.getAppWidgetOptions(widgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            return if (h <= 0) DEFAULT_ROWS else (h / TILE_DP).coerceIn(1, SROWS)
        }

        /** Physical scaffold slot for the reminder at list [index], given [cols]. */
        private fun slotFor(index: Int, cols: Int): Int = (index / cols) * SCOLS + (index % cols)

        // ── paint ────────────────────────────────────────────────────────────

        /**
         * Full rebuild: choose columns from size, place each reminder in its slot
         * (visibility, text, color, click), hide the rest, seed [BandCache].
         * REQUIRED once before any partial update (else partials are dropped).
         */
        private fun pushFull(
            context: Context,
            mgr: AppWidgetManager,
            widgetId: Int,
            reminders: List<Reminder>,
            now: Long,
        ) {
            val cols = columnsOf(mgr, widgetId)
            val rows = rowsOf(mgr, widgetId)
            val capacity = minOf(cols * rows, MAX_REMINDERS)
            val count = minOf(reminders.size, capacity)

            val rv = RemoteViews(context.packageName, R.layout.widget_softreminder)
            rv.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
            val cache = BandCache.of(widgetId)
            val used = BooleanArray(SLOTS)

            for (i in 0 until count) {
                val slot = slotFor(i, cols)
                val r = reminders[i]
                val band = bandFor(r, now)
                rv.setViewVisibility(CONTAINER_IDS[slot], View.VISIBLE)
                rv.setTextViewText(TEXT_IDS[slot], r.text)
                rv.setInt(FILL_IDS[slot], "setColorFilter", band.colorInt)
                rv.setViewVisibility(MARK_IDS[slot], markVisibility(band))
                rv.setOnClickPendingIntent(CONTAINER_IDS[slot], resetIntent(context, widgetId, r.id))
                used[slot] = true
                cache[i] = band
            }
            for (slot in 0 until SLOTS) {
                if (!used[slot]) rv.setViewVisibility(CONTAINER_IDS[slot], View.GONE)
            }
            for (i in count until MAX_REMINDERS) cache[i] = null
            rv.setViewVisibility(R.id.empty_view, if (count == 0) View.VISIBLE else View.GONE)
            mgr.updateAppWidget(widgetId, rv)
        }

        /**
         * The shared repaint primitive. Recolors changed reminders' slots and sets
         * each one's wait check. Empty → zero IPC.
         *
         * Both halves are needed even on a partial update: WAITING and GREEN paint
         * the same colour, so a diff can fire on a change the colour filter alone
         * would render as a no-op - the grid boundary clearing a check.
         */
        private fun recolor(context: Context, widgetId: Int, cols: Int, changes: List<Pair<Int, Band>>) {
            if (changes.isEmpty()) return
            val rv = RemoteViews(context.packageName, R.layout.widget_softreminder)
            for ((index, band) in changes) {
                val slot = slotFor(index, cols)
                rv.setInt(FILL_IDS[slot], "setColorFilter", band.colorInt)
                rv.setViewVisibility(MARK_IDS[slot], markVisibility(band))
            }
            AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(widgetId, rv)
        }

        /** [Band.showsDoneMark] as a View visibility. One home, so both paint paths agree. */
        private fun markVisibility(band: Band): Int =
            if (band.showsDoneMark) View.VISIBLE else View.GONE

        private fun openAppIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun resetIntent(context: Context, widgetId: Int, reminderId: Long): PendingIntent {
            val intent = Intent(context, SoftReminderProvider::class.java).apply {
                action = ACTION_RESET
                data = Uri.parse("softreminder://reset/$widgetId/$reminderId")
                putExtra(EXTRA_WIDGET_ID, widgetId)
                putExtra(EXTRA_REMINDER_ID, reminderId)
            }
            val req = (widgetId * 31 + reminderId.toInt()).and(0x7FFFFFFF) // positive request code
            return PendingIntent.getBroadcast(
                context, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
