package lu.fisch.canze.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import lu.fisch.canze.R
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.util.Locale

data class ChartSeries(
    val label: String,
    val values: List<Double>,
    val color: Color,
    val unit: String = ""
)

/**
 * Clean, zero-dependency OEM line chart drawn on Compose Canvas.
 * Handles empty or single-point series gracefully without visual clutter.
 */
@Composable
fun CanzeLineChart(
    title: String,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    heightDp: Int = 140
) {
    val colors = CanzeTokens.colors
    val gridColor = colors.borderSubtle
    val allValues = series.flatMap { it.values }.filter { !it.isNaN() && it.isFinite() }
    val minVal = allValues.minOrNull() ?: 0.0
    val maxVal = allValues.maxOrNull() ?: 1.0
    val span = (maxVal - minVal).takeIf { it > 0.0001 } ?: 1.0

    CanzeCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (allValues.isNotEmpty()) {
                Text(
                    text = String.format(Locale.US, "%.1f – %.1f", minVal, maxVal),
                    style = NumericStyles.MonoCode,
                    color = colors.textMuted
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        if (allValues.size < 2) {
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
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.dp)
            ) {
                val w = size.width
                val h = size.height
                val padY = 6.dp.toPx()
                val usableH = h - padY * 2

                // Subtle horizontal reference grid (3 lines)
                for (i in 0..2) {
                    val y = padY + (usableH * i / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                series.forEach { s ->
                    val pts = s.values.filter { !it.isNaN() && it.isFinite() }
                    if (pts.size >= 2) {
                        val path = Path()
                        val stepX = w / (pts.size - 1).coerceAtLeast(1)
                        pts.forEachIndexed { idx, v ->
                            val x = idx * stepX
                            val norm = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
                            val y = padY + usableH * (1f - norm)
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = s.color,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        if (series.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                series.forEach { s ->
                    val latest = s.values.lastOrNull { !it.isNaN() && it.isFinite() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(s.color)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (latest != null) {
                                String.format(Locale.US, "%s %.1f%s", s.label, latest, s.unit)
                            } else {
                                s.label
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
