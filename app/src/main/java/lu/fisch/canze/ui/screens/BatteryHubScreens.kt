package lu.fisch.canze.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import lu.fisch.canze.ui.components.SyncLoopingPager
import lu.fisch.canze.ui.components.loopingActualTab
import lu.fisch.canze.ui.components.rememberLoopingPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeviceThermostat
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.CanzeLineChart
import lu.fisch.canze.ui.components.CellVoltageHeatmapGrid
import lu.fisch.canze.ui.components.ChartSeries
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.LinearGaugeBar
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.ModuleTemperatureHeatmapGrid
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.components.formatEnumField
import lu.fisch.canze.ui.theme.CanzeTokens
import java.util.Locale

internal val BATTERY_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_bat_tab_overview, Icons.Filled.HealthAndSafety),
    SubtabIconItem(R.string.ui_bat_tab_cells, Icons.Filled.GridView),
    SubtabIconItem(R.string.ui_bat_tab_temps, Icons.Filled.DeviceThermostat),
    SubtabIconItem(R.string.ui_bat_tab_12v, Icons.Filled.BatteryStd),
    SubtabIconItem(R.string.ui_bat_tab_leak, Icons.Filled.Bolt)
)

@Composable
fun BatteryHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabCount = BATTERY_SUBTABS.size
    val pagerState = rememberLoopingPagerState(initialTab = selectedTab, tabCount = tabCount)

    SyncLoopingPager(
        pagerState = pagerState,
        selectedTab = selectedTab,
        tabCount = tabCount,
        onPageSettled = { settledTab ->
            onSelectTab(settledTab)
            onActiveScreenChanged(routeKeyForBatteryTab(settledTab))
        }
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = if (isLandscape) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
    ) {
        if (!isLandscape) {
            SubtabIconBar(
                items = BATTERY_SUBTABS,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForBatteryTab(idx))
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { virtualPage ->
            val page = loopingActualTab(virtualPage, tabCount)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
            ) {
                when (page) {
                    0 -> BatteryOverviewContent(onExplainMetric)
                    1 -> CellVoltageHeatmapContent(onExplainMetric)
                    2 -> BatteryTempHeatmapContent(onExplainMetric)
                    3 -> Aux12VContent(onExplainMetric)
                    4 -> LeakCurrentsContent(onExplainMetric)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

internal fun routeKeyForBatteryTab(idx: Int): String = when (idx) {
    0 -> "battery"
    1 -> "cells"
    2 -> "temps"
    3 -> "aux12v"
    else -> "leak"
}

@Composable
private fun BatteryOverviewContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.SOH, Sid.SoC, Sid.RealSoC, Sid.AvailableEnergy,
            Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.HvTemp, Sid.Aux12V, Sid.BatterySerial, Sid.HvKilometers
        )
    )
    val colors = CanzeTokens.colors
    val soh = fields[Sid.SOH]?.value ?: Double.NaN
    val sohColor = when {
        soh.isNaN() -> colors.textMuted
        soh >= 85.0 -> colors.ok
        soh >= 75.0 -> colors.warn
        else -> colors.critical
    }

    CanzeCard(accentColor = sohColor, onClick = { onExplainMetric("soh") }) {
        LinearGaugeBar(
            label = stringResource(R.string.ui_bat_soh_upper),
            valueText = if (!soh.isNaN()) String.format(Locale.US, "%.0f %%", soh) else "-- %",
            fraction = if (!soh.isNaN()) (soh / 100.0).toFloat() else 0f,
            barColor = sohColor
        )
        Spacer(Modifier.height(10.dp))
        KeyValueRow(stringResource(R.string.ui_bat_usable_soc), "${fields[Sid.SoC]?.format(1) ?: "--"} %", onClick = { onExplainMetric("soc") })
        KeyValueRow(stringResource(R.string.ui_bat_real_soc), "${fields[Sid.RealSoC]?.format(1) ?: "--"} %", onClick = { onExplainMetric("real_soc") })
    }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_avail_energy), fields[Sid.AvailableEnergy]?.format(2) ?: "--", "kWh", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("avail_energy") })
        MetricTile(stringResource(R.string.ui_drv_battery_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("hv_temp") })
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_bat_hv_voltage), fields[Sid.TractionBatteryVoltage]?.format(1) ?: "--", "V", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("hv_voltage") })
        MetricTile(stringResource(R.string.ui_bat_hv_current), fields[Sid.TractionBatteryCurrent]?.format(1) ?: "--", "A", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("hv_current") })
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_bat_12v), fields[Sid.Aux12V]?.format(2) ?: "--", "V", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("aux_12v") })
        MetricTile(stringResource(R.string.ui_chg_battery_odo), fields[Sid.HvKilometers]?.formatInt() ?: "--", "km", Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun CellVoltageHeatmapContent(onExplainMetric: (String) -> Unit) {
    val cellSids = remember {
        (1..96).map { cell ->
            if (cell <= 62) "${Sid.Preamble_CellVoltages1}${(cell - 1) * 16 + 16}"
            else "${Sid.Preamble_CellVoltages2}${(cell - 63) * 16 + 16}"
        }
    }
    ObserveCanFields(cellSids, intervalMs = 2000)
    val cells = CanzeFieldBridge.getCellVoltages96()
    val valid = cells.filter { it > 1.0 && it < 5.0 }
    val minV = valid.minOrNull() ?: Double.NaN
    val maxV = valid.maxOrNull() ?: Double.NaN
    val deltaMv = if (!minV.isNaN() && !maxV.isNaN()) (maxV - minV) * 1000.0 else Double.NaN
    val colors = CanzeTokens.colors

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_bat_min_cell), if (!minV.isNaN()) String.format(Locale.US, "%.3f", minV) else "--", "V", Modifier.weight(1f).fillMaxHeight())
        MetricTile(stringResource(R.string.ui_bat_max_cell), if (!maxV.isNaN()) String.format(Locale.US, "%.3f", maxV) else "--", "V", Modifier.weight(1f).fillMaxHeight())
        MetricTile(
            stringResource(R.string.ui_bat_delta),
            if (!deltaMv.isNaN()) String.format(Locale.US, "%.0f", deltaMv) else "--",
            "mV",
            Modifier.weight(1f).fillMaxHeight(),
            accentColor = when {
                deltaMv.isNaN() -> null
                deltaMv > 50.0 -> colors.critical
                deltaMv > 25.0 -> colors.warn
                else -> colors.ok
            },
            onClick = { onExplainMetric("cell_delta") }
        )
    }

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_bat_cell_map_header))
        CellVoltageHeatmapGrid(cellVoltages = cells, columns = 8)
    }
}

