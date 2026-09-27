package com.softreminders.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.nextDown

/**
 * The bar's percentage: truncated, never rounded, because rounding once showed
 * 100% while the band was still orange - and it is SPOKEN now as well as drawn,
 * so a wrong value is not something a user can catch for themselves.
 *
 * The cases below are the ones where truncation, rounding, and the fact that the
 * arithmetic is done in Float rather than Double all disagree with each other.
 */
class CycleBarTest {

    @Test
    fun barPercentLabel_truncatesRatherThanRounds() {
        assertEquals("99%", barPercentLabel(0.999f))   // would round to 100
        assertEquals("69%", barPercentLabel(0.6999f))  // would round to 70
        assertEquals("65%", barPercentLabel(0.65f))
    }

    @Test
    fun barPercentLabel_reachesOneHundredOnlyAtExactlyOne() {
        // nextDown() is the largest Float below 1: the reminder is still orange
        // there, so 100% must not appear. This is the invariant the whole
        // truncation rule exists for.
        assertEquals("99%", barPercentLabel(1f.nextDown()))
        assertEquals("99%", barPercentLabel(0.9999f))
        assertEquals("100%", barPercentLabel(1f))
    }

    @Test
    fun barPercentLabel_printsWholePercentsAsThemselves() {
        // The values the steppers produce and a drag lands on. 0.95f is
        // 0.94999998 and 0.29f is 0.28999999, so a Double-precision multiply
        // prints "94%" and "28%" here: a bar contradicting the button that had
        // just moved it to 95. In Float the product rounds onto the whole percent.
        assertEquals("95%", barPercentLabel(0.95f))
        assertEquals("29%", barPercentLabel(0.29f))
        assertEquals("30%", barPercentLabel(0.30f))
        assertEquals("70%", barPercentLabel(0.70f))
    }

    @Test
    fun barPercentLabel_readsAHairUnderAWholePercentAsThatPercent() {
        // 0.70f - 0.01f is 0.68999994f, i.e. 68.999994%: it reads as 69, for the
        // same Float-rounding reason. Pinned so that a future change to Double
        // arithmetic - which would read 68 - is a visible, deliberate choice
        // rather than a silent drift in what the bar says.
        assertEquals("69%", barPercentLabel(0.70f - 0.01f))
    }
}
