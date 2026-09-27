package com.softreminders.data

import com.softreminders.domain.ReminderTimer
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM verification of the persistence codec (§2): round-trip fidelity, the
 * migration default for entries written before "orange_threshold" existed, the
 * exact JSON key names, and tolerant decoding of junk.
 */
class ReminderJsonTest {

    private val sample = listOf(
        Reminder(id = 1_000L, text = "water", durationMinutes = 60, startTimestamp = 1_000L, orangeThreshold = 0.70f),
        Reminder(id = 2_000L, text = "stretch", durationMinutes = 15, startTimestamp = 1_500L, orangeThreshold = 0.30f),
        Reminder(id = 3_000L, text = "café", durationMinutes = 10080, startTimestamp = 9_999L, orangeThreshold = 0.95f),
    )

    @Test
    fun roundTrip_preservesEveryField_inOrder() {
        val decoded = ReminderJson.decode(ReminderJson.encode(sample))
        assertEquals(sample.size, decoded.size)
        sample.forEachIndexed { i, expected ->
            val actual = decoded[i]
            assertEquals(expected.id, actual.id)
            assertEquals(expected.text, actual.text)
            assertEquals(expected.durationMinutes, actual.durationMinutes)
            assertEquals(expected.startTimestamp, actual.startTimestamp)
            assertEquals(expected.orangeThreshold, actual.orangeThreshold, 1e-6f)
        }
    }

    @Test
    fun encode_usesExactSchemaKeys() {
        val obj = JSONArray(ReminderJson.encode(sample.take(1))).getJSONObject(0)
        assertEquals(1_000L, obj.getLong("id"))
        assertEquals("water", obj.getString("text"))
        assertEquals(60, obj.getInt("duration_min"))
        assertEquals(1_000L, obj.getLong("start_ts"))
        assertEquals(0.70, obj.getDouble("orange_threshold"), 1e-6)
    }

    @Test
    fun decode_missingThreshold_migratesToDefault() {
        // An entry written by an older build, with no "orange_threshold" key.
        val legacy = """[{"id":42,"text":"legacy","duration_min":30,"start_ts":42}]"""
        val decoded = ReminderJson.decode(legacy)
        assertEquals(1, decoded.size)
        assertEquals(ReminderTimer.DEFAULT_ORANGE_AT, decoded[0].orangeThreshold, 1e-6f)
        assertEquals(0.70f, decoded[0].orangeThreshold, 1e-6f)
    }

    @Test
    fun decode_emptyOrJunk_yieldsEmptyList() {
        assertTrue(ReminderJson.decode(null).isEmpty())
        assertTrue(ReminderJson.decode("").isEmpty())
        assertTrue(ReminderJson.decode("   ").isEmpty())
        assertTrue(ReminderJson.decode("not json at all").isEmpty())
        assertTrue(ReminderJson.decode("{}").isEmpty()) // object, not array
    }

    @Test
    fun decode_oneBadEntry_keepsTheGoodNeighbours() {
        // Regression: this used to return an empty list, and because the next save
        // writes the in-memory list back, one unreadable entry wiped everything.
        val mixed = """
            [{"id":1,"text":"keep me","duration_min":30,"start_ts":100},
             {"id":2,"duration_min":30,"start_ts":100},
             {"id":3,"text":"me too","duration_min":"not a number","start_ts":100},
             {"id":4,"text":"and me","duration_min":60,"start_ts":200}]
        """.trimIndent()
        val decoded = ReminderJson.decode(mixed)
        assertEquals(2, decoded.size)
        assertEquals("keep me", decoded[0].text)
        assertEquals("and me", decoded[1].text)
    }

