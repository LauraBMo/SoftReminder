package com.softreminders.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The dark theme's two load-bearing claims, both checkable without Android.
 *
 * THE FIRST is that the reminders are untouched. Her instruction was "leave the
 * widget and reminders as they are now", and the mechanism chosen for it was to
 * keep [Ink], [Paper] and the band tokens immutable and put the dark values in a
 * SEPARATE set that only page chrome reads. That makes it enforceable, and these
 * tests enforce it: the row, the widget and the widget's layout are read as text
 * and asserted to reference none of the dark palette. A later session that reaches
 * for a dark colour while styling a row fails here rather than on her phone.
 *
 * THE SECOND is that the numbers the palette was chosen on still hold. The dark
 * values were picked against measured WCAG contrast - a rendered ladder of pages
 * and a sweep for the destructive red - and those ratios are recomputed from the
 * tokens here. Retuning a value without re-measuring is what these catch.
 *
 * Resource and source files are read as text, pure JVM, like the rest of this
 * suite; cwd is the module directory.
 */
class DarkThemeTest {

    private val colorKt = File("src/main/kotlin/com/softreminders/ui/theme/Color.kt")
    private val colorsXml = File("src/main/res/values/colors.xml")
    private val nightTheme = File("src/main/res/values-night/themes.xml")

    private fun text(f: File): String {
        assertTrue("missing ${f.path} - this test expects the module dir as cwd", f.isFile)
        return f.readText()
    }

    /** The tokens, read LIVE out of Color.kt, including the `val DarkText = Paper` form. */
    private fun tokens(): Map<String, String> {
        val src = text(colorKt)
        val literal = Regex("""val\s+(\w+)\s*=\s*Color\(0x([0-9A-Fa-f]{8})\)""")
            .findAll(src)
            .associate { it.groupValues[1] to it.groupValues[2].substring(2).uppercase() }
        val aliases = Regex("""val\s+(\w+)\s*=\s*([A-Z]\w*)\s*$""", RegexOption.MULTILINE)
            .findAll(src)
            .mapNotNull { m -> literal[m.groupValues[2]]?.let { m.groupValues[1] to it } }
            .toMap()
        return literal + aliases
    }

    private fun token(name: String): String {
        val t = tokens()[name]
        assertNotNull("no token $name in Color.kt", t)
        return t!!
    }

