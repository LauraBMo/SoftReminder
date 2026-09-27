package com.softreminders.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.softreminders.domain.Band
import com.softreminders.ui.formatDuration
import com.softreminders.ui.formatDurationSplit
import com.softreminders.ui.theme.SoftTheme
import com.softreminders.ui.theme.Standby

/** The percentage line's size — also the em the pause pill is measured in. */
private val SUBTITLE_SIZE = 13.sp

/**
 * Which face a row shows.
 *
 * [Actions] is a STATE OF THE LIST, not a property of a reminder: long-pressing
 * any row switches every row to it at once, so the caller owns it and passes it
 * down. A row in that state keeps its band colour and its title, drops the
 * countdown, and offers only the occasional actions — duplicate, undo, and the
 * grip that reorders.
 */
enum class RowMode { Normal, Actions }

/** 3.8 ems: the drawn pill's length. */
internal const val PILL_EM_WIDTH = 3.8f

/**
 * 1.3 ems: the drawn pill's height. Together with [PILL_EM_WIDTH] this is the
 * pill's whole appearance, and both are in em so the pill tracks the subtitle's
 * font scale rather than drifting away from the line it sits on.
 *
 * Enlarged from 3 x 1 em on 2026-09-25 - her call on the phone ("the pill look too
 * small, let's enlarge them a bit"), chosen from a rendered family of four sizes.
 * Growing the pill is NOT free and the two consequences were measured first:
 *  - it eats the 48dp target's slack, and [pillSpacer] pays that back into the
 *    gap, so the DRAWN gap moves from the 9dp the slack had inflated it to back to
 *    the 6dp [DRAWN_PILL_GAP] always specified. Bigger pills are also closer
 *    together, by design rather than by accident;
 *  - a taller pill lifts the row's bottom air toward its top air for free, because
 *    the dead space inside the target is (target - pill height) / 2. The row's own
 *    minimum does not move, since the pill stays under 48dp tall.
 */
internal const val PILL_EM_HEIGHT = 1.3f

/** How much of the pill's height the icon fills, so it scales with the pill. */
internal const val ICON_OF_PILL_HEIGHT = 0.72f

/** The target's floor. The pill is measured in em, so a large system font can
 *  outgrow this and the target follows rather than clipping it. */
internal val MIN_TOUCH_TARGET = 48.dp

/**
 * The default font scale's em: [SUBTITLE_SIZE] at scale 1.0. Only the row's
 * MINIMUM height uses it, because a minimum is a floor - a larger system font
 * grows the row up from it. Read at runtime the em cannot be used for that.
 */
internal val DEFAULT_EM = 13.dp

/** The gap the DRAWN pills keep, which the touch targets must not eat into. */
internal val DRAWN_PILL_GAP = 6.dp

/**
 * The touch target for an action pill. At least [MIN_TOUCH_TARGET] in both axes,
 * and never smaller than the pill itself: the pill is measured in em, so a large
 * system font makes it grow, and a fixed 48dp target would then clip it.
 */
internal fun pillTargetWidth(em: Dp): Dp = maxOf(MIN_TOUCH_TARGET, pillWidth(em))

internal fun pillTargetHeight(em: Dp): Dp = maxOf(MIN_TOUCH_TARGET, pillHeight(em))

/**
 * The DRAWN pill's size, named rather than left as an inline product, because the
 * two are different facts: this is what the user sees, while
 * [pillTargetWidth] / [pillTargetHeight] are what the finger gets. Conflating them
 * is what the whole 2026-09-25 change was about - and naming them is what lets a
 * test pin the drawn size, which an inline `em * PILL_EM_HEIGHT` could not be.
 */
internal fun pillWidth(em: Dp): Dp = em * PILL_EM_WIDTH

internal fun pillHeight(em: Dp): Dp = em * PILL_EM_HEIGHT

/**
 * The spacer between two pills' targets that keeps the DRAWN pills
 * [DRAWN_PILL_GAP] apart, as far as the targets allow: each target is wider than
 * its pill by 2 x slack, and those slacks meet in the middle, so what is left to
 * pay is the difference. The drawn gap is therefore max(slack, [DRAWN_PILL_GAP]) -
 * never narrower than asked, and wider only while the pill is so small that the
 * 48dp target's own slack already exceeds it. After the 2026-09-25 enlargement the
 * pill reaches the target AT the default font scale, so the slack is 0, this pays
 * the full gap, and the drawn gap is exactly [DRAWN_PILL_GAP].
 */
