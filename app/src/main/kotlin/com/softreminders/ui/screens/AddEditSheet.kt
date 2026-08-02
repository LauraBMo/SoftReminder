package com.softreminders.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.data.Reminder
import com.softreminders.domain.ReminderTimer
import com.softreminders.domain.elapsedFraction
import com.softreminders.ui.DurationUnit
import com.softreminders.ui.components.CycleBar
import com.softreminders.ui.components.DeleteConfirmDialog
import com.softreminders.ui.formatDurationSplit
import com.softreminders.ui.theme.Green
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.InkSoft
import com.softreminders.ui.theme.Orange
import com.softreminders.ui.theme.Paper
import kotlin.math.roundToLong

/** Max characters in a reminder title. */
private const val TITLE_MAX = 24

/**
 * This reminder's true current position in ms — the frozen offset if it is
 * paused. A steady-cycle reminder may legitimately be BEFORE its start (an
 * early reset leaves the anchor in the future), so only kind-I clamps to 0.
 */
private fun currentElapsedMs(r: Reminder, now: Long): Long {
    val elapsed = r.pausedElapsedMs ?: (now - r.startTimestamp)
    return if (r.steadyCycle) elapsed else elapsed.coerceAtLeast(0L)
}

/**
 * Add / edit a reminder. Cancel (✕) and Save (✓) flank the title so they are
 * visible at any sheet height. Duration is entered as a value + unit (no
 * presets). The orange threshold and the current progress are set on
 * [CycleBar]s — each bar is a graph of the whole cycle painted in its real
 * band colours, with the floored percentage above the cursor — and labelled
 * in two-unit time ("turn orange at 2 days 12 h", "elapsed 1 day 6 h of
 * 3 days"), so a reminder's position can be restored after a stray reset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditSheet(
    reminder: Reminder? = null,
    onSave: (text: String, durationMinutes: Int, orangeThreshold: Float, elapsedMs: Long, steadyCycle: Boolean) -> Unit,
    onDelete: () -> Unit = {},
    onCancel: () -> Unit,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var titleError by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(reminder?.text ?: "") }

    val initDur = reminder?.durationMinutes ?: 1440 // default 1 day
    val initUnit = if (reminder == null) DurationUnit.DAYS else DurationUnit.largestFor(initDur)
    var customUnit by remember { mutableStateOf(initUnit) }
    var customValue by remember { mutableStateOf((initDur / initUnit.minutes).coerceAtLeast(1).toString()) }
    var steadyCycle by remember { mutableStateOf(reminder?.steadyCycle ?: false) }
    var orangeFraction by remember {
        mutableStateOf(ReminderTimer.clampThreshold(reminder?.orangeThreshold ?: ReminderTimer.DEFAULT_ORANGE_AT))
    }
    var elapsedFraction by remember {
        mutableStateOf(reminder?.elapsedFraction() ?: 0f)
    }
    // The elapsed slider is a RESTORE control, not a readout: it samples the
    // reminder's position once, when the sheet opens. Saving without having
    // touched it would therefore write that stale sample back and rewind the
    // reminder by however long the sheet sat open — unnoticeable on a day-long
    // cycle, most of a short one. Untouched now means "leave the countdown alone".
    var elapsedTouched by remember { mutableStateOf(false) }
    // Signed position at open, for the label only: a steady-cycle reminder in
    // its wait phase has NEGATIVE elapsed ("starts in 30 min"), which the 0..1
    // bar cannot show — the cursor sits at 0 and the label tells the truth.
    val signedElapsedAtOpen = remember {
        reminder?.let { it.pausedElapsedMs ?: (System.currentTimeMillis() - it.startTimestamp) } ?: 0L
    }

    val durationMinutes = (customValue.toIntOrNull()?.coerceAtLeast(1) ?: 1) * customUnit.minutes
    val durationSeconds = durationMinutes.toLong() * 60L
    val durationMs = durationMinutes.toLong() * 60_000L

    val trySave = {
        if (title.isBlank()) {
            titleError = true
        } else {
            val elapsedMs = if (elapsedTouched || reminder == null) {
                (elapsedFraction.toDouble() * durationMs).roundToLong()
            } else {
                // Untouched: take the position from the live clock at
                // SAVE time, not the sample taken when the sheet opened.
                currentElapsedMs(reminder, System.currentTimeMillis())
            }
            // A steady cycle may sit up to one whole cycle BEFORE its start
            // (the "starts in …" wait); anything else never goes negative.
            val floor = if (steadyCycle) -durationMs else 0L
            onSave(
                title.trim(),
                durationMinutes,
                orangeFraction,
                elapsedMs.coerceIn(floor, durationMs),
                steadyCycle,
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onCancel,
        containerColor = Paper,
        contentColor = Ink,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .width(56.dp)
                    .height(4.dp)
                    .background(InkSoft, RoundedCornerShape(2.dp)),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 32.dp),
        ) {
            // Cancel and Save flank the title so both are visible at any sheet
            // height — they used to sit at the very bottom, below the fold.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Ink)
                }
                Text(
                    text = if (reminder == null) "New Reminder" else "Edit Reminder",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                FilledIconButton(
                    onClick = trySave,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Ink,
                        contentColor = Paper,
                    ),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save")
                }
            }

            // Title — capped at TITLE_MAX.
            Text("title", fontSize = 14.sp, color = InkSoft)
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, Ink, RoundedCornerShape(8.dp))
                    .background(Color.White, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = title,
                    onValueChange = { if (it.length <= TITLE_MAX) { title = it; titleError = false } },
                    textStyle = TextStyle(fontSize = 22.sp, color = Ink),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (title.isEmpty()) {
                    Text("enter title…", fontSize = 22.sp, color = InkSoft)
                }
            }
            if (titleError) {
                Spacer(Modifier.height(4.dp))
                Text("Enter a title", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(16.dp))

            // Cycle length — custom value + unit only (no presets).
            Text("cycle length", fontSize = 14.sp, color = InkSoft)
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(90.dp)
                        .border(1.5.dp, Ink, RoundedCornerShape(8.dp))
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = customValue,
                        // Digits only, and never a value of zero: the field used to
                        // accept "0" while the cycle silently became 1 unit, so the
                        // sliders below described a duration the field contradicted.
                        // Empty is still allowed — the placeholder shows the 1 it means.
                        onValueChange = { v ->
                            if (v.all { it.isDigit() } && v.length <= 5 && v.toIntOrNull() != 0) {
                                customValue = v
                            }
                        },
                        textStyle = TextStyle(fontSize = 22.sp, color = Ink),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (customValue.isEmpty()) Text("1", fontSize = 22.sp, color = InkSoft)
                }
                DurationUnit.entries.forEach { unit ->
                    val sel = unit == customUnit
                    Box(
                        modifier = Modifier
                            .border(1.5.dp, Ink, RoundedCornerShape(999.dp))
                            .background(if (sel) Ink else Color.Transparent, RoundedCornerShape(999.dp))
                            .clickable { customUnit = unit }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(unit.label, fontSize = 16.sp, color = if (sel) Paper else Ink)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Kind: what a reset does. "start fresh" restarts from now;
            // "steady cycle" keeps the cycle's fixed grid (medicine-style —
            // reset early and it waits out the remainder, reset late and the
            // overshoot counts as already elapsed).
            Text("on reset", fontSize = 14.sp, color = InkSoft)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "start fresh", true to "steady cycle").forEach { (steady, label) ->
                    val sel = steadyCycle == steady
                    Box(
                        modifier = Modifier
                            .border(1.5.dp, Ink, RoundedCornerShape(999.dp))
                            .background(if (sel) Ink else Color.Transparent, RoundedCornerShape(999.dp))
                            .clickable { steadyCycle = steady }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(label, fontSize = 16.sp, color = if (sel) Paper else Ink)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Orange threshold — the bar IS the cycle: green until the cursor,
            // orange after, i.e. exactly what the reminder will do. Two-unit
            // time label; the percentage rides above the cursor on the bar.
            Text(
                "turn orange at ${formatDurationSplit((orangeFraction.toDouble() * durationSeconds).roundToLong())}",
                fontSize = 14.sp,
                color = InkSoft,
            )
            CycleBar(
                fraction = orangeFraction,
                onChange = { orangeFraction = ReminderTimer.clampThreshold(it) },
                segments = listOf(orangeFraction to Green, 1f to Orange),
                range = ReminderTimer.MIN_ORANGE_AT..ReminderTimer.MAX_ORANGE_AT,
            )

            Spacer(Modifier.height(8.dp))

            // Current progress — how far into the cycle it already is (restore
            // point). Same cycle graph, with the spent part vivid, the part
            // still to come faded, and an ink tick where orange will begin.
            Text(
                if (!elapsedTouched && signedElapsedAtOpen < 0L) {
                    "starts in ${formatDurationSplit(-signedElapsedAtOpen / 1000)}" +
                        " (${formatDurationSplit(durationSeconds)} cycle)"
                } else {
                    "elapsed ${formatDurationSplit((elapsedFraction.toDouble() * durationSeconds).roundToLong())}" +
                        " of ${formatDurationSplit(durationSeconds)}"
                },
                fontSize = 14.sp,
                color = InkSoft,
            )
            CycleBar(
                fraction = elapsedFraction,
                onChange = { elapsedFraction = it; elapsedTouched = true },
                segments = listOf(orangeFraction to Green, 1f to Orange),
                fadeAfterCursor = true,
                tickAt = orangeFraction,
            )

            if (reminder != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("delete reminder", fontSize = 18.sp)
                }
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
