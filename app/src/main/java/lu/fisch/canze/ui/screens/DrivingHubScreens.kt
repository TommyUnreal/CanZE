package lu.fisch.canze.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.ui.components.BiDirectionalPowerBar
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.CanzeLineChart
import lu.fisch.canze.ui.components.ChartSeries
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.LinearGaugeBar
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.util.Locale

private val DRIVING_SUBTABS = listOf(
    R.string.ui_drv_tab_overview,
    R.string.ui_drv_tab_cockpit,
    R.string.ui_drv_tab_consumption,
    R.string.ui_drv_tab_range,
    R.string.ui_drv_tab_braking,
    R.string.ui_drv_tab_avg_speed
)

@Composable
fun DrivingHubScreen(
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DRIVING_SUBTABS.take(3).forEachIndexed { idx, labelRes ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = {
                        selectedTab = idx
                        onActiveScreenChanged(routeKeyForDrivingTab(idx))
                    },
                    label = { Text(stringResource(labelRes), maxLines = 1) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DRIVING_SUBTABS.drop(3).forEachIndexed { offset, labelRes ->
                val idx = offset + 3
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = {
                        selectedTab = idx
                        onActiveScreenChanged(routeKeyForDrivingTab(idx))
                    },
                    label = { Text(stringResource(labelRes), maxLines = 1) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        when (selectedTab) {
            0 -> DrivingOverviewContent(onExplainMetric)
            1 -> CockpitDashContent(onExplainMetric)
            2 -> ConsumptionContent(onExplainMetric)
            3 -> RangeContent(onExplainMetric)
            4 -> BrakingContent(onExplainMetric)
            5 -> SpeedControlContent(onExplainMetric)
        }

        Spacer(Modifier.height(16.dp))
    }
}

private fun routeKeyForDrivingTab(idx: Int): String = when (idx) {
    0 -> "driving"
    1 -> "cockpit"
    2 -> "consumption"
    3 -> "range"
    4 -> "braking"
    else -> "speedcontrol"
}

@Composable
private fun DrivingOverviewContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.SoC, Sid.RealSoC, Sid.RangeEstimate, Sid.RealSpeed,
            Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.AverageConsumption, Sid.AvailableEnergy, Sid.HvTemp,
            Sid.SOH, Sid.Pedal, Sid.EVC_Odometer
        )
    )
    val colors = CanzeTokens.colors
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val hvV = fields[Sid.TractionBatteryVoltage]?.value ?: Double.NaN
    val hvA = fields[Sid.TractionBatteryCurrent]?.value ?: Double.NaN
    val powerKw = if (!hvV.isNaN() && !hvA.isNaN()) (hvV * hvA) / 1000.0 else 0.0

    // Primary hero cluster: SoC + Range + Power bar
    CanzeCard(onClick = { onExplainMetric("soc") }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = stringResource(R.string.ui_drv_soc_upper),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (!soc.isNaN()) String.format(Locale.US, "%.1f", soc) else "--",
                        style = NumericStyles.HeroValue
                    )
                    Text(
                        text = " %",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stringResource(R.string.ui_drv_range_upper),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${fields[Sid.RangeEstimate]?.formatInt() ?: "--"} km",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.ok
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        LinearGaugeBar(
            label = stringResource(R.string.ui_drv_usable_soc_fmt, fields[Sid.RealSoC]?.format(1) ?: "--"),
            valueText = "${fields[Sid.AvailableEnergy]?.format(1) ?: "--"} kWh",
            fraction = if (!soc.isNaN()) (soc / 100.0).toFloat() else 0f,
            barColor = when {
                soc.isNaN() -> colors.textMuted
                soc < 15.0 -> colors.critical
                soc < 30.0 -> colors.warn
                else -> colors.ok
            }
        )
        Spacer(Modifier.height(12.dp))
        BiDirectionalPowerBar(powerKw = powerKw)
    }

    // Compact 2x3 live telemetry grid
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.ui_drv_speed),
            value = fields[Sid.RealSpeed]?.formatInt() ?: "--",
            unit = "km/h",
            modifier = Modifier.weight(1f),
            onClick = { onExplainMetric("power") }
        )
        MetricTile(
            label = stringResource(R.string.ui_drv_consumption),
            value = fields[Sid.AverageConsumption]?.format(1) ?: "--",
            unit = "kWh/100",
            modifier = Modifier.weight(1f),
            onClick = { onExplainMetric("consumption") }
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.ui_drv_battery_temp),
            value = fields[Sid.HvTemp]?.format(1) ?: "--",
            unit = "°C",
            modifier = Modifier.weight(1f),
            accentColor = colors.charge,
            onClick = { onExplainMetric("hv_temp") }
        )
        MetricTile(
            label = stringResource(R.string.ui_drv_health_soh),
            value = fields[Sid.SOH]?.formatInt() ?: "--",
            unit = "%",
            modifier = Modifier.weight(1f),
            accentColor = colors.ok,
            onClick = { onExplainMetric("soh") }
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.ui_drv_pedal),
            value = fields[Sid.Pedal]?.formatInt() ?: "--",
            unit = "%",
            modifier = Modifier.weight(1f),
            onClick = { onExplainMetric("power") }
        )
        MetricTile(
            label = stringResource(R.string.ui_drv_odometer),
            value = fields[Sid.EVC_Odometer]?.formatInt() ?: "--",
            unit = "km",
            modifier = Modifier.weight(1f),
            onClick = { onExplainMetric("range") }
        )
    }
}

