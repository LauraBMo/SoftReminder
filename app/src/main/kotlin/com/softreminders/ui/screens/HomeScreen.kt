package com.softreminders.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.ui.unit.sp
import com.softreminders.data.Reminder
import com.softreminders.domain.bandFor
import com.softreminders.domain.elapsedFraction
import com.softreminders.ui.components.RowMode
import com.softreminders.ui.components.SoftBar
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.Paper
import com.softreminders.ui.theme.SoftTheme

/**
 * FAB height (56dp) + its 18dp margin + a little air. The list reserves this at
 * its end so the last row can be scrolled clear of the floating + button.
 */
private val FAB_CLEARANCE = 86.dp

/**
 * The single config screen. §3 + Checkpoint A: NO settings gear/sheet, reminders
 * in INSERTION order, full-row tint from each reminder's own threshold, an
 * empty-state message when there are none, and a single tap on a row opens its
 * edit screen (delete lives inside that screen — no long-press menu).
 *
 * Both the list and the + button are padded clear of the system navigation
 * inset, which matters on gesture navigation: the OS draws the gesture bar OVER
 * the app, so an un-inset + is both covered by the pill and inside the strip
 * where the OS swallows edge taps.
 */
@Composable
fun HomeScreen(
    reminders: List<Reminder>,
    now: Long,
    onReset: (Long) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Reminder) -> Unit,
    onDuplicate: (Long) -> Unit = {},
    onUndoReset: (Long) -> Unit = {},
    onMove: (Long, Int) -> Unit = { _, _ -> },
) {
    val pausedCount = reminders.count { it.isPaused }
    // The actions mode: a state of the LIST, entered by long-pressing any row.
    // rememberSaveable, not remember: the activity is recreated on rotation, and a
    // mode that silently dropped out from under the user mid-rotation is the same
    // class of bug the edit screen's ten saved states exist to prevent.
    var actionsMode by rememberSaveable { mutableStateOf(false) }
    // Reordering, owned here because the ORDER belongs to the list. Deliberately
    // plain remember, not rememberSaveable: a half-finished drag is not state worth
    // carrying across a rotation - the order itself survives in the store, and
    // resuming a gesture whose finger is long gone would be worse than dropping it.
    var dragId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    // Measured from a row rather than computed from rowMinHeight(): a large system
    // font makes rows taller than their minimum, and the drag's arithmetic has to
    // follow what is actually on screen.
    var rowHeightPx by remember { mutableFloatStateOf(0f) }
    // Back leaves the MODE before it leaves the app, so the mode cannot be a trap
    // for anyone who does not notice the Done button.
    BackHandler(enabled = actionsMode) { actionsMode = false }
    Box(modifier = Modifier.fillMaxSize().background(SoftTheme.colors.page).statusBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (actionsMode) {
                // The header's slot becomes the mode bar rather than gaining a bar
                // above it: same height, same padding, so nothing shifts when the
                // mode comes and goes.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            // "Actions", not "Choose an action": the longer phrase
                            // wrapped at this size, and "mode" is jargon nobody needs
                            // - the subtitle says what the actions are.
                            "Actions",
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = SoftTheme.colors.text,
                        )
                        Text(
                            "duplicate, undo, or drag to reorder",
                            fontSize = 15.sp,
                            color = SoftTheme.colors.soft,
                        )
                    }
                    TextButton(onClick = { actionsMode = false }) {
                        Text("Done", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = SoftTheme.colors.text)
                    }
                }
            } else {
                // Header — no settings icon (§3).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                ) {
                    Text("Soft Reminders", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = SoftTheme.colors.text)
                    Text(
                        // "active" has to mean active now that standby exists.
                        text = "${reminders.size - pausedCount} active" +
                            if (pausedCount > 0) " · $pausedCount paused" else "",
                        fontSize = 15.sp,
                        color = SoftTheme.colors.soft,
                    )
                }
            }
            HorizontalDivider(color = SoftTheme.colors.soft.copy(alpha = 0.5f), thickness = 1.dp)

            if (reminders.isEmpty()) {
                EmptyState(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    // navigationBarsPadding keeps rows out from under the gesture
                    // bar; contentPadding reserves the + button's own footprint at
                    // the end of the list. Without that second one the LAST row's
                    // round Reset button sits directly beneath the FAB and a tap
                    // meant for Reset opens Add instead — and moving the FAB up to
                    // clear the gesture bar moves it further onto that button.
                    modifier = Modifier.weight(1f).navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = FAB_CLEARANCE),
                ) {
                    // List order — the store/JSON order, no sorting (§3). A drag
                    // REORDERS that list rather than sorting it by anything.
                    itemsIndexed(reminders, key = { _, r -> r.id }) { index, reminder ->
                        // Where the drag has taken the dragged row, and how far any
                        // other row has to slide to open the hole it leaves. All of
                        // it is PLACEMENT: the store is written once, on release, so
                        // a drag never churns it (nor races a CAS retry) per pixel.
                        val fromIndex =
                            if (dragId != null) reminders.indexOfFirst { it.id == dragId } else -1
                        val toIndex = if (fromIndex >= 0 && rowHeightPx > 0f) {
                            (fromIndex + (dragOffsetPx / rowHeightPx).roundToInt())
                                .coerceIn(0, reminders.lastIndex)
                        } else {
                            -1
                        }
                        val rowShift = when {
                            dragId == null || rowHeightPx <= 0f -> 0f
                            dragId == reminder.id -> dragOffsetPx
                            fromIndex < toIndex && index in (fromIndex + 1)..toIndex -> -rowHeightPx
                            toIndex < fromIndex && index in toIndex until fromIndex -> rowHeightPx
                            else -> 0f
                        }
                        SoftBar(
                            title = reminder.text,
                            // Explicit [now] (not the default arg) so the row
                            // re-tints as the clock moves — see ui/Now.kt.
                            t = reminder.elapsedFraction(now),
                            // The SAME call the widget tile makes, so the row and
                            // the tile cannot drift — including for a steady-cycle
                            // reminder waiting out its grid slot (Band.WAITING).
                            band = bandFor(reminder, now),
                            durationMinutes = reminder.durationMinutes,
                            isPaused = reminder.isPaused,
                            signedElapsedMs = reminder.pausedElapsedMs
                                ?: (now - reminder.startTimestamp),
                            onOpen = { onEdit(reminder) },
                            onReset = { onReset(reminder.id) },
                            onPause = { onPause(reminder.id) },
                            onResume = { onResume(reminder.id) },
                            onDelete = { onDelete(reminder.id) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    val h = size.height.toFloat()
                                    if (h != rowHeightPx) rowHeightPx = h
                                },
                            // Every row switches together — the mode belongs to the
                            // list, so it is one flag rather than per-row state.
                            mode = if (actionsMode) RowMode.Actions else RowMode.Normal,
                            // Undo appears only where there is an undo to offer.
                            hasUndo = reminder.previousStartTs != null,
                            onLongPress = { actionsMode = true },
                            onDuplicate = { onDuplicate(reminder.id) },
                            onUndoReset = { onUndoReset(reminder.id) },
                            dragOffsetPx = rowShift,
                            isDragging = dragId == reminder.id,
                            onDragStart = {
                                dragId = reminder.id
                                dragOffsetPx = 0f
                            },
                            onDrag = { deltaY -> dragOffsetPx += deltaY },
                            onDragEnd = {
                                // One write, here, for the whole gesture. Rows are
                                // uniform, so a row height is the unit of movement
                                // and rounding the offset by it is the whole of
                                // "which slot did I drop it in".
                                if (rowHeightPx > 0f) {
                                    val from = reminders.indexOfFirst { it.id == reminder.id }
                                    val to = (from + (dragOffsetPx / rowHeightPx).roundToInt())
                                        .coerceIn(0, reminders.lastIndex)
                                    if (from >= 0 && to != from) onMove(reminder.id, to)
                                }
                                dragId = null
                                dragOffsetPx = 0f
                            },
                        )
                    }
                }
            }
        }

        if (!actionsMode) {
        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                // Clear of the system navigation inset. On gesture navigation the
                // bar is drawn OVER the app, so without this the pill covers the +
                // and the button sits in the OS's edge tap-swallowing strip.
                // Verified on the 9 Pro 2026-09-15: navigation_mode=2 (gesture)
                // with hide_gesture_bar_enable=0, so the bar is really on screen.
                .navigationBarsPadding()
                .padding(18.dp),
            containerColor = Paper,
            contentColor = Ink,
            shape = CircleShape,
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add reminder", modifier = Modifier.size(28.dp))
        }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        // Provisional copy — exact wording confirmed at Checkpoint A (Phase 5).
        Text(
            text = "No reminders yet.\nTap + to add one.",
            fontSize = 18.sp,
            color = SoftTheme.colors.soft,
            textAlign = TextAlign.Center,
        )
    }
}