internal fun pillSpacer(em: Dp): Dp =
    (DRAWN_PILL_GAP - (pillTargetWidth(em) - em * PILL_EM_WIDTH)).coerceAtLeast(0.dp)

/**
 * The title's line box at 24sp. The font's own metric rather than ours, so it is
 * an estimate - it only has to be right enough to size the row's minimum.
 */
internal val TITLE_LINE_HEIGHT = 29.dp

/**
 * The row's vertical balance: air above the title, and how far the pill targets
 * ride up under it.
 *
 * Those two ARE the balance, and at a fixed row height they trade off
 * one-for-one. The reason a trade is needed at all is the target: it is 48dp
 * tall around a 13dp pill, so 17.5dp of invisible target hangs BELOW the drawn
 * pill and nothing can reduce that. The row therefore looks bottom-heavy unless
 * the title is given a share of the space above it, which is [ROW_TOP_AIR], and
 * it still reads as jammed unless the pills close on the title a little, which is
 * [TARGET_OVERLAP]. Measured on the phone: with neither, the title sat at the
 * very top edge while 19dp of air collected under the pills.
 *
 * The overlap costs something, and the cost was measured before it was chosen.
 * The target's top edge sits [TARGET_OVERLAP] above the title's line box, across
 * BOTH pill targets - x = 16..112dp, so the first few characters' lower sliver,
 * in the descender zone rather than the body of the letters. Both outcomes are
 * low-harm: Delete double-confirms, Pause is one tap to undo, and on a PAUSED row
 * the empty pause slot is a plain Spacer, so taps over it still open the editor.
 *
 * Chosen on the phone 2026-09-25 from a rendered family: +10dp pad and +4dp
 * overlap at an 83dp row. She rejected the symmetric +12dp/+6dp as "too
 * symmetric" - a slightly bottom-heavy row reads as deliberate, jammed against
 * the top does not.
 */
internal val ROW_TOP_AIR = 10.dp
internal val TARGET_OVERLAP = 4.dp

/**
 * The row's minimum height, built from the parts it has to hold rather than
 * written as a number: the top air, one title line and one full target, less the
 * part of the target that rides up under the title. Written as a sum so a later
 * tweak to any of the three cannot quietly leave the row too short to contain its
 * own target - the target has to fit entirely, or its bottom edge stops being
 * hittable, which is the one thing this whole change exists to prevent.
 */
internal fun rowMinHeight(titleLineHeight: Dp = TITLE_LINE_HEIGHT): Dp =
    ROW_TOP_AIR + titleLineHeight + pillTargetHeight(DEFAULT_EM) - TARGET_OVERLAP

/**
 * One reminder row: a full-width background tinted by the reminder's own [Band].
 *
 * The band is PASSED IN, computed by the caller from `bandFor(reminder, now)` —
 * the same function, and so the same value, the widget tile paints. The row used
 * to compute its own colour from the clamped fraction, through a second function
 * that has since been deleted; that is why a steady-cycle reminder waiting out
 * its grid slot could only ever come out green here. A single tap on the bar
 * opens the edit screen; the circular Reset button restarts the countdown.
 *
 * A PAUSED row is grey and outside the cycle entirely: its percentage is frozen
 * where standby began, its tile is gone from the widget, and Reset is replaced by
 * a single reactivate button — resetting something that isn't running is a
 * confusing offer, so it is simply not made.
 *
 * Button placement is deliberate. The big circular button on the right is the
 * FREQUENT action (Reset while running, Reactivate while paused) and is kept
 * clear so it can be hit without care. The RARE, considered actions — pause and
 * delete — are small pills at the START of the percentage line, before the text
 * rather than after it: the percentage varies in width ("7% of 1 week" vs "42% of
 * 3 days"), so trailing pills landed at a different place on every row. Leading
 * pills line up in a column down the list. A paused row keeps the pause slot
 * empty rather than closing it up, so delete stays in that same column.
 */
