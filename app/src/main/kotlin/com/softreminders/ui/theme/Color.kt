package com.softreminders.ui.theme

import androidx.compose.ui.graphics.Color

// The design tokens — the single source of truth for all color.
// Widget tiles and config row tints derive the traffic-light cycle from
// Green/Orange/Red via the color math; Standby is outside that cycle.
val Ink = Color(0xFF2A2724)
val InkSoft = Color(0xFF5A544C)
val Paper = Color(0xFFF6F1E6)
val PaperDeep = Color(0xFFECE5D4)

val Green = Color(0xFFB8CFA3)

// The wait state has NO colour of its own, deliberately, and the token that gave
// it one (GreenWaiting, 0xFFA6CFB8, hue 146°) lived here until 2026-09-25. A
// steady-cycle reminder waiting out its slot is Green plus a mark on the widget
// tile — see Band.WAITING for why a fourth colour was retired. Do not re-add one
// without that being reversed first.

val Orange = Color(0xFFEFC788)
val Red = Color(0xFFD97B6C) // "Clay" — pulled away from Orange for a clear overdue state

// Paused/standby rows. Deliberately a desaturated paper-family grey, NOT a band:
// it means "this reminder is not in the cycle at all", so it must not read as a
// stage between green and red. Paused reminders never reach the widget, so there
// is no Band.STANDBY at all. (Band.WAITING is the opposite case: it DOES reach
// the widget, precisely because a waiting reminder has a live tile.)
val Standby = Color(0xFFCFC9BE)

// Destructive text — the edit screen's "delete reminder". Material 3's own error
// red, adopted here as a NAMED token on 2026-09-26 at her request ("keep the brick
// red as before").
//
// It is written down for a reason worth keeping: this colour was already on screen
// for weeks as MaterialTheme.colorScheme.error, which this theme never set, so it
// was arriving through the fallback — a colour in the app that nobody had chosen
// and nothing named. Naming it changes nothing on the screen and makes it
// reviewable, and Theme.kt now points `error` at it so the slot and the token
// cannot disagree.
//
// ⚠ It is NOT interchangeable with Red above. Red is a BAND: it means "this
// reminder is overdue", and it is one of the three colours the whole cycle is told
// apart by. This is text that says a thing is destructive. Keep them apart - that
// is the entire reason both exist.
val Brick = Color(0xFFB3261E)

// ---------------------------------------------------------------------------
// The DARK theme's page-level colours (2026-09-26, rev01's last item).
//
// ⚠ READ THIS BEFORE USING ONE. These are the dark values of the PAGE-LEVEL
// roles, and they are deliberately out of reach of a reminder. A row, a widget
// tile, the CycleBar's cursor and the two round buttons all draw from Ink, Paper
// and the band tokens above, none of which change between themes - so "leave the
// widget and the reminders as they are" is a property of this file rather than a
// rule a later session has to remember. Pointing one of these at a row would
// destroy that, which is why they are named for the THEME and not for a use.
//
// Their roles live in SoftColors (Theme.kt), which the theme provides per
// appearance. Page-level code reads `SoftTheme.colors.page`, not these directly.
//
// DarkText is the CREAM one - it is the text colour used in dark mode, not "dark
// text". Every name here is <the dark theme's> <role>, and the pair that reads
// backwards at a glance is exactly this one.
// ⚠ THE PAGE HAS MOVED TWICE IN ONE DAY, AND THESE VALUES MOVED BOTH TIMES.
// It shipped as #26231F, a near-neutral warm black, and she found the contrast against
// the light pastel bands too harsh: "I do not like the contrast between the dark
// background and the pastel vibrant light green/orange/red". Her own answer was a
// "pastel black" - the palette mixed into the black - and that turned out to be
// measurable rather than a matter of taste, because the shipped page was ALREADY on
// the palette's hue (80.9 degrees against the palette's mean 73.6). So the design space
// was only lightness and chroma, and the page became the palette's hue at L* 18, C* 16.
//
// Then, still not satisfied with the row brightness, and refusing to touch the BANDS
// ("no no, we can not modify rows"), she moved the page again - lighter and less
// tinted: L* 26, C* 8. That is a quarter off the band-on-page glare with not one band
// touched, and it is why the page now reads as a warm grey-brown rather than an olive.
// ⚠ The bands are the one thing that has never moved, deliberately: they are shared
// with the widget and with the colour-blindness work, so the page is the only lever
// that costs nothing structural.
//
// ⚠ The BANDS DID NOT MOVE AT ALL, which is why this cost nothing structurally. The
// widget, the colour-blindness analysis, both sets of guide screenshots and the
// one-band-two-surfaces invariant all survive untouched. What it cost is the delete
// red, 3.56 -> 3.18 -> 2.45 across the two moves. See [DarkBrick].
//
// ⚠ AND IT IS WHY THE THREE VALUES BELOW ARE DERIVED RATHER THAN FIXED. Raising the
// page LOWERS the contrast of everything sitting on it, so the field, the frame and
// the controls are all computed FROM DarkPage. Change this line and those three are
// wrong; the coupling is the thing to know before touching it again.
val DarkPage = Color(0xFF453C32)          // L* 25.9, C* 8.0, hue 75.1
val DarkField = Color(0xFF524A41)         // page + 6 L*, so a field reads brighter
val DarkText = Paper
val DarkSoft = Color(0xFFB5ADA1)          // 4.86:1 - clear of the 4.5 floor, but it was
                                          // 6.29 two page-moves ago, so this is the
                                          // next value a lighter page would break

