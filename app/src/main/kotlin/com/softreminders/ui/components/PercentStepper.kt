package com.softreminders.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.softreminders.ui.theme.Paper
import com.softreminders.ui.theme.SoftTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Diameter of the circle that is DRAWN. */
private val CIRCLE_SIZE = 28.dp

/** The +/- glyph inside it. */
private val GLYPH_SIZE = 16.dp

/** Between the two buttons. */
private val GAP = 12.dp

/** Hold this long before repeating starts, so an ordinary press is one step. */
private const val REPEAT_START_MS = 400L

/** Then one step this often, i.e. ten percent a second. */
private const val REPEAT_EVERY_MS = 100L

/**
 * The -/+ pair that fine-tunes one bar by a single percent, sitting at the end of
 * that bar's own label line. It exists because a 14dp track with a 20dp cursor
 * cannot be dragged onto 90% or 85% with any confidence.
 *
 * Each button is a 28dp circle DRAWN inside an unchanged 48dp CLICKABLE box. The
 * look is small on request; the TARGET deliberately is not, because the
 * pause/delete pills in [SoftBar] are the cautionary case — 39×13dp look and
 * target, still carried over as an unfixed defect. The circles take the page's TEXT
 * colour, with the page itself as the glyph, so they invert with the theme - dark
 * circles with cream glyphs by day, cream circles with dark glyphs at night - and
 * no literal black or white enters the palette.
 *
 * ## Why this does not use `Modifier.clickable`
 *
 * It did, twice, and both versions shipped a runaway repeat to the phone on
 * 2026-09-15: a button would keep stepping after the finger was off it, and then
 * ignore every later tap. Both times the cause was the same shape — the repeat
 * was driven by a press state derived from `clickable`'s interaction source, and
 * when that press was orphaned (no release ever delivered) the loop had nothing
 * to stop it and the click handler stayed suppressed. Wiring `enabled` into the
 * press OR out of it did not help: the orphan is not caused by the range end, and
 * the second report had BOTH buttons stuck.
 *
 * So the press lifecycle is owned here instead. One gesture block sees the press
 * and waits for the release; the repeat runs as a CHILD of that block, and the
 * framework cancels the block — and with it the repeat — whenever the pointer
 * stream ends for any reason, including ones this code cannot see. Cancellation
 * is the guarantee `clickable`'s state could not give: there is no flag left
 * standing to get stuck, because the thing that would set it is dead.
 *
 * The press feedback is the circle lightening while held, rather than a ripple:
 * a ripple comes from the same `clickable` machinery being avoided. Range ends
 * dim and are marked disabled for a screen reader, and pressing at one does
 * nothing because the value is clamped.
 */
@Composable
fun PercentStepper(
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    minusEnabled: Boolean = true,
    plusEnabled: Boolean = true,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton(Icons.Rounded.Remove, "Decrease by 1 percent", minusEnabled, onMinus)
        Spacer(Modifier.width(GAP))
        StepButton(Icons.Rounded.Add, "Increase by 1 percent", plusEnabled, onPlus)
    }
}

@Composable
private fun StepButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val step by rememberUpdatedState(onClick)
    val live by rememberUpdatedState(enabled)
    // True only while the circle is under a finger. Set and cleared inside the
    // press handler, with the clear in a `finally` so cancellation cannot leave
    // the button painted as pressed.
    var held by remember { mutableStateOf(false) }

    Box(
        // 48dp of LAYOUT, so 48dp of target.
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        if (live) {
                            try {
                                held = true
                                step() // the press itself is one step, immediately
                                coroutineScope {
                                    // A child of the press: it cannot outlive it.
                                    val repeat = launch {
                                        delay(REPEAT_START_MS)
                                        while (true) {
                                            step()
                                            delay(REPEAT_EVERY_MS)
                                        }
                                    }
                                    // Suspends until the finger lifts or the gesture
                                    // dies. Either way the repeat is cancelled here,
                                    // and if this whole block is cancelled the child
                                    // goes with it.
                                    tryAwaitRelease()
                                    repeat.cancel()
                                }
                            } finally {
                                held = false
                            }
                        }
                    },
                )
            }
            // Without `clickable` there is no click action at all, which is the
            // defect CycleBar is already carrying — so it is spelled out here.
            .semantics {
                role = Role.Button
                onClick(label = description) { step(); true }
                if (!enabled) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            // 28dp of PAINT, so the button stays clearly the smaller thing.
            modifier = Modifier
                .size(CIRCLE_SIZE)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> SoftTheme.colors.control.copy(alpha = 0.3f) // at the end of its range
                        held -> SoftTheme.colors.control.copy(alpha = 0.72f)    // under the finger
                        else -> SoftTheme.colors.control
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                // The glyph is the paper cream in BOTH themes, because the disc under it is
                // always the darker of the two - Ink by day, a lifted dark at night. So this
                // is a literal rather than a role: it does not invert, it stays cream.
                //
                // ⚠ And it dims with the disabled state. It did not need to while the disc
                // was cream, because a 30% disc still read as "at the end of its range"; on a
                // dark disc that signal is gone, and without this a stepper at a range end
                // would look exactly like one that is not. Her call, 2026-09-26.
                tint = if (enabled) Paper else Paper.copy(alpha = 0.45f),
                modifier = Modifier.size(GLYPH_SIZE),
            )
        }
    }
}
