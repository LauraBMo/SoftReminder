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
 * The exact-timing offer, asked once per widget the user adds.
 *
 * It EXPLAINS before it asks, which the alternative cannot. There is no runtime
 * dialog for this permission — it is a special app access granted only from system
 * settings — so the app's only move is to send the user there. Doing that with no
 * warning would be a jump into Settings out of nowhere; this says why first, and
 * makes the jump the user's own decision.
 *
 * Both buttons settle it. "Allow" opens system settings, and "Not now" — or a tap
 * outside, or Back, which all arrive as onDismissRequest — settles it too, so the
 * offer cannot reappear on every launch and become a nag. Adding a widget again is
 * what brings it back, which is the deliberate re-ask path, and the last line of
 * the body says so: "Not now" otherwise promises a later ask that never comes, so
 * the copy has to define what "now" means rather than leave it implied.
 *
 * Styled to match [DeleteConfirmDialog] on purpose: two dialogs in one app that
 * look different is a worse cost than either choice of look.
 */
@Composable
fun ExactTimingDialog(onAllow: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SoftTheme.colors.page,
        shape = RoundedCornerShape(12.dp),
        title = { Text("Allow exact widget timing?", fontWeight = FontWeight.Bold, color = SoftTheme.colors.text) },
        text = {
            Text(
                "Widget colours can lag up to 30 minutes. Exact timing needs Android's " +
                    "Alarms & reminders permission, granted in Settings.",
                color = SoftTheme.colors.text,
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onAllow() },
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.text),
            ) { Text("Allow") }
        },
        dismissButton = {
            // The parenthetical is ON the dismiss control deliberately: it describes
            // what "Not now" DOES, so it belongs where the choice is made rather than
            // in the body, where it only explains a button the reader may not connect
            // it to. It is kept to five words because a label this long is already at
            // the edge of what a dialog button holds on a phone, and the whole point
            // is that the user can read it before choosing.
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = SoftTheme.colors.soft),
            ) { Text("Not now (ask on new widget)") }
        },
    )
}