// 3.12:1 against DarkPage, clearing the 3.0 guidance for a UI boundary. The frame is
// the value whose margin is thinnest, so it is the FIRST thing a page change breaks -
// it has been re-derived twice in one day for exactly that reason.
val DarkFrame = Color(0xFF8F8981)

// The destructive red, in dark. ⚠ NOT a second copy of Brick - the two are not
// interchangeable, and that is the whole reason this exists: Brick measures 1.65:1 on
// this page against the 5.80:1 it holds on the light Paper.
//
// ⚠⚠ THIS IS THE ONE VALUE THE PAGE MOVEMENT HAS COST, and the trade is now SHARP
// rather than comfortable. It holds only 2.45:1 here. On the page before this one it
// was 3.18, and on the first near-black page it was 3.56. The reason is structural and
// worth understanding before "fixing" it:
//
//   A brick red that is LEGIBLE on a page this light and a brick red that stays
//   DISTINCT from the Red band are mutually exclusive here. Every candidate that
//   clears even 3.0 has drifted to within 8.6 dE00 of the Red band, which is the
//   collapse this token exists to prevent; one that clears 4.5 is at 6.8.
//
// So the choice is a quiet destructive red (this, 12.6 dE00 from Red and clearly its
// own colour) or a legible one that IS the Red band. She chose to keep it - "let's try
// keeping it first, we will see" - and the glare it bought is worth recording: the
// bands on the page fell from 8.31/8.78 to 6.42/6.78 without a single band moving.
//
// ⚠ If this is ever lightened to gain legibility, the two reds collapse and the
// distinction naming Brick was for is gone. DarkThemeTest guards that with a distance
// floor, and the reasoning is here rather than only in the commit.
val DarkBrick = Color(0xFFD6453B)

// The fill of a small round control at night - BOTH of them: the +/- steppers, which
// sit on the page, and the row's Reset button, which sits on a reminder. By day the two
// differ (Ink on the page, Paper on a row) because what is behind them differs.
//
// ⚠ What it is NOT is the Ink token. Her instruction was literally "change the
// - + buttons to ink", and taken literally it does not work: Ink on this page is 1.05:1
// and 1.5 dE00 from it, so the disc disappears, leaving two floating cream glyphs - and
// because the disabled state dims the DISC to 30%, a stepper at a range end would have
// looked identical to one that is not. This is that instruction carried out in the
// direction it was pointing: a dark disc, not a cream one, lifted until the button
// exists again, at 6.7 dE00 from the page. Deliberately under the 3.0 a UI boundary is
// asked for, because it is a soft panel rather than a boundary - DarkThemeTest pins
// that it stays PERCEIVABLE, so a page change cannot quietly swallow it.
val DarkControl = Color(0xFF595045)

// ⚠ THE ROW'S RESET DISC, and it is deliberately NOT [DarkPage] - which makes this the
// one value in the theme where the pixels and the intent differ ON PURPOSE.
//
// It shipped as DarkPage, so a reset was literally a hole punched through the row. She
// reported from the phone that it "seems a bit darker or less brownish" than the page.
// It does not: a screencap samples #453C32 at the centre of every disc and #453C32 for
// the page, byte for byte. What she saw is simultaneous contrast - brightness induction
// is stronger for a small patch than for a large field, so a 40dp disc ringed by bright
// pastel is pulled further from its own value than the page is. Her call: "let's correct
// it, visual effect is what matters."
//
// So this is DarkPage with +4 L* and its chroma scaled x1.4, which lands 3.7 dE00 from the
// page: enough for it to READ as the page, not enough to be a colour of its own. Both
// parts of that are the cure for what she described - the lift answers "darker", the
// chroma answers "less brownish". Chosen from a rendered ladder of seven candidates
// (data/disc-correction.png) judged on the phone and at 1:1, because induction is
// screen-dependent and a monitor would have been a different experiment.
//
// ⚠ IT DOES NOT FOLLOW DarkPage AUTOMATICALLY - it is a literal. If the page moves again
// this has to be re-derived the same way: the page's own Lab, +4 L*, chroma x1.4.
// DarkThemeTest pins the SIZE of the lift, so a later session can neither "fix" it back
// to the page - undoing the correction - nor let it drift into being its own colour.
val DarkRowControl = Color(0xFF514436)
