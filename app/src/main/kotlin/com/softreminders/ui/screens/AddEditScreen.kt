package com.softreminders.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.data.Reminder
import com.softreminders.domain.ReminderTimer
import com.softreminders.domain.elapsedFraction
import com.softreminders.ui.DurationUnit
import com.softreminders.ui.components.CycleBar
import com.softreminders.ui.components.DeleteConfirmDialog
import com.softreminders.ui.components.PercentStepper
import com.softreminders.ui.formatDurationSplit
import com.softreminders.ui.theme.Green
import com.softreminders.ui.theme.Orange
import com.softreminders.ui.theme.SoftTheme
import kotlin.math.roundToLong

/** Max characters in a reminder title. */
private const val TITLE_MAX = 24

/** The screen exactly as it opened — the baseline "changed?" is measured against. */
private data class Opened(
    val title: String,
    val durationMinutes: Int,
    val orangeThreshold: Float,
    val steadyCycle: Boolean,
    val elapsedFraction: Float,
)

/**
 * Add / edit a reminder. A FULL SCREEN, not a bottom sheet (it was a sheet until
 * the 2026-09-14 improvement pass — see WorkingProgress.org §Improvements). Four
 * decisions are baked in, each made deliberately:
 *
 *  - *Full screen with a pinned top bar.* Cancel (✕) and Save (✓) flank the title
 *    and never scroll away. System back closes the screen too. The sheet's drag
 *    handle and its half-expanded rest position are gone, which is the point: the
 *    form no longer competes with the sheet chrome for height.
 *  - *The keyboard comes up on ADD only.* A new reminder exists to be named, so
 *    the title is focused on open and you type straight away. An edit opens with
 *    nothing focused, so the whole form is visible and nothing jumps; tap a field
 *    to type.
 *  - *Anything but a text field folds the keyboard.* Touches nothing else claims
 *    are caught by the root handler; controls that DO claim their own touches (the
 *    two bars, the unit and kind chips) fold it explicitly, since they consume the
 *    event and the root handler never sees it. The bars fold on gesture COMPLETE
 *    rather than on first touch: folding on the way down resizes the window
 *    mid-gesture, so the bar slides out from under the finger and the value you
 *    get is the one you did not aim at. Same promise, no shift.
 *  - *Leaving with unsaved changes asks first.* ✕ and system back ask only when
 *    something actually differs from what opened; ✓ never asks, and a screen you
 *    opened and closed untouched still closes in one tap.
 *
 * Duration is entered as a value + unit (no presets). The orange threshold and the
 * current progress are set on [CycleBar]s — each a graph of the whole cycle painted
 * in its real band colours, with the floored percentage above the cursor — and
 * labelled in two-unit time ("turn orange at 2 days 12 h"), so a reminder's
 * position can be restored after a stray reset.
 */
