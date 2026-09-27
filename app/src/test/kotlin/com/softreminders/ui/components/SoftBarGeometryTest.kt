package com.softreminders.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The action pills' geometry: the drawn pill is the small quiet thing it was
 * designed to be, and an invisible target grows around it to the 48dp a touch
 * target wants.
 *
 * These numbers are pinned because the ENTIRE point is a minimum - a later tweak
 * that quietly drops a target under 48dp, or lets a large system font clip the
 * pill, would undo the fix with nothing else failing. The pill was enlarged from
 * 3 x 1 em to 3.8 x 1.3 em on 2026-09-25, and these numbers moved with it: that
 * is the test working, not the test being in the way.
 *
 * Plain Dp arithmetic: no layout, no Android in the loop.
 */
class SoftBarGeometryTest {

    /** 13.sp at the default font scale, which is what the pills are measured in. */
    private val defaultEm = 13.dp

    /** The same line at roughly 1.5x font scale, where the pill outgrows 48dp. */
    private val largeEm = 20.dp

    /** What the user actually SEES between two pills: both targets' slack, plus the spacer. */
    private fun drawnGap(em: Dp): Dp =
        (pillTargetWidth(em) - pillWidth(em)) + pillSpacer(em)

    /**
     * Compares a pinned dp value with a tolerance in the last digits of the Float.
     * NOT slack in the geometry: an em multiplier like 3.8 is not exactly
     * representable in binary, so 13.dp * 3.8f comes out 49.399997 rather than the
     * 49.4f literal. Any real change to the geometry moves these by a whole dp or
     * more, which still fails.
     */
    private fun assertDp(expected: Float, actual: Dp, why: String) =
        assertEquals(why, expected, actual.value, 0.01f)

    @Test
    fun pillTarget_meetsTheGuidanceAtTheDefaultFontScale() {
        // The drawn pill is now 49.4 x 16.9dp, so at the default scale the WIDTH
        // has passed the 48dp floor and the target follows the pill, while the
        // height has not and the floor still governs it.
        assertDp(49.4f, pillTargetWidth(defaultEm), "width follows the enlarged pill")
        assertEquals(48.dp, pillTargetHeight(defaultEm))
    }

    @Test
    fun pillTarget_isNeverSmallerThanThePill() {
        // A large system font grows the pill past 48dp; a fixed target would then
        // clip it, so the target follows instead - in BOTH axes.
        assertDp(76f, pillTargetWidth(largeEm), "20dp em x 3.8")
        assertEquals(48.dp, pillTargetHeight(largeEm))
        for (tenths in 80..300 step 5) {
            val em = (tenths / 10f).dp
            assertTrue("target narrower than the pill at em=$em",
                pillTargetWidth(em) >= pillWidth(em))
            assertTrue("target shorter than the pill at em=$em",
                pillTargetHeight(em) >= pillHeight(em))
        }
    }

    @Test
    fun drawnPill_isTheSizeTheEnlargedDesignChose() {
        // 3.8 x 1.3 em: 49.4 x 16.9dp at the default scale. Pinned because the
        // TARGET cannot catch a change to the drawn size on its own - any pill
        // height under 48/(1.3) leaves the target pinned at the 48dp floor, so
        // without this the pill could silently shrink or grow on the phone with
        // every geometry test still green.
        assertDp(49.4f, pillWidth(defaultEm), "drawn pill width")
        assertDp(16.9f, pillHeight(defaultEm), "drawn pill height")
        assertDp(76f, pillWidth(largeEm), "20dp em x 3.8")
        assertDp(26f, pillHeight(largeEm), "20dp em x 1.3")
    }

    @Test
    fun pillSpacer_keepsTheDrawnPillsApart() {
        // The recorded gap, 6dp, is what the user sees once the pill has reached
        // the 48dp target - which after the enlargement it does AT the default
        // scale, where the target's slack has all been eaten. While the pill is
        // still narrower, the slack itself is the gap and the spacer pays nothing,
        // but only once the slack is at least 6dp: under that, the spacer starts
        // paying so the pills never come closer than asked.
        assertEquals(6.dp, pillSpacer(defaultEm))
        assertEquals(6.dp, drawnGap(defaultEm))
        assertEquals(6.dp, pillSpacer(largeEm))
        assertEquals(6.dp, drawnGap(largeEm))
        for (tenths in 80..300 step 5) {
            val em = (tenths / 10f).dp
            val slack = pillTargetWidth(em) - pillWidth(em)
            assertTrue("spacer went negative at em=$em", pillSpacer(em) >= 0.dp)
            // The whole invariant, and the reason the spacer exists: whatever the
            // scale, the drawn gap is never narrower than the recorded one.
            assertTrue("gap collapsed at em=$em", drawnGap(em) >= DRAWN_PILL_GAP)
            if (slack >= DRAWN_PILL_GAP) {
                assertEquals("spacer should pay nothing while the slack covers it, em=$em",
                    0.dp, pillSpacer(em))
            }
        }
    }

    @Test
    fun pillSpacer_isNeverNegativeAndTheGapNeverCollapses() {
        for (tenths in 80..300 step 5) {
            val em = (tenths / 10f).dp
            assertTrue("spacer went negative at em=$em", pillSpacer(em) >= 0.dp)
            assertTrue("pills touch at em=$em", drawnGap(em) > 0.dp)
        }
    }

    @Test
    fun rowMinHeight_holdsTheTopAirTheTitleLineAndAFullTarget() {
        // 10 + 29 + 48 - 4 = 83dp. Pinned as a SUM of the parts, not as the number
        // 83: the row has to contain its own target, and a target that does not
        // fit has its bottom edge outside the row, where it stops being hittable.
        // That is the one thing this whole change exists to prevent, so a later
        // tweak to the air, the overlap or the target size must fail here.
        assertEquals(83.dp, rowMinHeight())
        assertEquals(29.dp, TITLE_LINE_HEIGHT)
    }

    @Test
    fun theOverlapStaysInsideTheTitleLine() {
        // The overlap exists to close the gap between the title and the pills, so
        // it may only ever eat into the title's line box - and only its lower
        // part, which is descender space. Past the top of the line box the target
        // would start above the row and that slice would be untouchable; past half
        // of it the target would be sitting on the letters rather than under them.
        assertTrue(
            "overlap reaches above the row",
            TARGET_OVERLAP < ROW_TOP_AIR + TITLE_LINE_HEIGHT,
        )
        assertTrue(
            "overlap eats into the letters",
            TARGET_OVERLAP <= TITLE_LINE_HEIGHT / 2,
        )
        assertTrue("overlap is not a de-facto layout change", TARGET_OVERLAP < MIN_TOUCH_TARGET)
    }
}
