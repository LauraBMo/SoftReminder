package com.softreminders.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.softreminders.ui.theme.SoftTheme

/**
 * The one "are you sure" for deleting a reminder. Shared because there are now
 * two ways in — the delete pill on a row and the delete button inside the edit
 * screen — and both must ask the same question the same way.
 */
@Composable
fun DeleteConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SoftTheme.colors.page,
        shape = RoundedCornerShape(12.dp),
        title = { Text("Delete this reminder?", fontWeight = FontWeight.Bold, color = SoftTheme.colors.text) },
        text = { Text("This can’t be undone.", color = SoftTheme.colors.text) },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm() },
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.destructive),
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.soft),
            ) { Text("Cancel") }
        },
    )
}
