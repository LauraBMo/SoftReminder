package com.softreminders.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.InkSoft
import com.softreminders.ui.theme.Paper

/**
 * The one "are you sure" for deleting a reminder. Shared because there are now
 * two ways in — the delete pill on a row and the delete button inside the edit
 * sheet — and both must ask the same question the same way.
 */
@Composable
fun DeleteConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Paper,
        shape = RoundedCornerShape(12.dp),
        title = { Text("Delete this reminder?", fontWeight = FontWeight.Bold, color = Ink) },
        text = { Text("This can’t be undone.", color = Ink) },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm() },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = InkSoft),
            ) { Text("Cancel") }
        },
    )
}
