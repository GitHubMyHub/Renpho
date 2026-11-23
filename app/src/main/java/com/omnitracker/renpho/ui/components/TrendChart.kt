package com.omnitracker.renpho.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.omnitracker.renpho.ui.theme.RenphoTheme
import kotlin.math.abs
import kotlin.math.max

@Immutable
data class ChartPoint(val epochMillis: Long, val value: Float)

private val LeftPad = 44.dp
private val RightPad = 8.dp
private val TopPad = 8.dp
private val BottomPad = 20.dp

/** Smallest visible window: 1 hour, or 1 % of the full range, whichever is larger. */
private const val MIN_WINDOW_MILLIS = 3_600_000L
private const val MIN_WINDOW_FRACTION = 0.01f

/**
 * Interactive time-based line chart. Points must be sorted by time (oldest first).
 *
 * Gestures:
 * - Pinch with two fingers to zoom the time axis, drag with two fingers to pan.
 * - Tap or drag horizontally with one finger to select the nearest data point.
 * - Double-tap to reset zoom and clear the selection.
 * - Vertical one-finger drags are passed on to the parent (e.g. a scrolling list).
 */
@Composable
fun TrendChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    goal: Float? = null,
    formatValue: (Float) -> String = { "%.1f".format(it) },
    formatAxisDate: (Long) -> String = { "" },
    formatSelectedValue: (Float) -> String = formatValue,
    formatSelectedDate: (Long) -> String = formatAxisDate,
    contentDescription: String = "",
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val goalColor = MaterialTheme.colorScheme.tertiary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val tooltipBg = MaterialTheme.colorScheme.inverseSurface
    val tooltipFg = MaterialTheme.colorScheme.inverseOnSurface
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val tooltipValueStyle = MaterialTheme.typography.labelLarge.copy(color = tooltipFg, fontWeight = FontWeight.SemiBold)
    val tooltipDateStyle = MaterialTheme.typography.labelSmall.copy(color = tooltipFg)
    val textMeasurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current

    // Viewport as fractions of the full time range [t0, t1]. Reset whenever the data changes.
    var viewStart by remember(points) { mutableFloatStateOf(0f) }
    var viewSpan by remember(points) { mutableFloatStateOf(1f) }
    var selected by remember(points) { mutableStateOf<Int?>(null) }

    val t0 = points.firstOrNull()?.epochMillis ?: 0L
    val t1 = points.lastOrNull()?.epochMillis ?: 0L
    val totalSpan = (t1 - t0).coerceAtLeast(1L)
    val canZoom = points.size > 1
    val minSpan = if (canZoom) {
        max(MIN_WINDOW_FRACTION, MIN_WINDOW_MILLIS.toFloat() / totalSpan).coerceAtMost(1f)
    } else 1f

    fun fractionOf(t: Long): Float = (t - t0).toFloat() / totalSpan

    // Y bounds follow the visible points; the goal is included only when fully zoomed out.
    val isZoomed = viewSpan < 0.999f
    val targetBounds = remember(points, goal, viewStart, viewSpan) {
        val visible = points.filter {
            val f = fractionOf(it.epochMillis)
            f >= viewStart && f <= viewStart + viewSpan
        }.ifEmpty { points }
        val values = visible.map { it.value } + (if (!isZoomed) listOfNotNull(goal) else emptyList())
        if (values.isEmpty()) 0f to 1f else {
            val lo = values.min()
            val hi = values.max()
            val pad = max((hi - lo) * 0.15f, 0.5f)
            (lo - pad) to (hi + pad)
        }
    }
    val minV by animateFloatAsState(targetBounds.first, label = "chartMin")
    val maxV by animateFloatAsState(targetBounds.second, label = "chartMax")

    val currentPoints by rememberUpdatedState(points)
    val selectedState = selected?.let { points.getOrNull(it) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(200.dp)
            .semantics {
                this.contentDescription = contentDescription
                if (selectedState != null) {
                    stateDescription = "${formatSelectedValue(selectedState.value)}, ${formatSelectedDate(selectedState.epochMillis)}"
                }
            }
            .pointerInput(points, canZoom, minSpan) {
                val leftPx = LeftPad.toPx()
                val rightPx = RightPad.toPx()
                var lastTapUptime = 0L
                var lastTapPos = Offset.Zero

                fun chartW() = (size.width - leftPx - rightPx).coerceAtLeast(1f)

                fun xOf(t: Long): Float =
                    if (!canZoom) leftPx + chartW() / 2
                    else leftPx + (fractionOf(t) - viewStart) / viewSpan * chartW()

                fun nearestIndex(px: Float): Int? {
                    val pts = currentPoints
                    if (pts.isEmpty()) return null
                    var best = -1
                    var bestDist = Float.MAX_VALUE
                    pts.forEachIndexed { i, p ->
                        val x = xOf(p.epochMillis)
                        if (x < leftPx - 1f || x > size.width - rightPx + 1f) return@forEachIndexed
                        val d = abs(x - px)
                        if (d < bestDist) { bestDist = d; best = i }
                    }
                    return best.takeIf { it >= 0 }
                }

                fun select(px: Float) {
                    val idx = nearestIndex(px)
                    if (idx != null && idx != selected) {
                        selected = idx
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 0 = undecided, 1 = scrubbing, 2 = pinch/pan, 3 = handed to parent
                    var mode = 0
                    var drag = Offset.Zero
                    val slop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) break

                        if (pressed >= 2 && mode != 3) {
                            mode = 2
                            if (canZoom) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroidX = event.calculateCentroid().x
                                val w = chartW()
                                val anchorRel = ((centroidX - leftPx) / w).coerceIn(0f, 1f)
                                val anchor = viewStart + anchorRel * viewSpan
                                val newSpan = (viewSpan / zoom).coerceIn(minSpan, 1f)
                                val newStart = anchor - anchorRel * newSpan - pan.x / w * newSpan
                                viewSpan = newSpan
                                viewStart = newStart.coerceIn(0f, 1f - newSpan)
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        val change = event.changes.firstOrNull { it.id == down.id && it.pressed }
                            ?: event.changes.first { it.pressed }
                        when (mode) {
                            0 -> {
                                drag += change.positionChange()
                                if (abs(drag.x) > slop && abs(drag.x) >= abs(drag.y)) {
                                    mode = 1
                                    select(change.position.x)
                                    change.consume()
                                } else if (abs(drag.y) > slop) {
                                    mode = 3 // vertical: let the list scroll
                                }
                            }
                            1 -> {
                                select(change.position.x)
                                change.consume()
                            }
                        }
                    }

                    if (mode == 0) {
                        val isDoubleTap = down.uptimeMillis - lastTapUptime < viewConfiguration.doubleTapTimeoutMillis &&
                            (down.position - lastTapPos).getDistance() < slop * 4
                        if (isDoubleTap) {
                            viewStart = 0f
                            viewSpan = 1f
                            selected = null
                            lastTapUptime = 0L
                        } else {
                            val idx = nearestIndex(down.position.x)
                            selected = if (idx == selected) null else idx
                            lastTapUptime = down.uptimeMillis
                            lastTapPos = down.position
                        }
                    }
                }
            },
    ) {
        if (points.isEmpty()) return@Canvas
        val leftPx = LeftPad.toPx()
        val rightPx = RightPad.toPx()
        val topPx = TopPad.toPx()
        val bottomPx = BottomPad.toPx()
        val chartW = size.width - leftPx - rightPx
        val chartH = size.height - topPx - bottomPx
        val range = (maxV - minV).takeIf { it > 0f } ?: 1f

        fun x(t: Long) = if (!canZoom) leftPx + chartW / 2 else leftPx + (fractionOf(t) - viewStart) / viewSpan * chartW
        fun y(v: Float) = topPx + (1f - (v - minV) / range) * chartH

        // Horizontal grid + labels
        for (i in 0..3) {
            val v = minV + range * i / 3f
            val yy = y(v)
            drawLine(gridColor, Offset(leftPx, yy), Offset(size.width - rightPx, yy), strokeWidth = 1f)
            val layout = textMeasurer.measure(formatValue(v), labelStyle)
            drawText(layout, topLeft = Offset(leftPx - layout.size.width - 6.dp.toPx(), yy - layout.size.height / 2))
        }

        val offsets = points.map { Offset(x(it.epochMillis), y(it.value)) }
        val visibleCount = offsets.count { it.x >= leftPx - 1f && it.x <= size.width - rightPx + 1f }

        clipRect(left = leftPx, top = 0f, right = size.width - rightPx, bottom = topPx + chartH) {
            goal?.let {
                val gy = y(it)
                drawLine(
                    goalColor, Offset(leftPx, gy), Offset(size.width - rightPx, gy),
                    strokeWidth = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                )
            }

            if (offsets.size > 1) {
                val line = Path().apply {
                    moveTo(offsets.first().x, offsets.first().y)
                    offsets.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val fill = Path().apply {
                    addPath(line)
                    lineTo(offsets.last().x, topPx + chartH)
                    lineTo(offsets.first().x, topPx + chartH)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.25f), lineColor.copy(alpha = 0f))))
                drawPath(
                    line, lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
            if (visibleCount <= 60) {
                offsets.forEach { drawCircle(lineColor, radius = 3.5.dp.toPx(), center = it) }
            }
        }

        // X labels for the visible window
        if (canZoom) {
            val startT = t0 + (viewStart * totalSpan).toLong()
            val endT = t0 + ((viewStart + viewSpan) * totalSpan).toLong()
            val startLabel = textMeasurer.measure(formatAxisDate(startT), labelStyle)
            val endLabel = textMeasurer.measure(formatAxisDate(endT), labelStyle)
            drawText(startLabel, topLeft = Offset(leftPx, size.height - startLabel.size.height))
            drawText(endLabel, topLeft = Offset(size.width - rightPx - endLabel.size.width, size.height - endLabel.size.height))
        } else {
            val l = textMeasurer.measure(formatAxisDate(t0), labelStyle)
            drawText(l, topLeft = Offset(leftPx + chartW / 2 - l.size.width / 2, size.height - l.size.height))
        }

        // Selection: guide line, highlighted point, tooltip
        val sel = selected?.let { offsets.getOrNull(it) }
        val selPoint = selectedState
        if (sel != null && selPoint != null && sel.x >= leftPx - 1f && sel.x <= size.width - rightPx + 1f) {
            drawLine(
                lineColor.copy(alpha = 0.5f), Offset(sel.x, topPx), Offset(sel.x, topPx + chartH),
                strokeWidth = 1.dp.toPx(),
            )
            drawCircle(surfaceColor, radius = 7.dp.toPx(), center = sel)
            drawCircle(lineColor, radius = 5.dp.toPx(), center = sel)

            val valueLayout = textMeasurer.measure(formatSelectedValue(selPoint.value), tooltipValueStyle)
            val dateLayout = textMeasurer.measure(formatSelectedDate(selPoint.epochMillis), tooltipDateStyle)
            val padH = 8.dp.toPx()
            val padV = 6.dp.toPx()
            val gap = 10.dp.toPx()
            val boxW = max(valueLayout.size.width, dateLayout.size.width) + padH * 2
            val boxH = valueLayout.size.height + dateLayout.size.height + padV * 2
            val boxX = (sel.x - boxW / 2).coerceIn(0f, (size.width - boxW).coerceAtLeast(0f))
            val boxY = if (sel.y - gap - boxH >= 0f) sel.y - gap - boxH else sel.y + gap
            drawRoundRect(
                tooltipBg, topLeft = Offset(boxX, boxY), size = Size(boxW, boxH),
                cornerRadius = CornerRadius(8.dp.toPx()),
            )
            drawText(valueLayout, topLeft = Offset(boxX + padH, boxY + padV))
            drawText(dateLayout, topLeft = Offset(boxX + padH, boxY + padV + valueLayout.size.height))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TrendChartPreview() {
    RenphoTheme {
        TrendChart(
            points = listOf(80f, 79.6f, 79.9f, 79.1f, 78.7f, 78.9f, 78.2f)
                .mapIndexed { i, v -> ChartPoint(i * 86_400_000L, v) },
            goal = 76f,
            formatAxisDate = { "${it / 86_400_000L + 1} Nov" },
        )
    }
}