@Composable
private fun CockpitDashContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.RealSpeed, Sid.SoC, Sid.RangeEstimate,
            Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.AverageConsumption, Sid.HvTemp
        )
    )
    val hvV = fields[Sid.TractionBatteryVoltage]?.value ?: Double.NaN
    val hvA = fields[Sid.TractionBatteryCurrent]?.value ?: Double.NaN
    val powerKw = if (!hvV.isNaN() && !hvA.isNaN()) (hvV * hvA) / 1000.0 else 0.0

    CanzeCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(stringResource(R.string.ui_drv_speed_upper), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = fields[Sid.RealSpeed]?.formatInt() ?: "--",
                    style = MaterialTheme.typography.displayLarge
                )
                Text("km/h", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.ui_drv_range_upper), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = fields[Sid.RangeEstimate]?.formatInt() ?: "--",
                    style = MaterialTheme.typography.displayLarge,
                    color = CanzeTokens.colors.ok
                )
                Text("km", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        BiDirectionalPowerBar(powerKw = powerKw)
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile("SoC", fields[Sid.SoC]?.format(1) ?: "--", "%", Modifier.weight(1f), onClick = { onExplainMetric("soc") })
        MetricTile(stringResource(R.string.ui_drv_consumption), fields[Sid.AverageConsumption]?.format(1) ?: "--", "kWh", Modifier.weight(1f), onClick = { onExplainMetric("consumption") })
        MetricTile(stringResource(R.string.ui_drv_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f), onClick = { onExplainMetric("hv_temp") })
    }
}