@Composable
fun SoftBar(
    title: String,
    t: Float,
    // Computed by the caller as `bandFor(reminder, now)` — the same call the
    // widget makes, so the row and the tile cannot disagree. Ignored while
    // [isPaused], where the row is Standby grey instead.
    band: Band,
    durationMinutes: Int,
    isPaused: Boolean,
    // Signed position in ms: NEGATIVE while a steady-cycle reminder waits out
    // its grid boundary after an early reset ("starts in 30 min"). The clamped
    // fraction [t] cannot carry that, so the wait travels separately — it is the
    // text half of the wait, while [band] is the colour half.
    signedElapsedMs: Long,
    onOpen: () -> Unit,
    onReset: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = rowMinHeight(),
    // Which face this row shows. [RowMode.Actions] is the list-wide state a
    // long-press puts the WHOLE list into - see [HomeScreen] - not a property of
    // one reminder, so it is passed down rather than remembered per row.
    mode: RowMode = RowMode.Normal,
    // True when this reminder has a reset on offer, which is what puts the Undo
    // button on the row at all. A button that would do nothing is worse than none.
    hasUndo: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onDuplicate: () -> Unit = {},
    onUndoReset: () -> Unit = {},
    // Reordering, all four from the list that owns the drag. [dragOffsetPx] is this
    // row's own displacement while it is the one being dragged; [isDragging] lifts
    // it above its neighbours so it slides over them rather than under.
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    dragOffsetPx: Float = 0f,
    isDragging: Boolean = false,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // Pill geometry in em, derived from the subtitle's own sp rather than fixed
    // dp, so the pills track the system font scale instead of drifting away from
    // the line they are aligned to.
    val em = with(LocalDensity.current) { SUBTITLE_SIZE.toDp() }
    val bg = if (isPaused) Standby else band.color
    // Floor, not round: rounding showed "100%" from t ≥ 0.995 while the band was
    // still orange (red is t ≥ 1), so the row contradicted its own colour for the
    // last half-percent of the cycle. Flooring makes 100% appear exactly when red does.
    val percent = (t * 100).toInt()
    val duration = formatDuration(durationMinutes)
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Placement only, so a drag never re-measures or re-lays-out the list -
            // and the touch area travels with the row, since this is the row's own
            // modifier rather than an inner wrapper's.
            .offset { IntOffset(0, dragOffsetPx.roundToInt()) }
            .zIndex(if (isDragging) 1f else 0f)
            // A MINIMUM, not a fixed height, and computed from the parts it must
            // hold ([rowMinHeight]): the pill row is now as tall as its touch
            // targets (48dp), and air plus a title plus that fills it exactly, so
            // a larger system font needs the row to be able to grow rather than
            // clip.
            .heightIn(min = height)
            .background(bg)
            .border(width = 1.5.dp, color = SoftTheme.colors.rowMark)
            .then(
                when {
                    // In the actions mode the row body is inert on purpose: tapping
                    // must not open the editor, and a long-press must not re-enter
                    // the mode. Only the buttons and the grip answer.
                    mode == RowMode.Actions -> Modifier
                    onLongPress != null ->
                        Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress)
                    else -> Modifier.clickable(onClick = onOpen)
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    // The title's share of the row's height. Without it the
                    // content sits at the very top edge, because the target below
                    // it is mostly empty space.
                    .padding(top = ROW_TOP_AIR),
            ) {
                Text(
                    text = title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Normal,
                    color = SoftTheme.colors.rowMark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // Ride up under the title by [TARGET_OVERLAP]. `offset` and not
                    // a negative padding, which Compose refuses - and being
                    // placement rather than measurement, the touch area moves with
                    // the pills, so the target stays whole and stays hittable.
                    modifier = Modifier.offset(y = -TARGET_OVERLAP),
                ) {
                    if (mode == RowMode.Actions) {
                        // The second line changes wholesale: the countdown is GONE,
                        // not merely smaller, because the mode is about acting on
                        // reminders and the seconds ticking past are noise while you
                        // decide. The title and the band colour above stay, the title
                        // being the only thing that tells two same-band rows apart.
                        ActionLabelPill(label = "Duplicate", rowColor = bg, onClick = onDuplicate)
                        Spacer(Modifier.width(8.dp))
                        if (hasUndo) {
                            ActionLabelPill(
                                label = "Undo reset",
                                rowColor = bg,
                                onClick = onUndoReset,
                            )
                        }
                    } else {
                    if (isPaused) {
                        // Hold the pause slot open - at the TARGET's width, not the
                        // pill's - so delete stays in the same column as on a
                        // running row.
                        Spacer(Modifier.width(pillTargetWidth(em)))
                    } else {
                        ActionPill(
                            icon = Icons.Default.Pause,
                            description = "Pause",
                            em = em,
                            rowColor = bg,
                            onClick = onPause,
                        )
                    }
                    Spacer(Modifier.width(pillSpacer(em)))
                    ActionPill(
                        icon = Icons.Default.Delete,
                        description = "Delete",
                        em = em,
                        rowColor = bg,
                        onClick = { showDeleteConfirm = true },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            // Steady-cycle wait: the next cycle hasn't begun yet.
                            signedElapsedMs < 0L && isPaused ->
                                "paused · starts in ${formatDurationSplit(-signedElapsedMs / 1000)}"
                            signedElapsedMs < 0L ->
                                "starts in ${formatDurationSplit(-signedElapsedMs / 1000)} · $duration cycle"
                            isPaused -> "paused at $percent% of $duration"
                            else -> "$percent% of $duration"
                        },
                        fontSize = SUBTITLE_SIZE,
                        color = SoftTheme.colors.rowMark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    }
                }
            }
            if (mode == RowMode.Actions) {
                // The Reset circle is absent rather than inert: resetting is not one
                // of the actions on offer, and a circle that looks live but is not
                // would be worse than its absence.
                DragGrip(
                    onDragStart = onDragStart,
                    onDrag = onDrag,
                    onDragEnd = onDragEnd,
                )
            } else {
            RoundButton(
                icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Refresh,
                description = if (isPaused) "Reactivate" else "Reset",
                onClick = if (isPaused) onResume else onReset,
            )
            }
        }
    }

    if (showDeleteConfirm) {
        DeleteConfirmDialog(
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

/**
 * A rare-action affordance: a rounded lozenge at the start of the percentage line,
 * [PILL_EM_WIDTH] by [PILL_EM_HEIGHT] ems.
 *
 * These are small on purpose. Pause and delete are meant to be considered taps,
 * so keeping them well out of the big Reset circle's reach is the point of the
 * whole layout — deleting a reminder by fumbling for Reset would be the worst
 * outcome this row can produce. Delete asks for confirmation on top of that.
 *
 * They are also QUIET. A Paper fill punched a bright cream hole in the row's own
 * colour and pulled the eye straight to the two least-used controls. Instead the
 * pill is tinted from [rowColor] itself — a breath of the row's own mark over it
 * shallow recess in it — and the outline and icon sit at partial alpha. Derived
 * from the row rather than hard-coded so this holds on every band and on the grey
 * of a standby row, with no fourth colour introduced to the palette.
 *
 * ## The target is not the pill
 *
 * Small to LOOK at is not the same as small to HIT, and these were both: the
 * drawn pill was also the touch target, 3 ems by 1 em — about 39×13dp at the
 * default font scale, well under the 48×48 a touch target wants, on the two
 * controls an elderly or neurodivergent user is most likely to fumble. So an
 * invisible target grows around the drawn pill
 * ([pillTargetWidth] / [pillTargetHeight], which also keep the target at least as
 * big as the pill so a large system font cannot clip it), with [pillSpacer]
 * paying the difference back into the gap between the two pills.
 *
 * A touch area has to be in the layout to be hittable, so this row's geometry does
 * change: the two drawn pills end up [DRAWN_PILL_GAP] apart rather than the wider
 * gap the target's slack had opened, the percentage line starts further right, and
 * the row is a minimum height rather than a fixed one. The ripple now fills the
 * target as well, which incidentally shows a user where the target is.
 *
 * And the row's BALANCE had to move with it, because the target is mostly empty
 * space: 17.5dp of it hangs below each drawn pill and cannot be reduced, so with
 * nothing done the title sat at the very top edge while 19dp of air collected
 * under the pills. On the phone that read as broken. [ROW_TOP_AIR] and
 * [TARGET_OVERLAP] are the fix, and the trade they make is set out there.
 */
@Composable
private fun ActionPill(
    icon: ImageVector,
    description: String,
    em: Dp,
    rowColor: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 30)
    val pillH = pillHeight(em)
    Box(
        // The TARGET. Rounded here too, so the ripple reads as a taller pill
        // rather than a rectangle that happens to sit over one.
        modifier = Modifier
            .size(pillTargetWidth(em), pillTargetHeight(em))
            .clip(shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            // The PAINT: [PILL_EM_WIDTH] by [PILL_EM_HEIGHT] ems, still in em so it
            // tracks the subtitle's font scale.
            modifier = Modifier
                .size(pillWidth(em), pillH)
                .clip(shape)
                .background(SoftTheme.colors.rowMark.copy(alpha = 0.07f).compositeOver(rowColor))
                .border(width = 1.dp, color = SoftTheme.colors.rowMark.copy(alpha = 0.35f), shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = SoftTheme.colors.rowMark.copy(alpha = 0.55f),
                // Sized off the pill's HEIGHT, so the icon grows with the pill and
                // the result reads as the same design, bigger - not as a small
                // glyph adrift in a larger lozenge.
                modifier = Modifier.size(pillH * ICON_OF_PILL_HEIGHT),
            )
        }
    }
}

/**
 * A labelled action for the actions mode — "Duplicate", "Undo reset".
 *
 * The pill is sized BY ITS TEXT (padding around the label, no fixed height), which
 * is the correction to the first cut: that one pinned the drawn height to the icon
 * pills' [PILL_EM_HEIGHT] em, about 17dp, while a single 13sp line box needs 15.6dp
 * at the default font scale and more at a larger one. So the label overflowed the
 * shape, and `clip` then cut it — which on the phone read as text sitting low in
 * the pill rather than centred, because the ascent is what got shaved.
 *
 * Letting the text set the height fixes the clipping at every font scale and gives
 * the roomier pill this mode wants. It also leaves the ROW height alone: the row's
 * minimum comes from the 48dp TARGET around this pill, not from the drawn shape, so
 * switching the mode on and off still moves nothing.
 *
 * The label is full-strength mark where the icon pills' glyphs sit at 55% alpha:
 * text needs more contrast than a shape does, and a quiet pill with a quiet word in
 * it is a button nobody reads.
 */
@Composable
private fun ActionLabelPill(label: String, rowColor: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(percent = 30)
    Box(
        modifier = Modifier
            .heightIn(min = MIN_TOUCH_TARGET)
            .clip(shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(SoftTheme.colors.rowMark.copy(alpha = 0.07f).compositeOver(rowColor))
                .border(width = 1.dp, color = SoftTheme.colors.rowMark.copy(alpha = 0.35f), shape = shape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = label, fontSize = SUBTITLE_SIZE, color = SoftTheme.colors.rowMark, maxLines = 1)
        }
    }
}

/**
 * The reorder grip: three short bars, right of a row in the actions mode.
 *
 * The DRAWN bars are 26dp wide, but the touch target is a full square — the bars
 * are a small thing to aim at, and this is the control that moves a row, so it gets
 * the same 48dp floor as everything else on the row. Only the grip starts a drag:
 * the row body stays inert in this mode, which is also what keeps a drag from being
 * confused with a tap-to-edit.
 */
@Composable
private fun DragGrip(
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(MIN_TOUCH_TARGET)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() },
                    onDrag = { change, delta ->
                        // Consume, or the LazyColumn's own scroll takes the gesture
                        // away partway through the drag.
                        change.consume()
                        onDrag(delta.y)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.width(26.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.End,
        ) {
            repeat(3) {
                Box(
                    Modifier
                        .padding(vertical = 2.5.dp)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(SoftTheme.colors.rowMark.copy(alpha = 0.55f), RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    // The disc is the page's own colour - Paper by day, DarkPage at night - so a reset
    // reads as a hole punched through the row rather than as a control sitting on it.
    // The ring takes [rowMark] like every other mark on the row, which is how the ring
    // vanishes at night while light mode keeps it: one role, two values, and at night
    // that value IS the disc, so it draws nothing.
    //
    // ⚠ This was ONCE the only themed thing in this file, and the comment here used to
    // say so. That stopped being true on 2026-09-26, when she asked for the whole theme
    // to be made coherent - "black strings should be same as background... too many
    // different elements" - and every mark a row makes moved onto [rowMark]. What is
    // left frozen is the BAND COLOUR and nothing else: the fill is still the band token,
    // untouched by the theme, which is what keeps the widget and the row the same
    // colours. DarkThemeTest pins that much.
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .background(color = SoftTheme.colors.rowControl, shape = CircleShape)
            .border(width = 1.5.dp, color = SoftTheme.colors.rowMark, shape = CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = SoftTheme.colors.text,
            modifier = Modifier.size(22.dp),
        )
    }
}
