package com.softreminders.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

// Single light theme built from the Ink/Paper tokens. No DayNight, no dark
// variant, no dynamic color (frozen decision §1).
private val SoftReminderColorScheme = lightColorScheme(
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
)

@Composable
fun SoftReminderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SoftReminderColorScheme,
        content = content,
    )
}