@Composable
private fun ConsumptionContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.AverageConsumption, Sid.BestAverageConsumption, Sid.WorstAverageConsumption,
            Sid.RealSpeed, Sid.MeanEffectiveTorque, Sid.TripMeterB, Sid.TripEnergyB
        )
    )
    val history by CanzeFieldBridge.history.collectAsState()
    val colors = CanzeTokens.colors

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            label = stringResource(R.string.ui_drv_avg_consumption),
            value = fields[Sid.AverageConsumption]?.format(1) ?: "--",
            unit = "kWh/100km",
            modifier = Modifier.weight(1f),
            accentColor = colors.charge,
            onClick = { onExplainMetric("consumption") }
        )
        MetricTile(
            label = stringResource(R.string.ui_drv_wheel_torque),
            value = fields[Sid.MeanEffectiveTorque]?.formatInt() ?: "--",
            unit = "Nm",
            modifier = Modifier.weight(1f),
            onClick = { onExplainMetric("power") }
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_drv_best_avg), fields[Sid.BestAverageConsumption]?.format(1) ?: "--", "kWh", Modifier.weight(1f), accentColor = colors.ok)
        MetricTile(stringResource(R.string.ui_drv_worst_avg), fields[Sid.WorstAverageConsumption]?.format(1) ?: "--", "kWh", Modifier.weight(1f), accentColor = colors.warn)
    }

    CanzeLineChart(
        title = stringResource(R.string.ui_drv_chart_speed_cons),
        series = listOf(
            ChartSeries(stringResource(R.string.ui_drv_speed), history[Sid.RealSpeed].orEmpty(), colors.charge, " km/h"),
            ChartSeries(stringResource(R.string.ui_drv_consumption), history[Sid.AverageConsumption].orEmpty(), colors.warn, " kWh")
        )
    )
}

@Composable
private fun RangeContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(Sid.RangeEstimate, Sid.AvailableEnergy, Sid.AverageConsumption, Sid.SoC)
    )
    val history by CanzeFieldBridge.history.collectAsState()
    var destKmText by remember { mutableStateOf("40") }
    val carRange = fields[Sid.RangeEstimate]?.value ?: Double.NaN
    val availE = fields[Sid.AvailableEnergy]?.value ?: Double.NaN
    val avgCons = fields[Sid.AverageConsumption]?.value ?: 15.0
    val canzeRange = if (!availE.isNaN() && avgCons > 1.0) (availE / avgCons) * 100.0 else Double.NaN
    val destKm = destKmText.toDoubleOrNull() ?: 0.0
    val atDest = if (!carRange.isNaN()) carRange - destKm else Double.NaN
    val colors = CanzeTokens.colors

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_drv_car_estimate), if (!carRange.isNaN()) String.format(Locale.US, "%.0f", carRange) else "--", "km", Modifier.weight(1f), accentColor = colors.ok, onClick = { onExplainMetric("range") })
        MetricTile(stringResource(R.string.ui_drv_canze_estimate), if (!canzeRange.isNaN()) String.format(Locale.US, "%.0f", canzeRange) else "--", "km", Modifier.weight(1f), accentColor = colors.charge, onClick = { onExplainMetric("avail_energy") })
    }

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_drv_dest_calc))
        OutlinedTextField(
            value = destKmText,
            onValueChange = { destKmText = it.filter { ch -> ch.isDigit() || ch == '.' } },
            label = { Text(stringResource(R.string.ui_drv_dest_distance)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow(
            label = stringResource(R.string.ui_drv_dest_reserve),
            value = if (!atDest.isNaN()) String.format(Locale.US, "%.0f km", atDest) else "--",
            valueColor = when {
                atDest.isNaN() -> MaterialTheme.colorScheme.onSurface
                atDest < 10.0 -> colors.critical
                atDest < 25.0 -> colors.warn
                else -> colors.ok
            }
        )
    }

    CanzeLineChart(
        title = stringResource(R.string.ui_drv_avail_energy_kwh),
        series = listOf(
            ChartSeries(stringResource(R.string.ui_drv_energy), history[Sid.AvailableEnergy].orEmpty(), colors.ok, " kWh")
        )
    )
}

@Composable
private fun BrakingContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.DriverBrakeWheel_Torque_Request,
            Sid.ElecBrakeWheelsTorqueApplied,
            Sid.TotalPotentialResistiveWheelsTorque,
            Sid.HydraulicTorqueRequest
        )
    )
    val colors = CanzeTokens.colors
    val req = fields[Sid.DriverBrakeWheel_Torque_Request]?.value ?: 0.0
    val elec = fields[Sid.ElecBrakeWheelsTorqueApplied]?.value ?: 0.0
    val friction = (req - elec).coerceAtLeast(0.0)

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_drv_brake_split))
        KeyValueRow(stringResource(R.string.ui_drv_driver_request), "${fields[Sid.DriverBrakeWheel_Torque_Request]?.formatInt() ?: "--"} Nm")
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(
            stringResource(R.string.ui_drv_elec_regen),
            "${fields[Sid.ElecBrakeWheelsTorqueApplied]?.formatInt() ?: "--"} Nm",
            valueColor = colors.ok
        )
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(
            stringResource(R.string.ui_drv_friction_brakes),
            String.format(Locale.US, "%.0f Nm", friction),
            valueColor = if (friction > 50.0) colors.warn else MaterialTheme.colorScheme.onSurface
        )
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(
            stringResource(R.string.ui_drv_hydraulic_req),
            "${fields[Sid.HydraulicTorqueRequest]?.formatInt() ?: "--"} Nm"
        )
        Spacer(Modifier.height(10.dp))
        LinearGaugeBar(
            label = stringResource(R.string.ui_drv_regen_share),
            valueText = if (req > 1.0) String.format(Locale.US, "%.0f %%", (elec / req * 100.0).coerceIn(0.0, 100.0)) else "--",
            fraction = if (req > 1.0) (elec / req).toFloat().coerceIn(0f, 1f) else 0f,
            barColor = colors.ok
        )
    }
    OutlinedButton(onClick = { onExplainMetric("power") }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.ui_drv_how_regen_works))
    }
}

