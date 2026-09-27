package com.softreminders.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.Paper
import com.softreminders.ui.theme.SoftTheme

/** Cursor radius; also the track's horizontal inset so the cursor never clips. */
private val CURSOR_R = 10.dp
private val BAR_H = 14.dp

/**
 * A slider drawn as a graph of the reminder's whole cycle. The full track is
 * 0..100% of the cycle, painted with the sharp band colours themselves, and
 * the cursor's position IS the value — so setting a value and reading the
 * cycle become the same picture. The floored percentage rides above the
 * cursor, which is what lets the text label above the bar speak in time
 * units alone.
 *
 * [segments] paints the track: (endFraction, color) pairs in order, each
 * colour running from the previous boundary to its own. [range] confines
 * where the cursor may SIT without shrinking the track (the threshold bar
 * clamps to 0.30..0.95 of a full-cycle track). [fadeAfterCursor] washes the
 * region past the cursor toward Paper — vivid means already spent, faded
 * still to come. [tickAt] draws a thin ink mark (the elapsed bar shows where
 * orange will begin).
 *
 * [onInteract] fires once the gesture has FINISHED — on tap-up, and at the end
 * of a drag. It exists so the caller can fold the keyboard ("touching the bar is
 * touching outside the text field"), and the timing is deliberate: the bar
 * consumes its own pointer events, so a root-level tap handler never sees them,
 * and folding the keyboard on the way DOWN would resize the window mid-gesture —
 * the bar would slide out from under the finger and the value committed would be
 * the one aimed at after the shift, not the one the user pointed at.
 *
 * ## Accessibility
 *
 * A Canvas with pointer handlers is invisible to a screen reader, and so is the
 * percentage drawn into it — the whole control used to be nothing but a picture.
 * [label] names it (without one, two bars read identically), [stateDescription]
 * carries [barPercentLabel]'s value so the SPOKEN percentage and the DRAWN one
 * cannot disagree, and [setProgress] makes it adjustable, which is the only way
 * to move it coarsely: the +/- steppers next to it step one percent at a time,
 * so 30% to 85% is 55 presses.
 *
 * The step size of an adjustment comes from the platform, not from here. And one
 * limit is accepted: on the elapsed bar a steady-cycle reminder waiting out its
 * slot sits at 0 with the negative position in the LABEL ("starts in 30 min"),
 * so a screen reader hears "0 percent" while the drawn label tells the truth.
 */
@Composable
fun CycleBar(
    fraction: Float,
    onChange: (Float) -> Unit,
    label: String,
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    fadeAfterCursor: Boolean = false,
    tickAt: Float? = null,
    onInteract: () -> Unit = {},
) {
    val textMeasurer = rememberTextMeasurer()
    // Read HERE and not inside the Canvas: the draw scope is not @Composable, so a
    // CompositionLocal cannot be read there at all. Note this is the ONLY themed
    // colour in this file - the cursor disc, its ring, the ink tick and the fade past
    // the cursor are the shipped Paper/Ink in BOTH themes, which her call of
    // 2026-09-26 settled and DarkThemeTest pins.
    val labelColor = SoftTheme.colors.soft
    // Held in state so the gesture blocks below can call the CURRENT callback:
    // they are keyed on [range] alone, and re-keying them on a callback that is a
    // fresh lambda every recomposition would tear down an in-flight gesture.
    val interact by rememberUpdatedState(onInteract)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(range) {
                detectTapGestures { pos ->
                    onChange(fractionAt(pos.x, size.width, range))
                    interact()
                }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures(
                    onDragEnd = { interact() },
                ) { change, _ ->
                    change.consume()
                    onChange(fractionAt(change.position.x, size.width, range))
                }
            }
            .semantics {
                contentDescription = label
                stateDescription = barPercentLabel(fraction)
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, range)
                setProgress { target ->
                    // Clamped to the same [range] the touch path is, so a screen
                    // reader and a finger cannot land on different values.
                    onChange(target.coerceIn(range.start, range.endInclusive))
                    true
                }
            },
    ) {
        val r = CURSOR_R.toPx()
        val barH = BAR_H.toPx()
        val trackW = size.width - 2 * r
        val cy = size.height - r - 2.dp.toPx()
        val barTop = cy - barH / 2
        val cursorX = r + fraction.coerceIn(0f, 1f) * trackW

        val trackPath = Path().apply {
            addRoundRect(RoundRect(r, barTop, r + trackW, barTop + barH, CornerRadius(barH / 2)))
        }
        clipPath(trackPath) {
            var start = 0f
            for ((end, color) in segments) {
                drawRect(
                    color = color,
                    topLeft = Offset(r + start * trackW, barTop),
                    size = Size((end - start).coerceAtLeast(0f) * trackW, barH),
                )
                start = end
            }
            if (fadeAfterCursor) {
                drawRect(
                    color = Paper.copy(alpha = 0.6f),
                    topLeft = Offset(cursorX, barTop),
                    size = Size(r + trackW - cursorX, barH),
                )
            }
        }

        if (tickAt != null) {
            val tx = r + tickAt.coerceIn(0f, 1f) * trackW
            drawLine(
                color = Ink,
                start = Offset(tx, barTop - 3.dp.toPx()),
                end = Offset(tx, barTop + barH + 3.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
        }

        drawCircle(Paper, radius = r, center = Offset(cursorX, cy))
        drawCircle(Ink, radius = r - 1.dp.toPx(), center = Offset(cursorX, cy), style = Stroke(2.dp.toPx()))

        // Floored, matching the row subtitle's convention: 100% appears only at the
        // end. The SAME function feeds the spoken value above, so the number a
        // screen reader announces and the number painted here cannot disagree.
        val percentText = textMeasurer.measure(
            barPercentLabel(fraction),
            TextStyle(fontSize = 12.sp, color = labelColor, fontWeight = FontWeight.Medium),
        )
        drawText(
            percentText,
            topLeft = Offset(
                (cursorX - percentText.size.width / 2f).coerceIn(0f, size.width - percentText.size.width),
                (cy - r - 4.dp.toPx() - percentText.size.height).coerceAtLeast(0f),
            ),
        )
    }
}

/**
 * The percentage this bar draws AND speaks: multiplied and then truncated, so
 * 100% appears only at the very end - the part that matters, since rounding once
 * showed 100% while the band was still orange. Nothing below exactly 1f prints
 * it, `1f.nextDown()` included, which is pinned by test.
 *
 * Doing the multiply in Float has a useful side effect: whole percents land on
 * themselves. 0.95f is 0.94999998, whose product 94.9999988 is not a Float and so
 * rounds to 95.0 before the truncation - the bar agrees with the stepper whose
 * label says it just moved to 95. The same expression in Double would print "94%"
 * there and "28%" for 0.29f, contradicting the button that had just been pressed.
 * That trap is why the tests pin these particular values.
 *
 * One home for the rule, because a drawn number and a spoken one that disagree is
 * precisely what a screen-reader user cannot check for themselves.
 */
fun barPercentLabel(fraction: Float): String = "${(fraction * 100f).toInt()}%"

/** Map a touch x to a cycle fraction, respecting the track inset and [range]. */
private fun Density.fractionAt(x: Float, widthPx: Int, range: ClosedFloatingPointRange<Float>): Float {
    val r = CURSOR_R.toPx()
    val trackW = widthPx - 2 * r
    return ((x - r) / trackW).coerceIn(range.start, range.endInclusive)
}