@Composable
fun AddEditScreen(
    reminder: Reminder? = null,
    onSave: (text: String, durationMinutes: Int, orangeThreshold: Float, elapsedMs: Long?, steadyCycle: Boolean) -> Unit,
    onDelete: () -> Unit = {},
    onCancel: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // One helper for every "outside a text field" touch. Callers that consume
    // their own pointer events must call this themselves — see the bars and chips
    // below — because a consumed event never reaches the root handler.
    val foldKeyboard: () -> Unit = {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    // Saved, not merely remembered: rotation recreates the activity and every one
    // of these was lost with it. Three things below stay `remember` on purpose -
    // `opened` and `signedElapsedAtOpen` are DERIVED from the reminder, so they are
    // recomputed on restore and the "changed?" comparison keeps its meaning, and
    // the FocusRequester is not state at all.
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }
    var titleError by rememberSaveable { mutableStateOf(false) }

    val initDur = reminder?.durationMinutes ?: 1440 // default 1 day
    val initUnit = if (reminder == null) DurationUnit.DAYS else DurationUnit.largestFor(initDur)
    // Sampled once, so "changed?" compares against the screen as it was shown
    // rather than against a target that keeps moving.
    val opened = remember {
        Opened(
            title = reminder?.text ?: "",
            durationMinutes = initDur,
            orangeThreshold = ReminderTimer.clampThreshold(
                reminder?.orangeThreshold ?: ReminderTimer.DEFAULT_ORANGE_AT,
            ),
            steadyCycle = reminder?.steadyCycle ?: false,
            elapsedFraction = reminder?.elapsedFraction() ?: 0f,
        )
    }

    var title by rememberSaveable { mutableStateOf(opened.title) }
    var customUnit by rememberSaveable { mutableStateOf(initUnit) }
    var customValue by rememberSaveable { mutableStateOf((opened.durationMinutes / initUnit.minutes).coerceAtLeast(1).toString()) }
    var steadyCycle by rememberSaveable { mutableStateOf(opened.steadyCycle) }
    var orangeFraction by rememberSaveable { mutableStateOf(opened.orangeThreshold) }
    var elapsedFraction by rememberSaveable { mutableStateOf(opened.elapsedFraction) }
    // The elapsed slider is a RESTORE control, not a readout: it samples the
    // reminder's position once, when the screen opens, so its value goes stale the
    // moment anything moves the countdown (a widget tap-reset, or just time
    // passing on a short cycle). Saving without touching it therefore restages
    // NOTHING — trySave sends elapsedMs = null and the store leaves the stored
    // anchor exactly as it is. Only a deliberate drag restores a position.
    var elapsedTouched by rememberSaveable { mutableStateOf(false) }
    // Signed position at open, for the label only: a steady-cycle reminder in
    // its wait phase has NEGATIVE elapsed ("starts in 30 min"), which the 0..1
    // bar cannot show — the cursor sits at 0 and the label tells the truth.
    val signedElapsedAtOpen = remember {
        reminder?.let { it.pausedElapsedMs ?: (System.currentTimeMillis() - it.startTimestamp) } ?: 0L
    }

    val durationMinutes = (customValue.toIntOrNull()?.coerceAtLeast(1) ?: 1) * customUnit.minutes
    val durationSeconds = durationMinutes.toLong() * 60L
    val durationMs = durationMinutes.toLong() * 60_000L

    // A dragged-but-unchanged slider is not a change: the position is the same
    // number it opened with, so nothing would be lost by discarding.
    val changed = title != opened.title ||
        durationMinutes != opened.durationMinutes ||
        orangeFraction != opened.orangeThreshold ||
        steadyCycle != opened.steadyCycle ||
        (elapsedTouched && elapsedFraction != opened.elapsedFraction)

    // The +/- steppers. Both step a whole percent through ReminderTimer.stepPercent
    // rather than adding 0.01f, which in float would skip a displayed value; the
    // threshold pair is confined to the same 30..95 the bar itself draws, so the
    // buttons can never describe a threshold a drag could not.
    val stepThreshold: (Int) -> Unit = { delta ->
        foldKeyboard()
        orangeFraction = ReminderTimer.stepPercent(
            orangeFraction,
            delta,
            ReminderTimer.MIN_ORANGE_PERCENT,
            ReminderTimer.MAX_ORANGE_PERCENT,
        )
    }
    val stepElapsed: (Int) -> Unit = { delta ->
        foldKeyboard()
        elapsedFraction = ReminderTimer.stepPercent(elapsedFraction, delta)
        // Stepping the position IS restoring one, exactly like dragging the bar:
        // without this the new value would be discarded on save.
        elapsedTouched = true
    }

    val trySave = {
        if (title.isBlank()) {
            titleError = true
        } else {
            // A steady cycle may sit up to one whole cycle BEFORE its start
            // (the "starts in …" wait); anything else never goes negative.
            val floor = if (steadyCycle) -durationMs else 0L
            // A moved slider (or a brand-new reminder) restages the countdown to
            // the chosen position; an untouched edit sends null so the store
            // leaves the stored anchor alone.
            val elapsedMs: Long? = if (elapsedTouched || reminder == null) {
                (elapsedFraction.toDouble() * durationMs).roundToLong().coerceIn(floor, durationMs)
            } else {
                null
            }
            onSave(title.trim(), durationMinutes, orangeFraction, elapsedMs, steadyCycle)
        }
    }

    val requestClose = {
        if (changed) showDiscardConfirm = true else onCancel()
    }
    BackHandler { requestClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SoftTheme.colors.page)
            // The root handler sees only touches no control claimed: labels, blank
            // space, the bar's surroundings. Text fields consume their tap (that is
            // how a caret is placed) and so, deliberately, keep the keyboard up.
            .pointerInput(Unit) { detectTapGestures(onTap = { foldKeyboard() }) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            // Top bar — pinned, so Save is reachable however far the form scrolls
            // and wherever the keyboard sits.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                IconButton(onClick = { foldKeyboard(); requestClose() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = SoftTheme.colors.text)
                }
                Text(
                    text = if (reminder == null) "New Reminder" else "Edit Reminder",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = SoftTheme.colors.text,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                FilledIconButton(
                    onClick = { foldKeyboard(); trySave() },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SoftTheme.colors.text,
                        contentColor = SoftTheme.colors.page,
                    ),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 32.dp),
            ) {
                // Title — capped at TITLE_MAX.
                Text("title", fontSize = 14.sp, color = SoftTheme.colors.soft)
                Spacer(Modifier.height(4.dp))
                val titleFocus = remember { FocusRequester() }
                // Add only. requestFocus on a text field is also what raises the
                // keyboard, so there is nothing else to ask for.
                LaunchedEffect(Unit) {
                    if (reminder == null) titleFocus.requestFocus()
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, SoftTheme.colors.frame, RoundedCornerShape(8.dp))
                        .background(SoftTheme.colors.field, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = title,
                        onValueChange = { if (it.length <= TITLE_MAX) { title = it; titleError = false } },
                        textStyle = TextStyle(fontSize = 22.sp, color = SoftTheme.colors.text),
                        // ⚠ BasicTextField defaults cursorBrush to SolidColor(Color.Black),
                        // which is invisible on a dark field. That is the caret her report
                        // named ("cursors is black in title and cycle length"), so it has to
                        // follow the text colour rather than stay black. Any THIRD field
                        // added here needs this line too.
                        cursorBrush = SolidColor(SoftTheme.colors.text),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(titleFocus),
                    )
                    if (title.isEmpty()) {
                        Text("enter title…", fontSize = 22.sp, color = SoftTheme.colors.soft)
                    }
                }
                if (titleError) {
                    Spacer(Modifier.height(4.dp))
                    Text("Enter a title", fontSize = 13.sp, color = SoftTheme.colors.destructive)
                }

                Spacer(Modifier.height(16.dp))

                // Cycle length — custom value + unit only (no presets).
                Text("cycle length", fontSize = 14.sp, color = SoftTheme.colors.soft)
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(90.dp)
                            .border(1.5.dp, SoftTheme.colors.frame, RoundedCornerShape(8.dp))
                            .background(SoftTheme.colors.field, RoundedCornerShape(8.dp))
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
                            textStyle = TextStyle(fontSize = 22.sp, color = SoftTheme.colors.text),
                        // ⚠ BasicTextField defaults cursorBrush to SolidColor(Color.Black),
                        // which is invisible on a dark field. That is the caret her report
                        // named ("cursors is black in title and cycle length"), so it has to
                        // follow the text colour rather than stay black. Any THIRD field
                        // added here needs this line too.
                        cursorBrush = SolidColor(SoftTheme.colors.text),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (customValue.isEmpty()) Text("1", fontSize = 22.sp, color = SoftTheme.colors.soft)
                    }
                    DurationUnit.entries.forEach { unit ->
                        val sel = unit == customUnit
                        Box(
                            modifier = Modifier
                                // ⚠ NO BORDER, on purpose. Her call, 2026-09-27: the screen
                                // mixed two button languages - these outlined pills against
                                // the +/- steppers' solid borderless discs. Six outlines went,
                                // and the FILL alone now says which chip is selected. Kept as
                                // bare text rather than given a body like the steppers',
                                // because a chip is a CHOICE and a stepper is an ACTION, and
                                // filling only the selected segment is the idiom for a choice.
                                .background(if (sel) SoftTheme.colors.text else Color.Transparent, RoundedCornerShape(999.dp))
                                .clickable { foldKeyboard(); customUnit = unit }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(unit.label, fontSize = 16.sp, color = if (sel) SoftTheme.colors.page else SoftTheme.colors.text)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Kind: what a reset does. "start fresh" restarts from now;
                // "steady cycle" keeps the cycle's fixed grid (medicine-style —
                // reset early and it waits out the remainder, reset late and the
                // overshoot counts as already elapsed).
                Text("on reset", fontSize = 14.sp, color = SoftTheme.colors.soft)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "start fresh", true to "steady cycle").forEach { (steady, label) ->
                        val sel = steadyCycle == steady
                        Box(
                            modifier = Modifier
                                // No border, same as the unit chips above - see the note there.
                                .background(if (sel) SoftTheme.colors.text else Color.Transparent, RoundedCornerShape(999.dp))
                                .clickable { foldKeyboard(); steadyCycle = steady }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(label, fontSize = 16.sp, color = if (sel) SoftTheme.colors.page else SoftTheme.colors.text)
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                // Orange threshold — the bar IS the cycle: green until the cursor,
                // orange after, i.e. exactly what the reminder will do. Two-unit
                // time label; the percentage rides above the cursor on the bar.
                // The label and its steppers share one line, so the buttons cost
                // no track width: the bar below keeps its full span.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "turn orange at ${formatDurationSplit((orangeFraction.toDouble() * durationSeconds).roundToLong())}",
                        fontSize = 14.sp,
                        color = SoftTheme.colors.soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PercentStepper(
                        onMinus = { stepThreshold(-1) },
                        onPlus = { stepThreshold(+1) },
                        // Dim at the ends rather than sit there inert, and the
                        // bar's own clamp is the backstop either way.
                        minusEnabled = orangeFraction > ReminderTimer.MIN_ORANGE_AT,
                        plusEnabled = orangeFraction < ReminderTimer.MAX_ORANGE_AT,
                    )
                }
                CycleBar(
                    fraction = orangeFraction,
                    onChange = { orangeFraction = ReminderTimer.clampThreshold(it) },
                    // Names the control for a screen reader; the words match the
                    // label line above it, so hearing and seeing agree.
                    label = "Turn orange at",
                    segments = listOf(orangeFraction to Green, 1f to Orange),
                    range = ReminderTimer.MIN_ORANGE_AT..ReminderTimer.MAX_ORANGE_AT,
                    onInteract = foldKeyboard,
                )

                Spacer(Modifier.height(8.dp))

                // Current progress — how far into the cycle it already is (restore
                // point). Same cycle graph, with the spent part vivid, the part
                // still to come faded, and an ink tick where orange will begin.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (!elapsedTouched && signedElapsedAtOpen < 0L) {
                            "starts in ${formatDurationSplit(-signedElapsedAtOpen / 1000)}" +
                                " (${formatDurationSplit(durationSeconds)} cycle)"
                        } else {
                            "elapsed ${formatDurationSplit((elapsedFraction.toDouble() * durationSeconds).roundToLong())}" +
                                " of ${formatDurationSplit(durationSeconds)}"
                        },
                        fontSize = 14.sp,
                        color = SoftTheme.colors.soft,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PercentStepper(
                        onMinus = { stepElapsed(-1) },
                        onPlus = { stepElapsed(+1) },
                        // The whole cycle is reachable here, so the ends are 0 and
                        // 100 rather than the threshold bar's 30..95.
                        minusEnabled = elapsedFraction > 0f,
                        plusEnabled = elapsedFraction < 1f,
                    )
                }
                CycleBar(
                    fraction = elapsedFraction,
                    // A screen-reader adjustment goes through the same onChange, so
                    // it counts as a deliberate move: elapsedTouched is set and the
                    // countdown is restaged, exactly as a drag would.
                    onChange = { elapsedFraction = it; elapsedTouched = true },
                    label = "Elapsed",
                    segments = listOf(orangeFraction to Green, 1f to Orange),
                    fadeAfterCursor = true,
                    tickAt = orangeFraction,
                    onInteract = foldKeyboard,
                )

                if (reminder != null) {
                    Spacer(Modifier.height(8.dp))
                    // A FRAMED BLOCK, wearing the same frame as the fields above it -
                    // 1.5dp, 8dp corners - so it reads as one of this screen's controls
                    // rather than as a stray red word. The red itself is kept ("keep the
                    // brick red as before"): it is the destructive ROLE now, and its
                    // value follows the theme - a deeper brick by day, a lighter red at
                    // night that stays legible on a dark page - rather than
                    // MaterialTheme.colorScheme.error, a slot this theme never set, so
                    // the colour used to arrive through the fallback, unnamed.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .border(1.5.dp, SoftTheme.colors.frame, RoundedCornerShape(8.dp))
                            .clickable { foldKeyboard(); showDeleteConfirm = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("delete reminder", fontSize = 18.sp, color = SoftTheme.colors.destructive)
                    }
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

    if (showDiscardConfirm) {
        DiscardChangesDialog(
            onDiscard = { showDiscardConfirm = false; onCancel() },
            onKeep = { showDiscardConfirm = false },
        )
    }
}

/**
 * Shown when ✕ or system back would throw away a changed form. Deliberately not
 * folded into [DeleteConfirmDialog]: deleting a reminder destroys something that
 * existed, discarding an edit only forgets something you just typed, and the two
 * want different wording and different button labels ("Keep editing" is not a
 * "Cancel", it is a way back into the screen).
 */
@Composable
private fun DiscardChangesDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        containerColor = SoftTheme.colors.page,
        shape = RoundedCornerShape(12.dp),
        title = { Text("Discard changes?", fontWeight = FontWeight.Bold, color = SoftTheme.colors.text) },
        text = { Text("This reminder won’t be saved.", color = SoftTheme.colors.text) },
        confirmButton = {
            TextButton(
                onClick = onDiscard,
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.destructive),
            ) { Text("Discard") }
        },
        dismissButton = {
            TextButton(
                onClick = onKeep,
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.soft),
            ) { Text("Keep editing") }
        },
    )
}