@Composable
private fun BatteryTempHeatmapContent(onExplainMetric: (String) -> Unit) {
    val tempSids = remember {
        (0 until 12).map { idx -> "${Sid.Preamble_CompartmentTemperatures}${32 + idx * 24}" }
    }
    ObserveCanFields(tempSids + Sid.HvTemp, intervalMs = 2500)
    val temps = CanzeFieldBridge.getModuleTemps12()

    CanzeCard(onClick = { onExplainMetric("hv_temp") }) {
        SectionHeader(stringResource(R.string.ui_bat_temp_map_header))
        ModuleTemperatureHeatmapGrid(moduleTemps = temps, columns = 4)
    }
}

@Composable
private fun Aux12VContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(Sid.Aux12V, Sid.Aux12A, Sid.DcLoad, Sid.AuxStatus, Sid.VehicleState, Sid.ChargingStatusDisplay)
    )
    val history by CanzeFieldBridge.history.collectAsState()
    val colors = CanzeTokens.colors
    val v12 = fields[Sid.Aux12V]?.value ?: Double.NaN
    val vehicleStateLabels = stringArrayResource(R.array.list_VehicleState)

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            stringResource(R.string.ui_bat_12v_voltage),
            fields[Sid.Aux12V]?.format(2) ?: "--",
            "V",
            Modifier.weight(1f).fillMaxHeight(),
            accentColor = when {
                v12.isNaN() -> null
                v12 < 12.0 -> colors.critical
                v12 < 12.4 -> colors.warn
                else -> colors.ok
            },
            onClick = { onExplainMetric("aux_12v") }
        )
        MetricTile(stringResource(R.string.ui_bat_12v_current), fields[Sid.Aux12A]?.format(1) ?: "--", "A", Modifier.weight(1f).fillMaxHeight())
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_bat_dcdc_load), fields[Sid.DcLoad]?.format(1) ?: "--", "%", Modifier.weight(1f).fillMaxHeight())
        MetricTile(stringResource(R.string.ui_bat_vehicle_state), formatEnumField(fields[Sid.VehicleState]?.value, vehicleStateLabels), "", Modifier.weight(1f).fillMaxHeight())
    }

    CanzeLineChart(
        title = stringResource(R.string.ui_bat_12v_chart),
        series = listOf(
            ChartSeries(
                label = "12V",
                points = history[Sid.Aux12V].orEmpty(),
                color = colors.ok,
                unit = "V",
                yMin = 11.0,
                yMax = 15.0,
                decimals = 2
            )
        ),
        dualAxis = false
    )
}

@Composable
private fun LeakCurrentsContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(Sid.GroundResistance, Sid.CompletionStatus)
    )
    val completionLabels = stringArrayResource(R.array.list_CompletionStatus)
    CanzeCard {
        SectionHeader(stringResource(R.string.ui_bat_isolation_header))
        KeyValueRow(
            stringResource(R.string.ui_chg_ground_res),
            "${fields[Sid.GroundResistance]?.format(1) ?: "--"} Ω",
            onClick = { onExplainMetric("ground_res") }
        )
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_bat_leak_status), formatEnumField(fields[Sid.CompletionStatus]?.value, completionLabels))
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.ui_bat_leak_tip),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
