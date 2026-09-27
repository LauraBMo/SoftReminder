package com.softreminders.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The row subtitle's duration wording. The rule is "largest unit the duration
 * lands on cleanly, where clean means whole or whole-and-a-half" — chosen so
 * half-steps read naturally without dragging awkward values up into a unit that
 * flatters them less (8 days is far clearer than "1.1 weeks").
 */
class DurationFormatTest {

    @Test
    fun wholeValues_useTheLargestExactUnit() {
        assertEquals("1 min", formatDuration(1))
        assertEquals("15 min", formatDuration(15))
        assertEquals("1 hour", formatDuration(60))
        assertEquals("4 hours", formatDuration(240))
        assertEquals("1 day", formatDuration(1440))
        assertEquals("3 days", formatDuration(4320))
        assertEquals("1 week", formatDuration(10080))
        assertEquals("2 weeks", formatDuration(20160))
    }

    @Test
    fun halfValues_stepUpToTheBiggerUnit() {
        assertEquals("1.5 hours", formatDuration(90))
        assertEquals("2.5 hours", formatDuration(150))
        assertEquals("1.5 days", formatDuration(2160))   // 36 h
        assertEquals("2.5 days", formatDuration(3600))   // 60 h
        assertEquals("1.5 weeks", formatDuration(15120))
    }

    @Test
    fun untidyValues_stayInTheSmallerUnit() {
        // 8 days is 1.142… weeks — the smaller unit is the clearer one.
        assertEquals("8 days", formatDuration(11520))
        assertEquals("100 min", formatDuration(100))
        assertEquals("13 hours", formatDuration(780))
        assertEquals("5 days", formatDuration(7200))
    }

    @Test
    fun halfWeek_keepsItsOwnWording() {
        // Named rather than shown as "3.5 days" or "84 hours".
        assertEquals("½ week", formatDuration(5040))
    }

    // formatDurationSplit — the edit screen's bar labels: largest unit plus the
    // remainder in the next unit down, never a decimal. Takes SECONDS: minute
    // cycles show their sub-minute part as "sec" even though seconds are not
    // offered as a config unit.

    @Test
    fun split_wholeValues_readAsOneUnit() {
        assertEquals("0 min", formatDurationSplit(0))
        assertEquals("45 min", formatDurationSplit(45 * 60L))
        assertEquals("1 h", formatDurationSplit(3_600))
        assertEquals("1 day", formatDurationSplit(86_400))
        assertEquals("3 days", formatDurationSplit(259_200))
        assertEquals("1 wk", formatDurationSplit(604_800))
    }

    @Test
    fun split_untidyValues_carryTheRemainderIntoTheNextUnit() {
        assertEquals("1 h 30 min", formatDurationSplit(90 * 60L))
        assertEquals("2 days 12 h", formatDurationSplit(3600 * 60L))
        assertEquals("23 h 59 min", formatDurationSplit(1439 * 60L))
        assertEquals("2 wk 3 days", formatDurationSplit(24480 * 60L))
        // ½ week has no special name here — the split form is already clean.
        assertEquals("3 days 12 h", formatDurationSplit(5040 * 60L))
    }

    @Test
    fun split_subMinuteValues_readInSeconds() {
        assertEquals("30 sec", formatDurationSplit(30))
        assertEquals("1 min 30 sec", formatDurationSplit(90))
        assertEquals("3 min 30 sec", formatDurationSplit(210))
        assertEquals("4 min 59 sec", formatDurationSplit(299))
        assertEquals("5 min", formatDurationSplit(300))
    }

    @Test
    fun split_remainderRounds_toAWholeCountOfTheSecondUnit() {
        // 1 day 1 min: the stray minute is below half an hour, so it vanishes…
        assertEquals("1 day", formatDurationSplit(1441 * 60L))
        // …and a remainder that rounds all the way up carries into the whole.
        assertEquals("2 days", formatDurationSplit(2879 * 60L)) // 1 day 23 h 59 min
    }
}
