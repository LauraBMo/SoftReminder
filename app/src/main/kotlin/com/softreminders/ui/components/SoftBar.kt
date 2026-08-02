package com.softreminders.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.domain.ReminderTimer
import com.softreminders.ui.formatDuration
import com.softreminders.ui.formatDurationSplit
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.InkSoft
import com.softreminders.ui.theme.Paper
import com.softreminders.ui.theme.Standby

/** The percentage line's size — also the em the pause pill is measured in. */
private val SUBTITLE_SIZE = 13.sp

/**
 * One reminder row: a full-width background tinted through green→orange→red by
 * the reminder's OWN elapsed fraction and OWN orange threshold, using the SAME
 * color curve as the widget tiles ([ReminderTimer.cycleColor]). A single tap on
 * the bar opens the edit sheet; the circular Reset button restarts the countdown.
 *
 * A PAUSED row is grey and outside that cycle entirely: its percentage is frozen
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
    orangeThreshold: Float,
    durationMinutes: Int,
    isPaused: Boolean,
    // Signed position in ms: NEGATIVE while a steady-cycle reminder waits out
    // its grid boundary after an early reset ("starts in 30 min"). The clamped
    // fraction [t] cannot carry that, so the wait travels separately.
    signedElapsedMs: Long,
    onOpen: () -> Unit,
    onReset: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 80.dp,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // Pill geometry in em, derived from the subtitle's own sp rather than fixed
    // dp, so the pills track the system font scale instead of drifting away from
    // the line they are aligned to.
    val em = with(LocalDensity.current) { SUBTITLE_SIZE.toDp() }
    val pillWidth = em * 3
    val bg = if (isPaused) Standby else ReminderTimer.cycleColor(t, orangeThreshold)
    // Floor, not round: rounding showed "100%" from t ≥ 0.995 while the band was
    // still orange (red is t ≥ 1), so the row contradicted its own colour for the
    // last half-percent of the cycle. Flooring makes 100% appear exactly when red does.
    val percent = (t * 100).toInt()
    val duration = formatDuration(durationMinutes)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(bg)
            .border(width = 1.5.dp, color = Ink)
            .clickable(onClick = onOpen),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Normal,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isPaused) {
                        // Hold the pause slot open so delete stays in the same
                        // column as on a running row.
                        Spacer(Modifier.width(pillWidth))
                    } else {
                        ActionPill(
                            icon = Icons.Default.Pause,
                            description = "Pause",
                            em = em,
                            rowColor = bg,
                            onClick = onPause,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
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
                        color = InkSoft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            RoundButton(
                icon = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Refresh,
                description = if (isPaused) "Reactivate" else "Reset",
                onClick = if (isPaused) onResume else onReset,
            )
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
 * A rare-action affordance: a rectangle the HEIGHT of the percentage line it sits
 * beside and 3 ems long, with rounded corners.
 *
 * These are small on purpose. Pause and delete are meant to be considered taps,
 * so keeping them well out of the big Reset circle's reach is the point of the
 * whole layout — deleting a reminder by fumbling for Reset would be the worst
 * outcome this row can produce. Delete asks for confirmation on top of that.
 *
 * They are also QUIET. A Paper fill punched a bright cream hole in the row's own
 * colour and pulled the eye straight to the two least-used controls. Instead the
 * pill is tinted from [rowColor] itself — a breath of Ink over the row reads as a
 * shallow recess in it — and the outline and icon sit at partial alpha. Derived
 * from the row rather than hard-coded so this holds on every band and on the grey
 * of a standby row, with no fourth colour introduced to the palette.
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
    Box(
        modifier = Modifier
            .width(em * 3)
            .height(em)
            .clip(shape)
            .background(Ink.copy(alpha = 0.07f).compositeOver(rowColor))
            .border(width = 1.dp, color = Ink.copy(alpha = 0.35f), shape = shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Ink.copy(alpha = 0.55f),
            modifier = Modifier.size(em * 0.72f),
        )
    }
}

@Composable
private fun RoundButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .background(color = Paper, shape = CircleShape)
            .border(width = 1.5.dp, color = Ink, shape = CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Ink,
            modifier = Modifier.size(22.dp),
        )
    }
}
