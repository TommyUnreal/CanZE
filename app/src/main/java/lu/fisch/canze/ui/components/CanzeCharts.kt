package lu.fisch.canze.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import lu.fisch.canze.R
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Serializable
data class ChartPoint(
    val timestampMs: Long,
    val value: Double
)

data class ChartSeries(
    val label: String,
    val points: List<ChartPoint>,
    val color: Color,
    val unit: String = "",
    val yMin: Double? = null,
    val yMax: Double? = null,
    val decimals: Int = 1
)

private fun formatChartTime(tsMs: Long, showSeconds: Boolean): String {
    if (tsMs <= 0L) return "--"
    val pattern = if (showSeconds) "HH:mm:ss" else "HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(tsMs))
}

private fun formatTickValue(value: Double, decimals: Int, unit: String): String {
    val num = if (decimals <= 0) {
        String.format(Locale.US, "%.0f", value)
    } else {
        String.format(Locale.US, "%.${decimals}f", value)
    }
    return if (unit.isNotBlank()) "$num${if (unit.startsWith(" ") || unit == "%") unit else " $unit"}" else num
}

private fun findNearestPoint(points: List<ChartPoint>, targetTs: Long): ChartPoint? {
    if (points.isEmpty()) return null
    var lo = 0
    var hi = points.size - 1
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (points[mid].timestampMs < targetTs) {
            lo = mid + 1
        } else {
            hi = mid
        }
    }
    if (lo == 0) return points[0]
    val prev = points[lo - 1]
    val curr = points[lo]
    return if (abs(prev.timestampMs - targetTs) <= abs(curr.timestampMs - targetTs)) prev else curr
}

private data class AxisRange(val min: Double, val max: Double) {
    val span: Double get() = (max - min).takeIf { it > 0.0001 } ?: 1.0
    val mid: Double get() = (min + max) / 2.0
}

private fun computeSeriesRange(s: ChartSeries, fallbackValues: List<Double>): AxisRange {
    val pts = s.points.map { it.value }.filter { !it.isNaN() && it.isFinite() }
    val source = if (pts.isNotEmpty()) pts else fallbackValues
    val rawMin = s.yMin ?: source.minOrNull() ?: 0.0
    val rawMax = s.yMax ?: source.maxOrNull() ?: 1.0
    return if (rawMax - rawMin < 0.0001) {
        AxisRange(rawMin - 0.5, rawMax + 0.5)
    } else {
        AxisRange(rawMin, rawMax)
    }
}

/**
 * Clean, zero-dependency, interactive OEM line chart drawn on Compose Canvas.
 * Features labeled Y-axes (single or dual), X-axis timestamps, and tap/drag
 * crosshair inspection on all curves.
 */
