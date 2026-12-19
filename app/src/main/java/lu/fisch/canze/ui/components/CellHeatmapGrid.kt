package lu.fisch.canze.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.util.Locale

/**
 * Clean 2D heatmap grid for the ZOE Ph1 Q210 96 battery cells (voltage in V)
 * or 12 battery module temperature sensors (°C).
 */
@Composable
fun CellVoltageHeatmapGrid(
    cellVoltages: List<Double>,
    columns: Int = 8,
    modifier: Modifier = Modifier
) {
    val colors = CanzeTokens.colors
    val valid = cellVoltages.filter { it > 1.0 && it < 5.0 }
    val minV = valid.minOrNull() ?: 0.0
    val maxV = valid.maxOrNull() ?: 0.0
    val avgV = if (valid.isNotEmpty()) valid.average() else 0.0

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val rows = (cellVoltages.size + columns - 1) / columns
        for (r in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (c in 0 until columns) {
                    val idx = r * columns + c
                    if (idx < cellVoltages.size) {
                        val v = cellVoltages[idx]
                        val isValid = v > 1.0 && v < 5.0
                        val deltaMv = if (isValid && avgV > 1.0) (v - avgV) * 1000.0 else 0.0
                        val tileBg = when {
                            !isValid -> MaterialTheme.colorScheme.surfaceVariant
                            deltaMv <= -25.0 || deltaMv >= 25.0 -> colors.criticalDim
                            deltaMv <= -12.0 || deltaMv >= 12.0 -> colors.warnDim
                            else -> colors.okDim
                        }
                        val tileBorder = when {
                            !isValid -> colors.borderSubtle
                            deltaMv <= -25.0 || deltaMv >= 25.0 -> colors.critical
                            deltaMv <= -12.0 || deltaMv >= 12.0 -> colors.warn
                            else -> colors.ok.copy(alpha = 0.4f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(tileBg)
                                .border(1.dp, tileBorder, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                                Text(
                                    text = if (isValid) String.format(Locale.US, "%.2f", v) else "--",
                                    style = NumericStyles.MonoCode.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (valid.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = String.format(
                    Locale.US,
                    "Min %.3f V  •  Ø %.3f V  •  Max %.3f V  •  Δ %.0f mV",
                    minV, avgV, maxV, (maxV - minV) * 1000.0
                ),
                style = NumericStyles.MonoCode,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ModuleTemperatureHeatmapGrid(
    moduleTemps: List<Double>,
    columns: Int = 4,
    modifier: Modifier = Modifier
) {
    val colors = CanzeTokens.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val rows = (moduleTemps.size + columns - 1) / columns
        for (r in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (c in 0 until columns) {
                    val idx = r * columns + c
                    if (idx < moduleTemps.size) {
                        val t = moduleTemps[idx]
                        val isValid = t > -40.0 && t < 90.0 && !t.isNaN()
                        val (bg, borderColor) = when {
                            !isValid -> MaterialTheme.colorScheme.surfaceVariant to colors.borderSubtle
                            t >= 40.0 -> colors.criticalDim to colors.critical
                            t >= 32.0 -> colors.warnDim to colors.warn
                            t <= 5.0 -> colors.chargeDim to colors.charge
                            else -> colors.okDim to colors.ok.copy(alpha = 0.5f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .border(1.dp, borderColor, RoundedCornerShape(6.dp))
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "MODUL ${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (isValid) String.format(Locale.US, "%.1f °C", t) else "-- °C",
                                    style = NumericStyles.CompactValue,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
