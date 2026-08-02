package com.softreminders.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softreminders.ui.theme.Ink
import com.softreminders.ui.theme.InkSoft
import com.softreminders.ui.theme.Paper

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
 */
@Composable
fun CycleBar(
    fraction: Float,
    onChange: (Float) -> Unit,
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    fadeAfterCursor: Boolean = false,
    tickAt: Float? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(range) {
                detectTapGestures { pos -> onChange(fractionAt(pos.x, size.width, range)) }
            }
            .pointerInput(range) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onChange(fractionAt(change.position.x, size.width, range))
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

        // Floored, matching the row subtitle's convention: 100% appears only at the end.
        val label = textMeasurer.measure(
            "${(fraction * 100).toInt()}%",
            TextStyle(fontSize = 12.sp, color = InkSoft, fontWeight = FontWeight.Medium),
        )
        drawText(
            label,
            topLeft = Offset(
                (cursorX - label.size.width / 2f).coerceIn(0f, size.width - label.size.width),
                (cy - r - 4.dp.toPx() - label.size.height).coerceAtLeast(0f),
            ),
        )
    }
}

/** Map a touch x to a cycle fraction, respecting the track inset and [range]. */
private fun Density.fractionAt(x: Float, widthPx: Int, range: ClosedFloatingPointRange<Float>): Float {
    val r = CURSOR_R.toPx()
    val trackW = widthPx - 2 * r
    return ((x - r) / trackW).coerceIn(range.start, range.endInclusive)
}
