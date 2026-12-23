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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Brush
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
import lu.fisch.canze.telemetry.ChargingCurvePoint
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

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

internal fun niceCeil(value: Double, step: Double, minVal: Double = step): Double {
    if (!value.isFinite() || value <= minVal) return minVal
    return ceil(value / step) * step
}

private fun smoothPointsWeighted(points: List<ChartPoint>): List<ChartPoint> {
    if (points.size < 3) return points
    val result = ArrayList<ChartPoint>(points.size)
    result.add(points.first())
    for (i in 1 until points.lastIndex) {
        val v = 0.25 * points[i - 1].value + 0.5 * points[i].value + 0.25 * points[i + 1].value
        result.add(ChartPoint(points[i].timestampMs, v))
    }
    result.add(points.last())
    return result
}

private fun buildMonotoneCubicPath(coords: List<Offset>): Path {
    val path = Path()
    if (coords.isEmpty()) return path
    path.moveTo(coords[0].x, coords[0].y)
    if (coords.size == 1) return path
    if (coords.size == 2) {
        path.lineTo(coords[1].x, coords[1].y)
        return path
    }
    val n = coords.size
    val dx = FloatArray(n - 1)
    val dy = FloatArray(n - 1)
    val m = FloatArray(n - 1)
    for (i in 0 until n - 1) {
        dx[i] = (coords[i + 1].x - coords[i].x).coerceAtLeast(0.001f)
        dy[i] = coords[i + 1].y - coords[i].y
        m[i] = dy[i] / dx[i]
    }
    val t = FloatArray(n)
    t[0] = m[0]
    t[n - 1] = m[n - 2]
    for (i in 1 until n - 1) {
        if (m[i - 1] * m[i] <= 0f) {
            t[i] = 0f
        } else {
            t[i] = (m[i - 1] + m[i]) * 0.5f
        }
    }
    // Fritsch-Carlson monotonicity clamp to prevent overshoot
    for (i in 0 until n - 1) {
        if (abs(m[i]) < 1e-5f) {
            t[i] = 0f
            t[i + 1] = 0f
        } else {
            val a = t[i] / m[i]
            val b = t[i + 1] / m[i]
            val h = a * a + b * b
            if (h > 9f) {
                val tau = 3f / kotlin.math.sqrt(h)
                t[i] = tau * a * m[i]
                t[i + 1] = tau * b * m[i]
            }
        }
    }
    for (i in 0 until n - 1) {
        val step = dx[i] / 3f
        val c1x = coords[i].x + step
        val c1y = coords[i].y + t[i] * step
        val c2x = coords[i + 1].x - step
        val c2y = coords[i + 1].y - t[i + 1] * step
        path.cubicTo(c1x, c1y, c2x, c2y, coords[i + 1].x, coords[i + 1].y)
    }
    return path
}

/**
 * Clean, zero-dependency, interactive OEM line chart drawn on Compose Canvas.
 * Features labeled Y-axes (single or dual), X-axis timestamps, light smoothing
 * with monotone cubic Bezier spline, and tap-to-inspect crosshair scrubbing
 * (horizontal drag only captures when a point is selected so parent HorizontalPager
 * can swipe smoothly between tabs).
 */
