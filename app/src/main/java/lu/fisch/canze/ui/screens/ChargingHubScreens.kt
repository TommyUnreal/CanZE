package lu.fisch.canze.ui.screens

import android.content.res.Configuration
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.CanzeLineChart
import lu.fisch.canze.ui.components.ChartSeries
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.LinearGaugeBar
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.theme.CanzeTokens
import java.util.Locale

internal val CHARGING_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_chg_tab_overview, Icons.Filled.Dashboard),
    SubtabIconItem(R.string.ui_chg_tab_prediction, Icons.Filled.Schedule),
    SubtabIconItem(R.string.ui_chg_tab_graphs, Icons.Filled.ShowChart),
    SubtabIconItem(R.string.ui_chg_tab_history, Icons.Filled.History),
    SubtabIconItem(R.string.ui_chg_tab_chameleon, Icons.Filled.ElectricalServices)
)

@Composable
fun ChargingHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = if (isLandscape) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
    ) {
        if (!isLandscape) {
            SubtabIconBar(
                items = CHARGING_SUBTABS,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForChargingTab(idx))
                }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (selectedTab) {
                0 -> ChargingOverviewContent(onExplainMetric)
                1 -> ChargingPredictionContent(onExplainMetric)
                2 -> ChargingGraphsContent()
                3 -> ChargingHistoryContent()
                4 -> ChargingTechContent(onExplainMetric)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

internal fun routeKeyForChargingTab(idx: Int): String = when (idx) {
    0 -> "charging"
    1 -> "charging_prediction"
    2 -> "charging_graph"
    3 -> "charging_history"
    else -> "charging_tech"
}

@Composable
private fun ChargingOverviewContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.SoC, Sid.RealSoC, Sid.ChargingPower, Sid.AvailableChargingPower,
            Sid.ACPilotAmps, Sid.ChargingStatusDisplay, Sid.PlugConnected,
            Sid.AvailableEnergy, Sid.HvTemp, Sid.RangeEstimate, Sid.MaxCharge
        )
    )
    val colors = CanzeTokens.colors
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val chaStatus = fields[Sid.ChargingStatusDisplay]?.takeIf { it.isValid }?.value?.toInt() ?: -1
    val plug = fields[Sid.PlugConnected]?.takeIf { it.isValid }?.value?.toInt() ?: 0
    val statusLabel = when (chaStatus) {
        0 -> stringResource(R.string.ui_chg_status_not_charging)
        1 -> stringResource(R.string.ui_chg_status_waiting_scheduled)
        2 -> stringResource(R.string.ui_chg_status_finished)
        3 -> stringResource(R.string.ui_chg_status_charging)
        4 -> stringResource(R.string.ui_chg_status_error)
        5 -> stringResource(R.string.ui_chg_status_waiting)
        6 -> stringResource(R.string.ui_chg_status_flap_open)
        else -> stringResource(R.string.ui_chg_status_unknown)
    }

    CanzeCard(accentColor = if (chaStatus == 3) colors.charge else null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatusBadge(
                text = statusLabel,
                color = if (chaStatus == 3) colors.charge else if (chaStatus == 4) colors.critical else MaterialTheme.colorScheme.onSurfaceVariant,
                backgroundColor = if (chaStatus == 3) colors.chargeDim else if (chaStatus == 4) colors.criticalDim else MaterialTheme.colorScheme.surfaceVariant
            )
            StatusBadge(
                text = if (plug == 1) stringResource(R.string.ui_chg_plug_connected) else stringResource(R.string.ui_chg_plug_disconnected),
                color = if (plug == 1) colors.ok else colors.textMuted,
                backgroundColor = if (plug == 1) colors.okDim else MaterialTheme.colorScheme.surfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))
        LinearGaugeBar(
            label = stringResource(R.string.ui_drv_usable_soc_fmt, fields[Sid.RealSoC]?.format(1) ?: "--"),
            valueText = "${fields[Sid.SoC]?.format(1) ?: "--"} %",
            fraction = if (!soc.isNaN()) (soc / 100.0).toFloat() else 0f,
            barColor = colors.charge
        )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_power), fields[Sid.ChargingPower]?.format(1) ?: "--", "kW", Modifier.weight(1f), accentColor = colors.charge, onClick = { onExplainMetric("charging_power") })
        MetricTile(stringResource(R.string.ui_chg_max_pilot), fields[Sid.ACPilotAmps]?.formatInt() ?: "--", "A", Modifier.weight(1f), onClick = { onExplainMetric("pilot_amps") })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_max_battery_in), fields[Sid.MaxCharge]?.format(1) ?: "--", "kW", Modifier.weight(1f), onClick = { onExplainMetric("charging_power") })
        MetricTile(stringResource(R.string.ui_drv_battery_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f), onClick = { onExplainMetric("hv_temp") })
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_avail_energy), fields[Sid.AvailableEnergy]?.format(1) ?: "--", "kWh", Modifier.weight(1f), onClick = { onExplainMetric("avail_energy") })
        MetricTile(stringResource(R.string.ui_chg_range), fields[Sid.RangeEstimate]?.formatInt() ?: "--", "km", Modifier.weight(1f), onClick = { onExplainMetric("range") })
    }
}

