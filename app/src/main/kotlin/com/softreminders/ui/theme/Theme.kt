package com.softreminders.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The PAGE-LEVEL colours, one set per appearance.
 *
 * This exists so that "leave the widget and the reminders as they are" is enforced
 * rather than intended. The rows, the widget tiles, the CycleBar's cursor and the
 * two round buttons never read this: they draw from [Ink], [Paper] and the band
 * tokens, which do not change between themes. So a dark-theme mistake cannot reach
 * a reminder - there is no dark value for it to reach.
 *
 * Anything NOT covered here is, by definition, frozen. If a later session finds
 * itself wanting `colors.somethingNew` for a row, that is the moment to stop and
 * read Color.kt's header rather than to add the field.
 *
 * [destructive] is the delete label. It is a role rather than a use of [Brick]
 * because the two themes need different VALUES of it (see [DarkBrick]) while both
 * need it to mean the same thing.
 */
@Immutable
data class SoftColors(
    /** The screen behind everything. */
    val page: Color,
    /** The input fields' fill, which reads brighter than the page by design. */
    val field: Color,
    /** Primary text ON the page. Not the row's text - that is [Ink], always. */
    val text: Color,
    /** Secondary text on the page: labels, the header's subtitle, dialog bodies. */
    val soft: Color,
    /** The 1.5dp frames on fields, chips and the delete block. */
    val frame: Color,
    /** Text saying a thing is destructive, and nothing else. */
    val destructive: Color,
    /**
     * The fill of a small round control lying on the PAGE - today, the +/- steppers.
     * Ink by day; a lifted dark at night, because Ink itself vanishes against
     * [DarkPage]. See [DarkControl].
     */
    val control: Color,
    /**
     * The colour of every mark a REMINDER ROW makes on its own band: the 1.5dp outline,
     * the title, the subtitle, the two pills, the grip and the reset disc's ring. Ink by
     * day; the page's own dark at night.
     *
     * ⚠ Her call of 2026-09-26, and it is what makes the dark theme coherent rather than
     * merely dark: before it, a single row carried FOUR unrelated tones - a cold near
     * black on the outline and the text, #595045 on the disc, #8F8981 on its ring, and
     * cream on its glyph. "black strings should be same as background... there are too
     * many different elements." Now there is one.
     *
     * ⚠ AND IT IS A NET LEGIBILITY GAIN, which is worth knowing because it looks like a
     * sacrifice. The row's 13sp subtitle was InkSoft, and on a red row that measured
     * 2.49:1. This takes it to 3.60:1, and improves it on every other band too. Only the
     * 24sp title comes down (4.95 to 3.60 on red), and large text has a 3.0 floor.
     *
     * ⚠ The ring is this colour too, which is how the ring disappears at night while
     * light mode keeps it: the same role, two values, one of which matches the disc.
     */
    val rowMark: Color,
    /**
     * The fill of a small round control lying ON A REMINDER - today, the row's Reset
     * button. A separate role from [control] because what is BEHIND them differs and
     * so their light values must: a disc on the page sits on a near-black, so it has
     * to be Ink to be seen, while a disc on a row sits on a bright band, so Paper is
     * the one that stands out. Her call, 2026-09-26, after the first dark build - a
     * page-coloured disc there read as a hole punched in the row.
     *
     * At night the two agree on [DarkControl], so the distinction costs nothing in the
     * dark theme; it exists to keep light mode exactly what it was.
     */
    val rowControl: Color,
)

private val LightSoftColors = SoftColors(
    page = Paper,
    // The one literal whiteness in the palette, and deliberate: a field reads
    // brighter than the page. In dark it becomes [DarkField], brighter than
    // [DarkPage] by the same relation rather than by the same amount.
    field = Color.White,
    text = Ink,
    soft = InkSoft,
    frame = Ink,
    destructive = Brick,
    // Ink, so the light theme is unchanged to the byte - the steppers are exactly
    // what they were before a dark theme existed.
    control = Ink,
    // Paper, for the same reason: the row's Reset disc is a cream circle by day, and
    // has been since long before there was a dark theme.
    rowControl = Paper,
    rowMark = Ink,
)

private val DarkSoftColors = SoftColors(
    page = DarkPage,
    field = DarkField,
    text = DarkText,
    soft = DarkSoft,
    frame = DarkFrame,
    destructive = DarkBrick,
    control = DarkControl,
    // ⚠ DarkRowControl, NOT DarkPage: the disc is the page's colour LIFTED, because at the
    // page's exact value it reads darker than the page once it sits inside a bright row.
    // See [DarkRowControl] - the correction is deliberate and measured. The steppers'
    // `control` is a separate role and stays where it is.
    rowControl = DarkRowControl,
    rowMark = DarkPage,
)

/**
 * Read the current page-level colours: `SoftTheme.colors.page`.
 *
 * Deliberately a getter rather than a parameter threaded through eight composables,
 * and deliberately NOT a Material theme extension: this app's colours are its own
 * tokens, and only four call sites ever read `MaterialTheme.colorScheme`.
 */
object SoftTheme {
    val colors: SoftColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSoftColors.current
}

private val LocalSoftColors = staticCompositionLocalOf { LightSoftColors }

private val LightColorScheme = lightColorScheme(
    primary = Ink,
    onPrimary = Paper,
    primaryContainer = PaperDeep,
    onPrimaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = PaperDeep,
    onSurfaceVariant = InkSoft,
    outline = InkSoft,
    // Pointed at the token rather than left to Material's default. This scheme never
    // set `error` until 2026-09-26, so every `colorScheme.error` in the app was
    // silently arriving through the fallback - a colour in the app that nothing
    // named. It is the same red on screen, now written down as [Brick] so it can be
    // reviewed, and set here so the slot and the token cannot disagree.
    // ⚠ [Red] is NOT the answer here: red is a BAND, meaning "overdue". See Color.kt.
    error = Brick,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkText,
    onPrimary = DarkPage,
    primaryContainer = DarkField,
    onPrimaryContainer = DarkText,
    background = DarkPage,
    onBackground = DarkText,
    surface = DarkPage,
    onSurface = DarkText,
    surfaceVariant = DarkField,
    onSurfaceVariant = DarkSoft,
    outline = DarkSoft,
    // The same rule as the light scheme, with the dark theme's own red. See
    // [DarkBrick] for why it is a different value and not a second Brick.
    error = DarkBrick,
)

/**
 * Two themes now, chosen by the PHONE's dark mode - not by a switch in the app.
 *
 * ⚠ This reverses the "No DayNight, no dark variant" line that stood here as a
 * frozen §1 decision until 2026-09-26. Her call, taken deliberately, and recorded
 * as a reversal rather than allowed to look like drift.
 *
 * Following the system is also what keeps the system bars right: [MainActivity]
 * calls `enableEdgeToEdge()`, which picks the bar-icon tint from the phone's own
 * night setting, so the icons and the app cannot disagree about which theme is on.
 * An in-app override would break exactly that.
 */
@Composable
fun SoftReminderTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalSoftColors provides if (dark) DarkSoftColors else LightSoftColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkColorScheme else LightColorScheme,
            content = content,
        )
    }
}