@Composable
fun CanzeLineChart(
    title: String,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    heightDp: Int = 140,
    compact: Boolean = false,
    dualAxis: Boolean = series.size == 2 && series[0].unit.trim() != series[1].unit.trim(),
    leftAxisLabels: List<String>? = null,
    rightAxisLabels: List<String>? = null,
    subtitle: String? = null
) {
    val colors = CanzeTokens.colors
    val gridColor = colors.borderSubtle
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val markerBorderColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    val validSeries = remember(series) {
        series.map { s ->
            s.copy(
                points = s.points
                    .filter { !it.value.isNaN() && it.value.isFinite() && it.timestampMs >= 0L }
                    .sortedBy { it.timestampMs }
            )
        }
    }

    val allPoints = remember(validSeries) { validSeries.flatMap { it.points } }
    val allValues = remember(allPoints) { allPoints.map { it.value } }
    val totalPointsCount = allPoints.size

    val minTs = remember(allPoints) { allPoints.minOfOrNull { it.timestampMs } ?: 0L }
    val maxTs = remember(allPoints) { allPoints.maxOfOrNull { it.timestampMs } ?: minTs }
    val tsSpan = (maxTs - minTs).coerceAtLeast(1L)
    val showSeconds = tsSpan < 5 * 60_000L

    val hasDualAxis = dualAxis && validSeries.size >= 2
    val leftRange = remember(validSeries, hasDualAxis, allValues) {
        if (hasDualAxis) {
            computeSeriesRange(validSeries[0], allValues)
        } else {
            val fixedMin = validSeries.mapNotNull { it.yMin }.minOrNull()
            val fixedMax = validSeries.mapNotNull { it.yMax }.maxOrNull()
            val rawMin = fixedMin ?: allValues.minOrNull() ?: 0.0
            val rawMax = fixedMax ?: allValues.maxOrNull() ?: 1.0
            if (rawMax - rawMin < 0.0001) AxisRange(rawMin - 0.5, rawMax + 0.5) else AxisRange(rawMin, rawMax)
        }
    }
    val rightRange = remember(validSeries, hasDualAxis, allValues) {
        if (hasDualAxis) computeSeriesRange(validSeries[1], allValues) else null
    }

    var selectedTs by remember { mutableStateOf<Long?>(null) }
    var plotWidthPx by remember { mutableStateOf(1f) }

    val selectedFraction = selectedTs?.let { ts ->
        ((ts - minTs).toDouble() / tsSpan.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    val effectiveLeftLabels = leftAxisLabels ?: validSeries.firstOrNull()?.let { s ->
        listOf(
            formatTickValue(leftRange.max, s.decimals, s.unit),
            formatTickValue(leftRange.mid, s.decimals, s.unit),
            formatTickValue(leftRange.min, s.decimals, s.unit)
        )
    }.orEmpty()

    val effectiveRightLabels = rightAxisLabels ?: if (hasDualAxis && rightRange != null && validSeries.size >= 2) {
        val s1 = validSeries[1]
        listOf(
            formatTickValue(rightRange.max, s1.decimals, s1.unit),
            formatTickValue(rightRange.mid, s1.decimals, s1.unit),
            formatTickValue(rightRange.min, s1.decimals, s1.unit)
        )
    } else {
        emptyList()
    }

    val cardPadding = if (compact) {
        PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    } else {
        PaddingValues(12.dp)
    }

    CanzeCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = cardPadding
    ) {
        // Header row: title + subtitle / range or tap hint
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selectedTs != null) {
                Text(
                    text = formatChartTime(selectedTs!!, true),
                    style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (totalPointsCount >= 2) {
                Text(
                    text = stringResource(R.string.ui_chart_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    maxLines = 1
                )
            }
        }

        // Compact readout banner when inspecting a point
        if (selectedTs != null && totalPointsCount >= 2) {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f), MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                validSeries.forEach { s ->
                    val nearest = findNearestPoint(s.points, selectedTs!!)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(s.color)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (nearest != null) {
                                "${s.label}: ${formatTickValue(nearest.value, s.decimals, s.unit)}"
                            } else {
                                "${s.label}: --"
                            },
                            style = NumericStyles.MonoCode.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(if (compact) 4.dp else 6.dp))

        if (totalPointsCount < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.ui_chart_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted
                )
            }
        } else {
            val leftAxisWidth = if (effectiveLeftLabels.isNotEmpty()) 48.dp else 0.dp
            val rightAxisWidth = if (effectiveRightLabels.isNotEmpty()) 48.dp else 0.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Y-axis labels
                if (effectiveLeftLabels.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .width(leftAxisWidth)
                            .height(heightDp.dp)
                            .padding(end = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End
                    ) {
                        val color0 = validSeries.firstOrNull()?.color ?: colors.textMuted
                        effectiveLeftLabels.forEach { lbl ->
                            Text(
                                text = lbl,
                                style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                                color = if (hasDualAxis) color0 else colors.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }

                val currentMinTs by rememberUpdatedState(minTs)
                val currentTsSpan by rememberUpdatedState(tsSpan)

                // Plot canvas with tap & horizontal drag inspection
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(heightDp.dp)
                        .onSizeChanged { size ->
                            plotWidthPx = size.width.toFloat().coerceAtLeast(1f)
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { selectedTs = null },
                                onTap = { offset ->
                                    val frac = (offset.x / plotWidthPx).coerceIn(0f, 1f)
                                    val tappedTs = currentMinTs + (frac * currentTsSpan).toLong()
                                    val current = selectedTs
                                    if (current != null && abs(tappedTs - current) <= (currentTsSpan * 0.04).toLong()) {
                                        selectedTs = null
                                    } else {
                                        selectedTs = tappedTs
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val frac = (change.position.x / plotWidthPx).coerceIn(0f, 1f)
                                    selectedTs = currentMinTs + (frac * currentTsSpan).toLong()
                                }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val padY = with(density) { 6.dp.toPx() }
                    val usableH = (h - padY * 2f).coerceAtLeast(1f)

                    // 3 horizontal reference grid lines
                    for (i in 0..2) {
                        val y = padY + (usableH * i / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = with(density) { 1.dp.toPx() }
                        )
                    }

                    // Draw each series
                    validSeries.forEachIndexed { sIdx, s ->
                        if (s.points.size >= 2) {
                            val range = if (hasDualAxis && sIdx == 1 && rightRange != null) rightRange else leftRange
                            val path = Path()
                            s.points.forEachIndexed { idx, pt ->
                                val xFrac = ((pt.timestampMs - minTs).toDouble() / tsSpan.toDouble()).toFloat().coerceIn(0f, 1f)
                                val x = xFrac * w
                                val norm = ((pt.value - range.min) / range.span).toFloat().coerceIn(0f, 1f)
                                val y = padY + usableH * (1f - norm)
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path = path,
                                color = s.color,
                                style = Stroke(
                                    width = with(density) { 2.dp.toPx() },
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    // Crosshair & selected point markers
                    val selTs = selectedTs
                    val selFrac = selectedFraction
                    if (selTs != null && selFrac != null) {
                        val crossX = selFrac * w
                        drawLine(
                            color = crosshairColor,
                            start = Offset(crossX, 0f),
                            end = Offset(crossX, h),
                            strokeWidth = with(density) { 1.25.dp.toPx() }
                        )
                        validSeries.forEachIndexed { sIdx, s ->
                            val nearest = findNearestPoint(s.points, selTs) ?: return@forEachIndexed
                            val range = if (hasDualAxis && sIdx == 1 && rightRange != null) rightRange else leftRange
                            val xFrac = ((nearest.timestampMs - minTs).toDouble() / tsSpan.toDouble()).toFloat().coerceIn(0f, 1f)
                            val cx = xFrac * w
                            val norm = ((nearest.value - range.min) / range.span).toFloat().coerceIn(0f, 1f)
                            val cy = padY + usableH * (1f - norm)
                            drawCircle(
                                color = markerBorderColor,
                                radius = with(density) { 5.dp.toPx() },
                                center = Offset(cx, cy)
                            )
                            drawCircle(
                                color = s.color,
                                radius = with(density) { 3.5.dp.toPx() },
                                center = Offset(cx, cy)
                            )
                        }
                    }
                }

                // Right Y-axis labels (for dual-axis charts)
                if (effectiveRightLabels.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .width(rightAxisWidth)
                            .height(heightDp.dp)
                            .padding(start = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start
                    ) {
                        val color1 = validSeries.getOrNull(1)?.color ?: colors.textMuted
                        effectiveRightLabels.forEach { lbl ->
                            Text(
                                text = lbl,
                                style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                                color = color1,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // X-axis timestamp labels
            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = leftAxisWidth,
                        end = rightAxisWidth
                    ),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val ticks = if (tsSpan > 0L) 3 else 1
                for (i in 0 until ticks) {
                    val ts = minTs + (tsSpan * i / (ticks - 1).coerceAtLeast(1))
                    Text(
                        text = formatChartTime(ts, showSeconds),
                        style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                        color = colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }

        // Legend with latest values
        if (validSeries.isNotEmpty() && selectedTs == null) {
            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                validSeries.forEach { s ->
                    val latest = s.points.lastOrNull()?.value
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(s.color)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (latest != null) {
                                "${s.label} ${formatTickValue(latest, s.decimals, s.unit)}"
                            } else {
                                s.label
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