    // ---- WCAG relative luminance, from the hex, exactly as the probe computed it.
    private fun channel(hex: String, i: Int): Double {
        val v = hex.substring(i, i + 2).toInt(16) / 255.0
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(hex: String): Double =
        0.2126 * channel(hex, 0) + 0.7152 * channel(hex, 2) + 0.0722 * channel(hex, 4)

    private fun contrast(a: String, b: String): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    // ------------------------------------------------------- the reminders freeze

    /**
     * The files that draw a reminder and must not know that a dark theme exists at
     * all: the provider paints the tiles, BandCache diffs them, Band defines the band
     * colours, and the layout is the tile scaffold.
     *
     * ⚠ SoftBar.kt was IN this list until 2026-09-26, when she asked for the row's
     * round Reset button to have "also dark background". That one control now reads
     * the theme, so the blunt check moved off the whole file and onto the function -
     * see [theRowStaysFrozenExceptItsResetDisc], which is the narrower and more
     * honest version. CycleBar is not in the list either, for the same reason: its
     * percent LABEL follows the page, and its cursor is pinned separately below.
     */
    private val frozenFiles = listOf(
        "src/main/kotlin/com/softreminders/widget/SoftReminderProvider.kt",
        "src/main/kotlin/com/softreminders/widget/BandCache.kt",
        "src/main/kotlin/com/softreminders/domain/Band.kt",
        "src/main/res/layout/widget_softreminder.xml",
    )

    private val darkNames = listOf(
        "SoftTheme", "DarkPage", "DarkField", "DarkText", "DarkSoft", "DarkFrame", "DarkBrick",
        "DarkControl", "DarkRowControl",
    )

    @Test
    fun theReminderSurfaces_referenceNothingFromTheDarkPalette() {
        for (path in frozenFiles) {
            val src = text(File(path))
            for (name in darkNames) {
                assertFalse(
                    "$path mentions $name. A reminder must not be able to see the dark " +
                        "theme - that is what makes 'leave the widget and reminders as they " +
                        "are' a property of the code rather than a rule to remember.",
                    src.contains(name),
                )
            }
        }
    }

    /**
     * ⚠ WHAT IS FROZEN ABOUT A ROW, as of 2026-09-26, and it is now ONE thing: the BAND
     * COLOUR. This test used to assert that everything except the reset disc was frozen,
     * and that stopped being true when she asked for the theme to be made coherent -
     * "black strings should be same as background... there are too many different
     * elements". Every mark a row makes now follows the theme, so the honest claim is
     * the narrower one, and the point of writing it down is that a narrowed guarantee
     * nobody recorded is a guarantee that quietly disappears.
     *
     * What survives is the part that matters for the widget: the row's fill is still the
     * band token, untouched by the theme, so a reminder is the same colour in the app and
     * on the home screen.
     */
    @Test
    fun theRowKeepsItsBandColourAndFollowsTheThemeForEveryMark() {
        val row = text(File("src/main/kotlin/com/softreminders/ui/components/SoftBar.kt"))

        assertTrue(
            "the row's fill is no longer the band token - the app and the widget can now drift",
            row.contains(".background(bg)") && row.contains("val bg = if (isPaused) Standby else band.color"),
        )
        assertTrue("the row's marks no longer follow the theme", row.contains("SoftTheme.colors.rowMark"))
        assertTrue("the reset disc no longer follows the theme", row.contains("SoftTheme.colors.rowControl"))

        // And nothing may ink a mark with a raw token, or it would sit out the theme and
        // be exactly the incoherence she asked to have removed.
        val code = row.split("\n").filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        for (raw in listOf("Ink", "InkSoft", "Paper")) {
            assertFalse(
                "SoftBar inks a mark with the raw $raw token instead of the rowMark role, so " +
                    "that mark will not follow the theme",
                code.any { Regex("\\b$raw\\b").containsMatchIn(it) },
            )
        }
    }

    /**
     * The +/- steppers. Her instruction was "change the - + buttons to ink", and Ink
     * itself is 1.05:1 on the dark page - the disc disappears, and because the
     * disabled state dims the DISC, a stepper at a range end would look identical to
     * one that is not. So the fill is its own role (Ink by day, a lifted dark at
     * night) and the glyph dims as well when there is no further to go.
     */
    /**
     * ⚠ THE TWO ROUND CONTROLS NOW DIFFER AT NIGHT, and that is deliberate rather than
     * drift. They used to share DarkControl, and this test asserted so.
     *
     * Her coherence pass of 2026-09-26 broke that on purpose: the row's reset disc takes
     * the PAGE's colour, so that a row carries one dark and no ring; while the +/- steppers
     * still need lifting OFF the page to be seen at all, which is the very thing she asked
     * for when she said "change the - + buttons to ink" and the disc vanished at 1.05:1.
     * So the rule is not "one dark for every control" - it is "every control matches the
     * surface it sits on", and those two surfaces are different.
     */
    @Test
    fun theTwoRoundControlsAnswerToTheirOwnSurfaces() {
        val theme = text(File("src/main/kotlin/com/softreminders/ui/theme/Theme.kt"))
        val dark = theme.substringAfter("private val DarkSoftColors").substringBefore("\n)")
        assertTrue(
            "the steppers' disc no longer sits above the page, so it will vanish into it",
            dark.contains("control = DarkControl"),
        )
        assertTrue(
            "the row's reset disc is no longer the LIFTED page colour - see [DarkRowControl]",
            dark.contains("rowControl = DarkRowControl"),
        )
        assertTrue("the row's marks no longer take the page colour", dark.contains("rowMark = DarkPage"))
        val light = theme.substringAfter("private val LightSoftColors").substringBefore("\n)")
        assertTrue("the row's control stopped being Paper by day, so LIGHT MODE MOVED", light.contains("rowControl = Paper"))
        assertTrue("the row's marks stopped being Ink by day, so LIGHT MODE MOVED", light.contains("rowMark = Ink"))
    }

    @Test
    fun theSteppersStayDarkAndKeepTheirDisabledStateReadable() {
        val steppers = text(File("src/main/kotlin/com/softreminders/ui/components/PercentStepper.kt"))
        assertTrue("the disc no longer takes the control role", steppers.contains("SoftTheme.colors.control"))
        assertTrue("the disc no longer dims at a range end", steppers.contains("alpha = 0.3f"))
        assertTrue(
            "the glyph no longer dims at a range end, so 'disabled' would be invisible",
            steppers.contains("if (enabled) Paper else Paper.copy(alpha = 0.45f)"),
        )
        assertTrue(
            "the disc is under 1.25:1 against the dark page - it has been swallowed",
            contrast(token("DarkControl"), token("DarkPage")) > 1.25,
        )
    }

    /**
     * The caret. Compose's BasicTextField defaults cursorBrush to BLACK, which is
     * invisible on a dark field - her phone report of 2026-09-26 ("cursors is black
     * in title and cycle length"). The invariant is per-field rather than global: if a
     * third field is ever added without this line, it fails here.
     */
    @Test
    fun everyTextFieldGivesItsCaretTheTextColour() {
        val screen = text(File("src/main/kotlin/com/softreminders/ui/screens/AddEditScreen.kt"))
        val fields = Regex("BasicTextField\\(").findAll(screen).count()
        val carets = Regex("cursorBrush = SolidColor\\(SoftTheme\\.colors\\.text\\)")
            .findAll(screen).count()
        assertTrue("no text fields found - has the screen been rewritten?", fields > 0)
        assertEquals(
            "a text field has no cursorBrush, so its caret is Compose's default BLACK and " +
                "will be invisible on a dark field",
            fields,
            carets,
        )
    }

    /**
     * Her call on 2026-09-26, and against this side's suggestion: the cursor disc,
     * its ring, the tick and the fade past the cursor stay exactly as shipped in
     * both themes. Only the bar's percent label follows the page.
     */
    @Test
    fun theBarCursorIsFrozenWhileItsLabelFollowsTheTheme() {
        val bar = text(File("src/main/kotlin/com/softreminders/ui/components/CycleBar.kt"))
        assertTrue("the cursor disc is no longer Paper", bar.contains("drawCircle(Paper, radius = r"))
        assertTrue("the cursor ring is no longer Ink", bar.contains("drawCircle(Ink, radius = r - 1.dp"))
        assertTrue("the fade past the cursor is no longer Paper", bar.contains("Paper.copy(alpha = 0.6f)"))
        assertTrue("the percent label no longer follows the theme", bar.contains("SoftTheme.colors.soft"))
    }

    // ------------------------------------------------------- the chosen numbers

    /**
     * The light theme must be UNCHANGED by any of this, and that is a claim worth
     * pinning rather than reasoning about: every page-level site moved from a raw
     * token to a role, so the two are only equal if the light roles still resolve to
     * exactly the tokens they replaced. This is the evidence for "light mode is
     * unchanged", and it fails the moment someone retunes a light role.
     */
    @Test
    fun theLightThemeStillResolvesToTheOriginalTokens() {
        val theme = text(File("src/main/kotlin/com/softreminders/ui/theme/Theme.kt"))
        val light = theme.substringAfter("private val LightSoftColors").substringBefore("\n)")
        for (pair in listOf(
            "page = Paper",
            "field = Color.White",
            "text = Ink",
            "soft = InkSoft",
            "frame = Ink",
            "destructive = Brick",
            "control = Ink",
            "rowControl = Paper",
            "rowMark = Ink",
        )) {
            assertTrue(
                "the light theme's $pair is gone: a page-level site changed appearance in " +
                    "LIGHT mode, which nothing in the dark-theme work was allowed to do",
                light.contains(pair),
            )
        }
    }

    /**
     * Her call, 2026-09-27: the edit screen's chips lost their 1.5dp outlines, so the
     * screen has ONE button language instead of two - the chips standing against the +/-
     * steppers' solid, borderless discs. The selected chip's fill is now the only thing
     * marking it, which is the segmented-control idiom: a chip is a CHOICE, a stepper is an
     * ACTION, and they do not need the same body to be coherent.
     *
     * ⚠ Pinned because "these chips need an outline to look tappable" is precisely the
     * repair a later session will reach for, and it would quietly undo the decision. The
     * tell is exact: a bordered shape with a fully rounded corner is an outlined pill, and
     * this screen must have none. The two fields and the delete block KEEP their 1.5dp
     * frames, so this is scoped to the pill shape rather than to borders in general.
     */
    @Test
    fun theEditScreenHasNoOutlinedPills() {
        val screen = text(File("src/main/kotlin/com/softreminders/ui/screens/AddEditScreen.kt"))
        val offenders = screen.split("\n").withIndex()
            .filter { (_, line) -> line.contains("border(") && line.contains("999") }
            .map { (i, line) -> "${i + 1}: ${line.trim()}" }
        assertTrue(
            "an outlined pill is back on the edit screen: $offenders. The chips are " +
                "deliberately borderless - the selected chip's fill marks it - and adding an " +
                "outline back undoes a decision whose reason is not visible in the code.",
            offenders.isEmpty(),
        )
    }

    @Test
    fun theLightnessMeasureItselfIsRight() {
        assertTrue("L* of white is ${"%.4f".format(lStar("FFFFFF"))}, not 100", kotlin.math.abs(lStar("FFFFFF") - 100.0) < 0.01)
        assertTrue("L* of black is not 0", kotlin.math.abs(lStar("000000")) < 0.001)
        assertTrue("L* is not monotone in grey", lStar("404040") < lStar("808080"))
    }

    @Test
    fun theDarkTextIsThePaperCream() {
        assertEquals(
            "the dark theme's text is the SAME colour as the light theme's page - Ink and " +
                "Paper swap roles rather than being replaced",
            token("Paper"),
            token("DarkText"),
        )
    }

    @Test
    fun theDarkPaletteStillClearsItsContrastFloors() {
        val page = token("DarkPage")
        assertTrue(
            "body text on the dark page is ${"%.2f".format(contrast(token("DarkText"), page))}:1, " +
                "under the 4.5 AA floor",
            contrast(token("DarkText"), page) >= 4.5,
        )
        assertTrue(
            "secondary text on the dark page is under the 4.5 AA floor",
            contrast(token("DarkSoft"), page) >= 4.5,
        )
        assertTrue(
            "the 1.5dp frames are under the 3.0 that guidance asks of a UI boundary",
            contrast(token("DarkFrame"), page) >= 3.0,
        )
        assertTrue(
            "the destructive red is under 2.4:1 and has become unreadable rather than merely " +
                "quiet. The floor MOVED from 3.0 to 2.4 on 2026-09-26, when the page went to " +
                "#453C32 for the band glare: a lighter page forces the deletion red up, and she " +
                "chose to keep it distinct from the Red band instead. See [DarkBrick] in Color.kt " +
                "for the trade - it is deliberate, not drift.",
            contrast(token("DarkBrick"), page) >= 2.4,
        )
    }

    /** CIE L*, from the hex. The same sRGB-to-linear step as [luminance], then the
     *  Lab lightness. Self-checked below before it is trusted to measure anything. */
    private fun lStar(hex: String): Double {
        fun f(t: Double) =
            if (t > (6.0 / 29).pow(3)) Math.cbrt(t) else t / (3 * (6.0 / 29).pow(2)) + 4.0 / 29
        val y = 0.2126729 * channel(hex, 0) + 0.7151522 * channel(hex, 2) + 0.0721750 * channel(hex, 4)
        return 116 * f(y) - 16
    }

    /**
     * ⚠ THE GUARD THAT MATTERS MOST IN THIS FILE, and it is deliberately not a contrast
     * check. DarkBrick and the Red band share a HUE (34.1 against 34.7), so lightness is
     * the only thing keeping them apart - and the page movement of 2026-09-26 pushed
     * DarkBrick up toward the band, because a lighter page needs a lighter red.
     *
     * Measured on that page: the shipped red sits 11.1 L* below the band, and every
     * candidate that reads better on the page closes that gap - the lightest red that
     * clears 3.0:1 is only 5.3 below, and one that clears 4.5 is at 0.9, which is the
     * same colour. So this asserts the gap rather than the contrast, because the gap is
     * what a future session would spend to make the delete label brighter.
     */
    @Test
    fun theDestructiveRedStaysClearOfTheRedBand() {
        val brick = lStar(token("DarkBrick"))
        val band = lStar(token("Red"))
        assertTrue(
            "DarkBrick is only ${"%.1f".format(band - brick)} L* below the Red band. They share " +
                "a hue, so this gap is the only thing keeping 'destructive' and 'overdue' " +
                "apart in dark mode; lightening DarkBrick to read better on the page spends it.",
            band - brick >= 8.0,
        )
    }

    /**
     * ⚠ THE ONE PLACE THE THEME'S PIXELS AND ITS INTENT DIFFER ON PURPOSE, and it needs a
     * guard in BOTH directions.
     *
     * The Reset disc is the page's colour LIFTED, because at the page's exact value it
     * READS darker than the page once it sits inside a bright row - simultaneous contrast,
     * measured off her phone as identical pixels, and corrected at her instruction
     * ("let's correct it, visual effect is what matters").
     *
     * So a gap of zero means a later session found the "mismatch" and fixed it back,
     * undoing the correction; a large gap means the disc stopped being the page's colour
     * at all. Both are failures, and only the size of the lift can tell them apart.
     */
    @Test
    fun theResetDiscIsLiftedFromThePageByTheRightAmount() {
        val gap = lStar(token("DarkRowControl")) - lStar(token("DarkPage"))
        assertTrue(
            "the Reset disc sits ${"%.1f".format(gap)} L* from the page. It is lifted on " +
                "purpose so that it READS as the page inside a bright row. Near zero means the " +
                "correction was undone; too large means it is no longer the page's colour. " +
                "See [DarkRowControl] in Color.kt before changing either value.",
            gap >= 2.5 && gap <= 7.0,
        )
    }

    /**
     * The two reds are different values on purpose, and they are not interchangeable:
     * Red is a BAND meaning "overdue", Brick is text saying a thing is destructive.
     * A dark theme that reused one of them for the other would put the app back to
     * one red doing two jobs, which is what naming Brick ended.
     */
    @Test
    fun theDestructiveRedIsItsOwnValueInEachTheme() {
        assertFalse(
            "DarkBrick is the same value as Red, the BAND - they must never be one colour",
            token("DarkBrick") == token("Red"),
        )
        assertTrue(
            "the light theme's Brick is unchanged: it still measures 5.80:1 on the light page",
            contrast(token("Brick"), token("Paper")) > 5.5,
        )
    }

    // ---------------------------------------------------- the launch window

    @Test
    fun theNightThemeExistsAndPaintsTheLaunchWindow() {
        val night = text(nightTheme)
        assertTrue("the night theme is not a dark parent", night.contains("android:Theme.Material.NoActionBar"))
        assertTrue("the night theme does not set a window background", night.contains("@color/page_dark"))
        assertTrue(
            "the status bar icons would be dark on a dark launch window",
            night.contains("windowLightStatusBar\">false"),
        )
    }

    @Test
    fun theLaunchWindowColoursMirrorTheKotlinTokens() {
        val xml = text(colorsXml)
        val declared = Regex("""<color name="(\w+)">#([0-9A-Fa-f]{6})</color>""")
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2].uppercase() }
        assertEquals(
            "colors.xml's page no longer matches Paper in Color.kt - the launch window " +
                "would flash the wrong colour",
            token("Paper"),
            declared["page"],
        )
        assertEquals(
            "colors.xml's page_dark no longer matches DarkPage in Color.kt",
            token("DarkPage"),
            declared["page_dark"],
        )
    }
}
