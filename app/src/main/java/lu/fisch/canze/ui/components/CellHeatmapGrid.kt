package lu.fisch.canze.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lu.fisch.canze.R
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
    var selectedCellIdx by remember { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        selectedCellIdx?.let { idx ->
            val v = cellVoltages.getOrNull(idx) ?: Double.NaN
            val isValid = v > 1.0 && v < 5.0
            val deltaMv = if (isValid && avgV > 1.0) (v - avgV) * 1000.0 else 0.0
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isValid) {
                        stringResource(R.string.ui_bat_cell_selected_fmt, idx + 1, v, deltaMv)
                    } else {
                        stringResource(R.string.ui_bat_cell_selected_empty_fmt, idx + 1)
                    },
                    style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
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
                        val isSelected = selectedCellIdx == idx
                        val tileBg = when {
                            !isValid -> MaterialTheme.colorScheme.surfaceVariant
                            deltaMv <= -25.0 || deltaMv >= 25.0 -> colors.criticalDim
                            deltaMv <= -12.0 || deltaMv >= 12.0 -> colors.warnDim
                            else -> colors.okDim
                        }
                        val tileBorder = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            !isValid -> colors.borderSubtle
                            deltaMv <= -25.0 || deltaMv >= 25.0 -> colors.critical
                            deltaMv <= -12.0 || deltaMv >= 12.0 -> colors.warn
                            else -> colors.ok.copy(alpha = 0.4f)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(tileBg)
                                .border(if (isSelected) 2.dp else 1.dp, tileBorder, RoundedCornerShape(4.dp))
                                .clickable { selectedCellIdx = if (isSelected) null else idx },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp),
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Text(
                                    text = if (isValid) String.format(Locale.US, "%.2f", v) else "--",
                                    style = NumericStyles.MonoCode.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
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
    var selectedModuleIdx by remember { mutableStateOf<Int?>(null) }
    val validTemps = moduleTemps.filter { it > -40.0 && it < 90.0 && !it.isNaN() }
    val avgT = if (validTemps.isNotEmpty()) validTemps.average() else Double.NaN
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        selectedModuleIdx?.let { idx ->
            val t = moduleTemps.getOrNull(idx) ?: Double.NaN
            val isValid = t > -40.0 && t < 90.0 && !t.isNaN()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isValid && !avgT.isNaN()) {
                        stringResource(R.string.ui_bat_module_selected_fmt, idx + 1, t, t - avgT)
                    } else if (isValid) {
                        stringResource(R.string.ui_bat_module_selected_no_avg_fmt, idx + 1, t)
                    } else {
                        stringResource(R.string.ui_bat_module_selected_empty_fmt, idx + 1)
                    },
                    style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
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
                        val isSelected = selectedModuleIdx == idx
                        val (bg, borderColor) = when {
                            isSelected -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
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
                                .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
                                .clickable { selectedModuleIdx = if (isSelected) null else idx }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = stringResource(R.string.ui_bat_module_label_fmt, idx + 1),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    softWrap = false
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