@Composable
fun CanzeLineChart(
    title: String,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    heightDp: Int = 140,
    compact: Boolean = false,
    fillHeight: Boolean = false,
    dualAxis: Boolean = series.size == 2 && series[0].unit.trim() != series[1].unit.trim(),
    leftAxisLabels: List<String>? = null,
    rightAxisLabels: List<String>? = null,
    subtitle: String? = null,
    smooth: Boolean = true
) {
    val colors = CanzeTokens.colors
    val gridColor = colors.borderSubtle
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val markerBorderColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    val validSeries = remember(series, smooth) {
        series.map { s ->
            val sorted = s.points
                .filter { !it.value.isNaN() && it.value.isFinite() && it.timestampMs >= 0L }
                .sortedBy { it.timestampMs }
            s.copy(points = if (smooth) smoothPointsWeighted(sorted) else sorted)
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
        contentPadding = cardPadding,
        fillHeight = fillHeight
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
                    .let { if (fillHeight) it.weight(1f) else it.height(heightDp.dp) },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (fillHeight) it.weight(1f) else it },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Y-axis labels
                if (effectiveLeftLabels.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .width(leftAxisWidth)
                            .let { if (fillHeight) it.fillMaxHeight() else it.height(heightDp.dp) }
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
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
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
                        .let { if (fillHeight) it.fillMaxHeight() else it.height(heightDp.dp) }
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
                        .pointerInput(selectedTs != null) {
                            if (selectedTs != null) {
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        val frac = (change.position.x / plotWidthPx).coerceIn(0f, 1f)
                                        selectedTs = currentMinTs + (frac * currentTsSpan).toLong()
                                    }
                                )
                            }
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
                            val coords = s.points.map { pt ->
                                val xFrac = ((pt.timestampMs - minTs).toDouble() / tsSpan.toDouble()).toFloat().coerceIn(0f, 1f)
                                val x = xFrac * w
                                val norm = ((pt.value - range.min) / range.span).toFloat().coerceIn(0f, 1f)
                                val y = padY + usableH * (1f - norm)
                                Offset(x, y)
                            }
                            val path = if (smooth) {
                                buildMonotoneCubicPath(coords)
                            } else {
                                Path().apply {
                                    coords.forEachIndexed { idx, pt ->
                                        if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                                    }
                                }
                            }
                            if (validSeries.size == 1 && coords.size >= 2) {
                                val fillPath = Path().apply {
                                    addPath(path)
                                    lineTo(coords.last().x, padY + usableH)
                                    lineTo(coords.first().x, padY + usableH)
                                    close()
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(s.color.copy(alpha = 0.24f), s.color.copy(alpha = 0.02f)),
                                        startY = padY,
                                        endY = padY + usableH
                                    )
                                )
                            }
                            drawPath(
                                path = path,
                                color = s.color,
                                style = Stroke(
                                    width = with(density) { 2.25.dp.toPx() },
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
                            .let { if (fillHeight) it.fillMaxHeight() else it.height(heightDp.dp) }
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
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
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
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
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
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tesla-style charging curve chart plotting Charging Power (kW) against SoC (%),
 * with optional battery temperature overlay on the right axis, gradient fill,
 * peak/avg badges, and tap-to-inspect scrubbing.
 */
@Composable
fun CanzeChargingCurveChart(
    title: String,
    points: List<ChargingCurvePoint>,
    modifier: Modifier = Modifier,
    heightDp: Int = 180
) {
    val colors = CanzeTokens.colors
    val gridColor = colors.borderSubtle
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    val markerBorderColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    val sorted = remember(points) {
        points.filter { it.soc.isFinite() && it.powerKw.isFinite() && it.powerKw > 0.1 }
            .sortedBy { it.soc }
    }
    val hasTemp = remember(sorted) { sorted.count { it.tempC != null && it.tempC.isFinite() } >= 2 }
    val peakKw = remember(sorted) { sorted.maxOfOrNull { it.powerKw } ?: 0.0 }
    val avgKw = remember(sorted) { if (sorted.isNotEmpty()) sorted.sumOf { it.powerKw } / sorted.size else 0.0 }

    val yMaxKw = remember(peakKw) {
        when {
            peakKw <= 4.5 -> 5.0
            peakKw <= 10.5 -> 12.0
            peakKw <= 22.0 -> 24.0
            else -> 45.0
        }
    }
    val tempRange = remember(sorted, hasTemp) {
        if (!hasTemp) AxisRange(0.0, 40.0)
        else {
            val temps = sorted.mapNotNull { it.tempC }
            val tMin = (temps.minOrNull() ?: 0.0) - 2.0
            val tMax = (temps.maxOrNull() ?: 30.0) + 2.0
            AxisRange(tMin, maxOf(tMin + 5.0, tMax))
        }
    }

    var selectedSoc by remember { mutableStateOf<Double?>(null) }
    var plotWidthPx by remember { mutableStateOf(1f) }

    val selectedPoint = selectedSoc?.let { target ->
        sorted.minByOrNull { abs(it.soc - target) }
    }

    CanzeCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (sorted.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.ui_chg_curve_peak_avg_fmt, peakKw, avgKw),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        maxLines = 1
                    )
                }
            }
            if (selectedPoint != null) {
                val tStr = selectedPoint.tempC?.let { String.format(Locale.US, " • %.1f °C", it) } ?: ""
                Text(
                    text = String.format(Locale.US, "%.0f%% • %.1f kW%s", selectedPoint.soc, selectedPoint.powerKw, tStr),
                    style = NumericStyles.MonoCode.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.charge
                )
            } else if (sorted.size >= 2) {
                Text(
                    text = stringResource(R.string.ui_chart_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        if (sorted.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.ui_chg_curve_waiting),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted
                )
            }
        } else {
            val leftAxisWidth = 44.dp
            val rightAxisWidth = if (hasTemp) 40.dp else 0.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .width(leftAxisWidth)
                        .height(heightDp.dp)
                        .padding(end = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    listOf(yMaxKw, yMaxKw / 2.0, 0.0).forEach { v ->
                        Text(
                            text = String.format(Locale.US, "%.0f kW", v),
                            style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                            color = colors.charge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(heightDp.dp)
                        .onSizeChanged { plotWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { selectedSoc = null },
                                onTap = { offset ->
                                    val soc = (offset.x / plotWidthPx).coerceIn(0f, 1f) * 100.0
                                    val curr = selectedSoc
                                    selectedSoc = if (curr != null && abs(curr - soc) < 4.0) null else soc
                                }
                            )
                        }
                        .pointerInput(selectedSoc != null) {
                            if (selectedSoc != null) {
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        selectedSoc = (change.position.x / plotWidthPx).coerceIn(0f, 1f) * 100.0
                                    }
                                )
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val padY = with(density) { 6.dp.toPx() }
                    val usableH = (h - padY * 2f).coerceAtLeast(1f)

                    // Horizontal grid
                    for (i in 0..2) {
                        val y = padY + (usableH * i / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = with(density) { 1.dp.toPx() }
                        )
                    }

                    // Power curve (kW vs SoC 0..100%)
                    val pwrCoords = sorted.map { pt ->
                        val x = (pt.soc / 100.0).toFloat().coerceIn(0f, 1f) * w
                        val y = padY + usableH * (1f - (pt.powerKw / yMaxKw).toFloat().coerceIn(0f, 1f))
                        Offset(x, y)
                    }
                    val pwrPath = buildMonotoneCubicPath(pwrCoords)
                    val fillPath = Path().apply {
                        addPath(pwrPath)
                        lineTo(pwrCoords.last().x, padY + usableH)
                        lineTo(pwrCoords.first().x, padY + usableH)
                        close()
                    }
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(colors.charge.copy(alpha = 0.28f), colors.charge.copy(alpha = 0.02f)),
                            startY = padY,
                            endY = padY + usableH
                        )
                    )
                    drawPath(
                        path = pwrPath,
                        color = colors.charge,
                        style = Stroke(
                            width = with(density) { 2.5.dp.toPx() },
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    // Optional temperature overlay
                    if (hasTemp) {
                        val tCoords = sorted.mapNotNull { pt ->
                            val t = pt.tempC ?: return@mapNotNull null
                            val x = (pt.soc / 100.0).toFloat().coerceIn(0f, 1f) * w
                            val norm = ((t - tempRange.min) / tempRange.span).toFloat().coerceIn(0f, 1f)
                            val y = padY + usableH * (1f - norm)
                            Offset(x, y)
                        }
                        if (tCoords.size >= 2) {
                            drawPath(
                                path = buildMonotoneCubicPath(tCoords),
                                color = colors.critical.copy(alpha = 0.8f),
                                style = Stroke(
                                    width = with(density) { 1.75.dp.toPx() },
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        }
                    }

                    // Selected point crosshair
                    selectedPoint?.let { sp ->
                        val cx = (sp.soc / 100.0).toFloat().coerceIn(0f, 1f) * w
                        val cy = padY + usableH * (1f - (sp.powerKw / yMaxKw).toFloat().coerceIn(0f, 1f))
                        drawLine(
                            color = crosshairColor,
                            start = Offset(cx, 0f),
                            end = Offset(cx, h),
                            strokeWidth = with(density) { 1.25.dp.toPx() }
                        )
                        drawCircle(color = markerBorderColor, radius = with(density) { 5.dp.toPx() }, center = Offset(cx, cy))
                        drawCircle(color = colors.charge, radius = with(density) { 3.5.dp.toPx() }, center = Offset(cx, cy))
                    }
                }

                if (hasTemp) {
                    Column(
                        modifier = Modifier
                            .width(rightAxisWidth)
                            .height(heightDp.dp)
                            .padding(start = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start
                    ) {
                        listOf(tempRange.max, tempRange.mid, tempRange.min).forEach { v ->
                            Text(
                                text = String.format(Locale.US, "%.0f°C", v),
                                style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                                color = colors.critical,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = leftAxisWidth, end = rightAxisWidth),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("0%", "25%", "50%", "75%", "100%").forEach { lbl ->
                    Text(
                        text = lbl,
                        style = NumericStyles.MonoCode.copy(fontSize = 10.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