@Composable
private fun ChargingPredictionContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(Sid.SoC, Sid.AvailableEnergy, Sid.ChargingPower, Sid.AvailableChargingPower, Sid.HvTemp)
    )
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val pwr = (fields[Sid.ChargingPower]?.takeIf { it.isValid }?.value
        ?: fields[Sid.AvailableChargingPower]?.takeIf { it.isValid }?.value
        ?: 0.0).coerceAtLeast(0.0)
    val targetCapacityKwh = 22.0
    val targets = listOf(50, 70, 80, 90, 100)

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_chg_eta_header))
        KeyValueRow(stringResource(R.string.ui_chg_current_soc), if (!soc.isNaN()) String.format(Locale.US, "%.1f %%", soc) else "--", onClick = { onExplainMetric("soc") })
        KeyValueRow(stringResource(R.string.ui_chg_current_ac_power), String.format(Locale.US, "%.1f kW", pwr), onClick = { onExplainMetric("charging_power") })
        KeyValueRow(stringResource(R.string.ui_drv_battery_temp), "${fields[Sid.HvTemp]?.format(1) ?: "--"} °C", onClick = { onExplainMetric("hv_temp") })
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        targets.forEach { target ->
            val eta = if (!soc.isNaN() && pwr > 0.5 && target > soc) {
                val neededKwh = ((target - soc) / 100.0) * targetCapacityKwh * 1.12 // ~12% AC Chameleon overhead
                val mins = (neededKwh / pwr * 60.0).toInt()
                String.format(Locale.US, "%02d:%02d h", mins / 60, mins % 60)
            } else if (!soc.isNaN() && target <= soc) {
                stringResource(R.string.ui_chg_reached)
            } else {
                "--"
            }
            KeyValueRow(stringResource(R.string.ui_chg_target_fmt, target), eta)
        }
    }
}

