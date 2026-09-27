# SoftReminder - User Guide

SoftReminder is a home-screen widget + small app for tracking cycles that repeat on their own schedule: take a pill every 8 hours, water a plant every 3 days, stretch your legs every 45 minutes. Each reminder is a bar that fills up and changes colour as its cycle runs - green while it's fresh, orange once it's due soon, red once it's overdue - and a tap resets it.

No accounts, no notifications, no internet permission. Everything lives on your phone.

---

## 1. Installing

SoftReminder isn't on the Play Store - you install the APK file directly
("sideloading"). This is safe for an app you got from someone you trust, but
Android will warn you about it because it doesn't recognize the source.

1. Get the `app-debug.apk` file onto your phone (e.g. as a link, or copied
   over).
2. Tap the file to open it.
3. Android will say *"For your security, your phone is not allowed to
   install unknown apps from this source."* Tap **Settings**, then turn on
   **Allow from this source** for whichever app you opened the file with
   (Files, Chrome, Messages…).
4. Go back and tap the file again → **Install**.
5. Open SoftReminder once from the app drawer to set it up.

*(Screenshot pending - this dialog only appears on a genuine unknown-source install; `adb install` bypasses it, so it couldn't be captured with the rest of these. Grab it next time you install the APK on a fresh device.)*

### Adding the widget to your home screen

The app is really just the *editor*; day to day you'll look at the widget.

1. Long-press an empty spot on your home screen.
2. Tap **Widgets**.
3. Find **SoftReminder** in the list and drag it onto your home screen.
4. Resize it by dragging its corners - it adapts: a tall thin widget shows a
   single column, a wide short one shows a single row, a square one shows a
   grid. It can show up to 16 reminders at once.

### The one question the app asks

The first time you open the app after adding a widget, it asks whether it may use
Android's **Alarms & reminders** access. This is optional, and the app works
either way.

- **Allow** opens your phone's settings screen for that access. Android gives an
  app no way to ask for it directly, so that screen is the only place it can be
  granted.
- **Not now (ask on new widget)** leaves it alone, and the app will not raise it
  again on its own. To change your mind later, remove the widget and add it
  again, or find the setting yourself under Apps → SoftReminder.

![The "Allow exact widget timing?" dialog](docs/screenshots/exact-timing-dialog.png)

What it is for: without it, a reminder's colour change arrives whenever Android
next gets round to waking the app, which can be up to about 30 minutes late.
With it, colour changes arrive within a minute or two of when they are due. On
Android 11 and older there is no such access to grant and nothing is asked -
those phones apply it by default.

*(Screenshots pending - these need long-pressing and drag-resizing your actual placed widget, which I held off automating since a misfire could rearrange your real home screen. Happy to do it if you want to hand me the phone for a moment, or grab these two yourself.)*

---

## 2. The basic idea: a reminder is a cycle

Every reminder has:

- a **title** ("Take pill", "Water plants"),
- a **cycle length** (how long it takes to go from fresh to due - "8 h",
  "3 days"),
- a moment it **turns orange** (a warning before it's fully due - e.g. "turn
  orange at 7 h" of an 8 h cycle),
- and a **reset**, which is what you tap once you've actually done the thing
  ("took the pill", "watered the plant").

### The three colours

| Colour | Meaning |
|---|---|
| 🟢 Green | fresh - nothing to do yet |
| 🟠 Orange | getting close - the reminder is nearing its cycle length |
| 🔴 Red | due / overdue |

The colour change is a hard **snap**, not a fade - a tile is fully green
right up until the exact orange moment, and fully orange right up until the
cycle completes.

*(Screenshot pending - the earlier capture showed your real home screen apps/wallpaper behind the widget, so it was deleted. Needs a retake, ideally cropped tight to just the widget.)*

---

## 3. Adding a reminder

Tap the **+** button on the main screen (not the widget) to open the *New
Reminder* sheet.

![New Reminder sheet, blank](docs/screenshots/add-sheet-empty.png)

- **✕** (top-left) cancels, **✓** (top-right) saves - both sit at the top of
  the sheet so you never have to scroll down to find them.
- **Title** - up to 24 characters.
- **Cycle length** - type a number and pick a unit: minutes, hours, days, or
  weeks.
- **On reset** - two options, explained in [§5](#5-two-kinds-of-reset-start-fresh-vs-steady-cycle):
  *start fresh* or *steady cycle*.
- **Turn orange at** - a bar shaped like the whole cycle: green up to the
  point you set, orange after it. Drag the marker to choose when the warning
  colour kicks in. The percentage shown is exactly where that point falls in
  the cycle.
- **Elapsed** - same kind of bar, showing how far into the cycle the
  reminder already is right now. On a brand-new reminder this starts at 0.
  You'd move this if you're *adding* a reminder for something you already
  did partway through its cycle (e.g. "I took this pill 2 hours ago, not
  right now").

![New Reminder sheet filled in, with both cycle bars set](docs/screenshots/add-sheet-filled.png)

Tap **✓** to save. It appears immediately in the list and on the widget.

---

## 4. Reading a reminder in the list

Each row in the app (not the widget) shows:

```
Take pill                          [🟢/🟠/🔴 background]
[⏸] [🗑]              42% of 8 h                    ⭘
```

- The row's **background colour** is the live band (green/orange/red).
- The percentage is how far through the current cycle it is.
- **⏸** pauses the reminder (see below).
- **🗑** deletes it, after confirming.
- The big circle on the right is the frequent action: **Reset** while
  running, **Reactivate** while paused.

Tapping the row body (not the icons) opens it for editing.

![Main list with reminders in different bands](docs/screenshots/home-list.png)

---

## 5. Two kinds of reset: "start fresh" vs "steady cycle"

When you tap Reset (or the reset icon on the widget), what happens next
depends on a setting you pick when creating or editing the reminder - the
**on reset** chips in the Add/Edit sheet.

![The "start fresh" / "steady cycle" chip pair](docs/screenshots/add-sheet-on-reset.png)

### Start fresh (the default)

Reset always restarts the cycle from right now - you did the thing *this
moment*, so the clock zeroes and starts counting up from 0 again. Good for
things with no fixed rhythm: watering a plant "whenever it looks dry",
exercising "whenever you get to it".

### Steady cycle

Made for things on a strict schedule, like medicine - "every 8 hours,
starting from a fixed time of day, no drifting." Instead of restarting from
the exact second you tap Reset, a steady-cycle reset snaps to the *next slot
on the grid*:

- **You reset a bit early** (say, 20 minutes before the 8-hour mark): the
  reminder doesn't restart from now - it waits out the remaining 20 minutes
  and *then* starts the next cycle. Until that moment arrives the row stays
  **green**, reading something like **"starts in 20 min · 8 hours cycle"**,
  and its widget tile carries a small **check** in the corner - green says
  there is nothing to do yet, the check says this dose is already logged.
- **You reset a bit late** (say, 15 minutes after it turned red): the 15
  minutes of lateness carries forward as if the new cycle already started -
  it doesn't wait, and it doesn't punish you for the delay either.
- **You forget for a long time** (miss several 8-hour slots entirely): the
  reminder doesn't try to make you "catch up" on the missed slots - it just
  picks up on the current one, counting from now, as if you'd never missed
  it.
- **Tapping reset again while it's already waiting** does nothing - this
  stops an accidental double-tap from skipping an entire extra cycle.

The idea: small errors in *when exactly* you tap reset never accumulate, so
"every 8 hours" stays anchored to a real clock instead of slowly drifting
later and later, day after day.

> ⚠ Pausing a steady-cycle reminder does shift its grid - resuming picks up
> from the moment you resume, not from where the original schedule would
> have been. That's deliberate: if life interrupted the rhythm, the new
> rhythm restarts from when you actually came back to it.

![A steady-cycle row mid-wait, reading "starts in ... · 8 hours..."](docs/screenshots/row-starts-in.png)

---

## 6. Pausing

Tap **⏸** on a row to pause it. A paused reminder:

- turns grey ("standby") in the list,
- **disappears from the widget entirely** - it doesn't take up a tile,
- freezes its progress exactly where it was,
- shows **⏸ Reactivate** instead of Reset.

Tap **Reactivate** to pick up exactly where it left off - not from 0%, and
not from the wall-clock time as if it had kept running while paused.

Editing a paused reminder (tapping its row) keeps it paused; nothing about
opening the edit sheet restarts it.

![A paused row, grey, with the Reactivate button](docs/screenshots/row-paused.png)

---

## 7. Editing a reminder

Tap anywhere on a row's body to reopen the same sheet used for adding, now
pre-filled. Everything is editable: title, cycle length, the orange point,
the on-reset kind, and - carefully - the elapsed position.

**Important:** if you *don't* touch the elapsed bar, saving does **not**
rewind or fast-forward the reminder - it keeps running exactly as if you'd
never opened the sheet, even if you left it open for a while before saving.
Only drag the elapsed bar if you actually want to correct its position (for
example, to restore it after an accidental reset).

To delete, scroll to the bottom of the edit sheet and tap **delete
reminder** - you'll be asked to confirm.

![Edit sheet on an existing reminder, scrolled to show "delete reminder"](docs/screenshots/edit-sheet.png)

---

## 8. Using the widget day to day

The widget shows one tile per active (non-paused) reminder, coloured by its
current band.

- **Tap a tile** to reset that one reminder (start fresh or steady cycle,
  per its own setting) - this is instant, no loading.
- **Tap anywhere else on the widget** (the background, not a tile) to open
  the app.
- Colours update on their own as time passes - you don't need to open the
  app or tap anything for green → orange → red to happen. This can lag by
  up to about 30 minutes in the worst case (Android limits how often
  background apps are allowed to wake up); it's not instant like a live
  clock, but it doesn't need you to do anything either.
- **A waiting steady-cycle reminder** (see §5) shows a small **check** in the
  corner of its tile. Its next cycle hasn't begun yet, so the tile is green
  exactly like a fresh one - the check is the only thing telling them apart,
  because a tile has no room for the "starts in ..." line the list shows.

*(Screenshot pending - same reason as above: needs retaking without your real home screen visible.)*

---

## 9. Troubleshooting

**A tile looks frozen / wrong colour for a long time.**
Tap the widget background to open the app - this always shows the true,
live state. Opening the app also nudges the widget to repaint.

**A check mark is still on a tile after the cycle restarted.**
The tile repaints on Android's next background wake-up, so it can lag the true
time by up to about 30 minutes; the list inside the app is always exact. Open
the app and go back to your home screen - that alone repaints it.

**The widget stopped updating after I changed something about the widget
itself** (moved it, resized it oddly, or it's from before an app update).
Remove the widget from the home screen and add it again from the widget
picker. This resets its internal identity; nothing about your saved
reminders is lost - they live in the app, not the widget.

**I deleted a reminder by accident.**
There's no undo - recreate it with Add. This is also why delete always asks
for confirmation first.

**A reminder is 1 second off / rounds oddly.**
Durations under a minute round for display purposes only; the underlying
timing is exact to the millisecond.

---

## Screenshot status

8 of 13 captured, in `docs/screenshots/`, using two throwaway demo reminders
("Take pills", "Water plants" - plus a couple of short-lived ones just to
show the orange/red bands) created and deleted via adb automation, with your
5 real reminders backed up beforehand and restored byte-for-byte afterward
(`.local-backups/`, gitignored). Paused here at your request - resume
whenever.

Still outstanding:

1. `install-prompt.png` - the Android "install unknown apps" permission
   dialog. Can't be captured via `adb install` (it bypasses this dialog
   entirely) - needs a genuine sideload on a device that doesn't already
   trust the install source.
2. `widget-picker.png` - long-press home screen → Widgets → SoftReminder
   listed.
3. `widget-resize.png` - mid-drag resizing the placed widget.
4. `widget-three-colours.png` and `widget-grid.png` - captured once but
   deleted: both showed your real home screen apps/wallpaper behind the
   widget. Retake needs a tight crop on just the widget itself, not a full
   home-screen screenshot.
`exact-timing-dialog.png` was the fifth and is captured (2026-09-25), now shown
in section 1. It needed no automation - just a widget add, an app start, and a
screenshot while the dialog was up.

⚠ One correction worth carrying forward: that entry used to claim it "needs no
demo data", and that was wrong. The dialog is modal, so the real reminder list
sat visible behind it in the frame. The published image is cropped inside the
dialog card, which carries no reminder names. Any future capture of an overlaid
surface needs that same tight crop.

2 and 3 need long-pressing and drag-resizing your actual placed widget on
your real home screen - held off automating those since a misfire could
rearrange your layout. Happy to do them if you hand me the phone, or grab
them yourself.