@Composable
private fun SpeedControlContent(onExplainMetric: (String) -> Unit) {
    val context = LocalContext.current
    val fields = ObserveCanFields(listOf(Sid.RealSpeed, Sid.EVC_Odometer))
    var startTimeMs by remember { mutableLongStateOf(0L) }
    var startOdo by remember { mutableDoubleStateOf(0.0) }
    var statusText by remember { mutableStateOf(context.getString(R.string.ui_drv_avg_speed_prompt)) }
    var avgSpeedText by remember { mutableStateOf("--") }

    val speed = fields[Sid.RealSpeed]?.formatInt() ?: "--"
    val odo = fields[Sid.EVC_Odometer]?.value ?: Double.NaN

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_drv_avg_speed_header))
        MetricTile(stringResource(R.string.ui_drv_current_speed), speed, "km/h", modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        MetricTile(
            stringResource(R.string.ui_drv_section_avg_speed),
            avgSpeedText,
            "km/h",
            modifier = Modifier.fillMaxWidth(),
            accentColor = CanzeTokens.colors.charge,
            onClick = { onExplainMetric("consumption") }
        )
        Spacer(Modifier.height(8.dp))
        Text(statusText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val now = System.currentTimeMillis()
                    if (startTimeMs == 0L) {
                        startTimeMs = now
                        startOdo = if (!odo.isNaN()) odo else 0.0
                        statusText = context.getString(R.string.ui_drv_measuring_from_fmt, String.format(Locale.US, "%.1f", startOdo))
                    } else {
                        val hours = (now - startTimeMs) / 3_600_000.0
                        val dist = if (!odo.isNaN()) (odo - startOdo).coerceAtLeast(0.0) else 0.0
                        avgSpeedText = if (hours > 0.0001) String.format(Locale.US, "%.1f", dist / hours) else "--"
                        statusText = context.getString(R.string.ui_drv_finished_dist_fmt, String.format(Locale.US, "%.2f", dist))
                        startTimeMs = 0L
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (startTimeMs == 0L) stringResource(R.string.ui_drv_start) else stringResource(R.string.ui_drv_measure_stop))
            }
            OutlinedButton(
                onClick = {
                    startTimeMs = 0L
                    startOdo = 0.0
                    avgSpeedText = "--"
                    statusText = context.getString(R.string.ui_drv_reset_done)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.ui_drv_reset))
            }
        }
    }
}