    @Test
    fun roundTrip_preservesPausedOffset_includingZero() {
        val paused = listOf(
            Reminder(id = 1L, text = "standby", durationMinutes = 60, startTimestamp = 5L, pausedElapsedMs = 90_000L),
            // 0 is a legitimate offset ("paused right after a reset") and must
            // survive as 0, not collapse to "active".
            Reminder(id = 2L, text = "fresh standby", durationMinutes = 60, startTimestamp = 5L, pausedElapsedMs = 0L),
        )
        val decoded = ReminderJson.decode(ReminderJson.encode(paused))
        assertEquals(90_000L, decoded[0].pausedElapsedMs)
        assertEquals(0L, decoded[1].pausedElapsedMs)
        assertTrue(decoded[0].isPaused)
        assertTrue(decoded[1].isPaused)
    }

    @Test
    fun encode_activeReminder_omitsPausedKeyEntirely() {
        val obj = JSONArray(ReminderJson.encode(sample.take(1))).getJSONObject(0)
        assertFalse(obj.has("paused_elapsed_ms"))
    }

    @Test
    fun decode_missingPausedKey_migratesToActive() {
        // Every reminder written before v4 looks like this.
        val legacy = """[{"id":42,"text":"legacy","duration_min":30,"start_ts":42}]"""
        val decoded = ReminderJson.decode(legacy)
        assertEquals(1, decoded.size)
        assertNull(decoded[0].pausedElapsedMs)
        assertFalse(decoded[0].isPaused)
    }

    @Test
    fun roundTrip_preservesSteadyCycle() {
        val steady = listOf(
            Reminder(id = 1L, text = "pill", durationMinutes = 480, startTimestamp = 5L, steadyCycle = true),
        )
        assertTrue(ReminderJson.decode(ReminderJson.encode(steady))[0].steadyCycle)
    }

    @Test
    fun encode_defaultKind_omitsSteadyKeyEntirely() {
        val obj = JSONArray(ReminderJson.encode(sample.take(1))).getJSONObject(0)
        assertFalse(obj.has("steady_cycle"))
    }

    @Test
    fun decode_missingSteadyKey_migratesToDefaultKind() {
        // Every reminder written before steady cycles existed looks like this.
        val legacy = """[{"id":42,"text":"legacy","duration_min":30,"start_ts":42}]"""
        assertFalse(ReminderJson.decode(legacy)[0].steadyCycle)
    }

    @Test
    fun roundTrip_preservesTheUndoAnchor() {
        val undoable = listOf(
            Reminder(
                id = 1L, text = "pill", durationMinutes = 480,
                startTimestamp = 9_000L, previousStartTs = 1_234L,
            ),
        )
        val decoded = ReminderJson.decode(ReminderJson.encode(undoable))[0]
        assertEquals(1_234L, decoded.previousStartTs)
        assertEquals(9_000L, decoded.startTimestamp)
    }

    @Test
    fun encode_noUndoOnOffer_omitsTheKeyEntirely() {
        val obj = JSONArray(ReminderJson.encode(sample.take(1))).getJSONObject(0)
        assertFalse(obj.has("previous_start_ts"))
    }

    @Test
    fun decode_missingUndoKey_migratesToNothingOnOffer() {
        // Every reminder written before undo existed looks like this, and "no undo
        // on offer" is exactly right for one whose last reset nobody recorded.
        val legacy = """[{"id":42,"text":"legacy","duration_min":30,"start_ts":42}]"""
        assertNull(ReminderJson.decode(legacy)[0].previousStartTs)
    }

    @Test
    fun decode_undoAnchorOfZero_isReadAsAnAnchor() {
        // The reason this field decodes with has()/getLong and not optLong: a 0
        // sentinel would silently turn "undo back to an anchor of 0" into "no undo
        // on offer". ReminderTimer already tolerates a 0 start, so the pair is
        // reachable.
        val zero = """[{"id":42,"text":"legacy","duration_min":30,"start_ts":7,
                       "previous_start_ts":0}]"""
        assertEquals(0L, ReminderJson.decode(zero)[0].previousStartTs)
    }

    @Test
    fun encode_empty_isEmptyJsonArray() {
        assertEquals("[]", ReminderJson.encode(emptyList()))
        assertTrue(ReminderJson.decode("[]").isEmpty())
    }
}
