package com.softreminders.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.data.Reminder
import com.softreminders.domain.elapsedFraction
import com.softreminders.ui.components.SoftBar
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.InkSoft
import com.softreminders.ui.theme.Paper

/**
 * The single config screen. §3 + Checkpoint A: NO settings gear/sheet, reminders
 * in INSERTION order, full-row tint from each reminder's own threshold, an
 * empty-state message when there are none, and a single tap on a row opens its
 * edit sheet (delete lives inside that sheet — no long-press menu).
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
) {
    val pausedCount = reminders.count { it.isPaused }
    Box(modifier = Modifier.fillMaxSize().background(Paper).statusBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header — no settings icon (§3).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
            ) {
                Text("Soft Reminders", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    // "active" has to mean active now that standby exists.
                    text = "${reminders.size - pausedCount} active" +
                        if (pausedCount > 0) " · $pausedCount paused" else "",
                    fontSize = 15.sp,
                    color = InkSoft,
                )
            }
            HorizontalDivider(color = InkSoft.copy(alpha = 0.5f), thickness = 1.dp)

            if (reminders.isEmpty()) {
                EmptyState(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    // Insertion order — the store/JSON order, no sorting (§3).
                    items(reminders, key = { it.id }) { reminder ->
                        SoftBar(
                            title = reminder.text,
                            // Explicit [now] (not the default arg) so the row
                            // re-tints as the clock moves — see ui/Now.kt.
                            t = reminder.elapsedFraction(now),
                            orangeThreshold = reminder.orangeThreshold,
                            durationMinutes = reminder.durationMinutes,
                            isPaused = reminder.isPaused,
                            signedElapsedMs = reminder.pausedElapsedMs
                                ?: (now - reminder.startTimestamp),
                            onOpen = { onEdit(reminder) },
                            onReset = { onReset(reminder.id) },
                            onPause = { onPause(reminder.id) },
                            onResume = { onResume(reminder.id) },
                            onDelete = { onDelete(reminder.id) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAdd,
            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
            containerColor = Paper,
            contentColor = Ink,
            shape = CircleShape,
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add reminder", modifier = Modifier.size(28.dp))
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
            color = InkSoft,
            textAlign = TextAlign.Center,
        )
    }
}