@Composable
private fun ChargingGraphsContent() {
    ObserveCanFields(
        listOf(Sid.ChargingPower, Sid.ACPilotAmps, Sid.AvailableEnergy, Sid.HvTemp)
    )
    val history by CanzeFieldBridge.history.collectAsState()
    val colors = CanzeTokens.colors
    CanzeLineChart(
        title = stringResource(R.string.ui_chg_chart_power_pilot),
        series = listOf(
            ChartSeries(
                label = stringResource(R.string.ui_chg_chart_power),
                points = history[Sid.ChargingPower].orEmpty(),
                color = colors.charge,
                unit = "kW",
                decimals = 1
            ),
            ChartSeries(
                label = stringResource(R.string.ui_chg_chart_pilot),
                points = history[Sid.ACPilotAmps].orEmpty(),
                color = colors.warn,
                unit = "A",
                decimals = 0
            )
        ),
        dualAxis = true
    )
    CanzeLineChart(
        title = stringResource(R.string.ui_chg_chart_energy_temp),
        series = listOf(
            ChartSeries(
                label = stringResource(R.string.ui_drv_energy),
                points = history[Sid.AvailableEnergy].orEmpty(),
                color = colors.ok,
                unit = "kWh",
                decimals = 1
            ),
            ChartSeries(
                label = stringResource(R.string.ui_chg_chart_temp),
                points = history[Sid.HvTemp].orEmpty(),
                color = colors.critical,
                unit = "°C",
                decimals = 1
            )
        ),
        dualAxis = true
    )
}

@Composable
private fun ChargingHistoryContent() {
    val fields = ObserveCanFields(
        listOf(Sid.Total_kWh, Sid.Counter_Full, Sid.Counter_Partial, Sid.HvKilometers)
    )
    CanzeCard {
        SectionHeader(stringResource(R.string.ui_chg_evc_summary))
        KeyValueRow(stringResource(R.string.ui_chg_total_kwh), "${fields[Sid.Total_kWh]?.format(1) ?: "--"} kWh")
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_full_count), fields[Sid.Counter_Full]?.formatInt() ?: "--")
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_partial_count), fields[Sid.Counter_Partial]?.formatInt() ?: "--")
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_battery_odo), "${fields[Sid.HvKilometers]?.formatInt() ?: "--"} km")
    }
    CanzeCard {
        Text(
            text = stringResource(R.string.ui_chg_history_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChargingTechContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.PhaseVoltage1, Sid.PhaseVoltage2, Sid.PhaseVoltage3,
            Sid.Phase1currentRMS, Sid.Phase2CurrentRMS, Sid.Phase3CurrentRMS,
            Sid.MainsActivePower, Sid.GroundResistance, Sid.MainsCurrentType,
            Sid.SupervisorState, Sid.CompletionStatus
        )
    )
    val colors = CanzeTokens.colors
    val gr = fields[Sid.GroundResistance]?.value ?: Double.NaN
    CanzeCard {
        SectionHeader(stringResource(R.string.ui_chg_grid_header))
        KeyValueRow(stringResource(R.string.ui_chg_mains_power), "${fields[Sid.MainsActivePower]?.formatInt() ?: "--"} W")
        KeyValueRow(
            stringResource(R.string.ui_chg_ground_res),
            "${fields[Sid.GroundResistance]?.format(1) ?: "--"} Ω",
            valueColor = when {
                gr.isNaN() -> MaterialTheme.colorScheme.onSurface
                gr > 150.0 -> colors.critical
                gr > 100.0 -> colors.warn
                else -> colors.ok
            },
            onClick = { onExplainMetric("ground_res") }
        )
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_phase_voltage), "${fields[Sid.PhaseVoltage1]?.formatInt() ?: "--"} / ${fields[Sid.PhaseVoltage2]?.formatInt() ?: "--"} / ${fields[Sid.PhaseVoltage3]?.formatInt() ?: "--"} V")
        KeyValueRow(stringResource(R.string.ui_chg_phase_current), "${fields[Sid.Phase1currentRMS]?.format(1) ?: "--"} / ${fields[Sid.Phase2CurrentRMS]?.format(1) ?: "--"} / ${fields[Sid.Phase3CurrentRMS]?.format(1) ?: "--"} A")
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_mains_type), fields[Sid.MainsCurrentType]?.formatInt() ?: "--")
        KeyValueRow(stringResource(R.string.ui_chg_supervisor_state), fields[Sid.SupervisorState]?.formatInt() ?: "--")
        KeyValueRow(stringResource(R.string.ui_chg_completion_status), fields[Sid.CompletionStatus]?.formatInt() ?: "--")
    }
}
