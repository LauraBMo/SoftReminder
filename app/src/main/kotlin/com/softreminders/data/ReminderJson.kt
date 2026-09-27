package com.softreminders.data

import com.softreminders.domain.ReminderTimer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure (Context-free) serialization of the reminder list to/from the JSON
 * string stored under [ReminderStore.KEY_REMINDERS]. Kept separate from the
 * store so the round-trip and the migration default are unit-testable on a
 * plain JVM. org.json ships with Android, so production needs no extra dep.
 *
 * Schema, one object per array element:
 *   {"id": Long, "text": String, "duration_min": Int, "start_ts": Long,
 *    "orange_threshold": Double, "paused_elapsed_ms": Long?, "steady_cycle": Boolean?,
 *    "previous_start_ts": Long?}
 * Entries written before "orange_threshold" existed migrate cleanly via
 * optDouble(..., 0.70); "paused_elapsed_ms" is written ONLY when the reminder is
 * paused, so its absence means active and pre-pause entries migrate for free.
 * "steady_cycle" likewise is written only when true — absence means the default
 * kind (reset restarts from now), so older entries migrate for free too.
 * "previous_start_ts" is written only when a reset is undoable, so its absence
 * means "nothing to undo" and every entry written before it existed decodes with
 * no undo on offer, which is correct.
 */
object ReminderJson {

    fun encode(reminders: List<Reminder>): String {
        val arr = JSONArray()
        reminders.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("text", r.text)
                    put("duration_min", r.durationMinutes)
                    put("start_ts", r.startTimestamp)
                    put("orange_threshold", r.orangeThreshold.toDouble())
                    // Absent (not null) when active — see the schema note above.
                    r.pausedElapsedMs?.let { put("paused_elapsed_ms", it) }
                    if (r.steadyCycle) put("steady_cycle", true)
                    // Absent (not null) when there is no undo on offer.
                    r.previousStartTs?.let { put("previous_start_ts", it) }
                },
            )
        }
        return arr.toString()
    }

    /**
     * Tolerant decode: malformed input yields an empty list rather than crashing.
     *
     * Tolerance is PER ELEMENT. It used to wrap the whole loop in one try/catch,
     * which meant a single unreadable entry decoded the list as empty — and since
     * the next save writes the in-memory list straight back, that silently
     * destroyed every other reminder the user had. Low probability, unbounded
     * damage. Now one bad object is skipped and its neighbours survive.
     */
    fun decode(raw: String?): List<Reminder> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<Reminder>(arr.length())
        for (i in 0 until arr.length()) {
            val decoded = try {
                decodeOne(arr.getJSONObject(i))
            } catch (e: Exception) {
                null
            }
            if (decoded != null) out += decoded
        }
        return out
    }

    /** Decodes one array element; throws on a missing/mistyped required key. */
    private fun decodeOne(o: JSONObject): Reminder = Reminder(
        id = o.getLong("id"),
        text = o.getString("text"),
        durationMinutes = o.getInt("duration_min"),
        startTimestamp = o.getLong("start_ts"),
        // Older entries have no threshold → migrate to the default.
        orangeThreshold = o.optDouble(
            "orange_threshold",
            ReminderTimer.DEFAULT_ORANGE_AT.toDouble(),
        ).toFloat(),
        // Key absent ⇒ active. Cannot use optLong's default: 0 is a legitimate
        // paused offset ("paused the instant it was reset").
        pausedElapsedMs = if (o.has("paused_elapsed_ms")) o.getLong("paused_elapsed_ms") else null,
        steadyCycle = o.optBoolean("steady_cycle", false),
        // Key absent ⇒ nothing to undo, which is how every pre-existing entry
        // migrates. Read with has()/getLong rather than optLong's default even
        // though a 0 anchor is nonsense in practice: an entry with start_ts 0 is
        // already tolerated elsewhere (ReminderTimer guards startTimestamp <= 0),
        // and a 0 sentinel here would quietly turn "undo back to 0" into "no undo".
        previousStartTs = if (o.has("previous_start_ts")) o.getLong("previous_start_ts") else null,
    )
}
