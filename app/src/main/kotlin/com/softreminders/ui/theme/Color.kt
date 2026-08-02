package com.softreminders.ui.theme

import androidx.compose.ui.graphics.Color

// The eight design tokens — the single source of truth for all color.
// Widget tiles and config row tints derive the traffic-light cycle from
// Green/Orange/Red via the color math; Standby is outside that cycle.
val Ink = Color(0xFF2A2724)
val InkSoft = Color(0xFF5A544C)
val Paper = Color(0xFFF6F1E6)
val PaperDeep = Color(0xFFECE5D4)

val Green = Color(0xFFB8CFA3)
val Orange = Color(0xFFEFC788)
val Red = Color(0xFFD97B6C) // "Clay" — pulled away from Orange for a clear overdue state

// Paused/standby rows. Deliberately a desaturated paper-family grey, NOT a
// fourth band: it means "this reminder is not in the cycle at all", so it must
// not read as a stage between green and red. Paused reminders never reach the
// widget, so there is no Band.STANDBY and the sharp 3-band rule is untouched.
val Standby = Color(0xFFCFC9BE)
