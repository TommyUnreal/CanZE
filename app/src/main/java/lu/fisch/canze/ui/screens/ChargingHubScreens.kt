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
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ElectricalServices
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.bridge.FieldSnapshot
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.devices.Device
import lu.fisch.canze.telemetry.ChargingCurveTracker
import lu.fisch.canze.telemetry.DrivingTripTracker
import lu.fisch.canze.telemetry.RangeEstimator
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.CanzeChargingCurveChart
import lu.fisch.canze.ui.components.CanzeLineChart
import lu.fisch.canze.ui.components.ChartSeries
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.LinearGaugeBar
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.components.formatEnumField
import lu.fisch.canze.ui.theme.CanzeTokens
import java.util.Locale

internal val CHARGING_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_chg_tab_overview, Icons.Filled.Dashboard),
    SubtabIconItem(R.string.ui_chg_tab_prediction, Icons.Filled.Schedule),
    SubtabIconItem(R.string.ui_chg_tab_graphs, Icons.AutoMirrored.Filled.ShowChart),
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
    val tabCount = CHARGING_SUBTABS.size
    val pagerState = rememberLoopingPagerState(initialTab = selectedTab, tabCount = tabCount)

    SyncLoopingPager(
        pagerState = pagerState,
        selectedTab = selectedTab,
        tabCount = tabCount,
        onPageSettled = { settledTab ->
            onSelectTab(settledTab)
            onActiveScreenChanged(routeKeyForChargingTab(settledTab))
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
                items = CHARGING_SUBTABS,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForChargingTab(idx))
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
}

internal fun routeKeyForChargingTab(idx: Int): String = when (idx) {
    0 -> "charging"
    1 -> "charging_prediction"
    2 -> "charging_graph"
    3 -> "charging_history"
    else -> "charging_tech"
}

internal fun resolveChargingPowerKw(fields: Map<String, FieldSnapshot>): Double? {
    fields[Sid.ChargingPower]?.takeIf { it.isValid }?.value?.let { return it }

    val hvV = fields[Sid.TractionBatteryVoltage]?.takeIf { it.isValid }?.value
    val hvA = fields[Sid.TractionBatteryCurrent]?.takeIf { it.isValid }?.value
    val dcPower = fields[Sid.DcPowerIn]?.takeIf { it.isValid }?.value
        ?: if (hvV != null && hvA != null) (hvV * hvA) / 1000.0 else null
    val mainsPowerKw = fields[Sid.MainsActivePower]?.takeIf { it.isValid }?.value?.div(1000.0)

    return when {
        dcPower != null -> when {
            dcPower > 0.1 -> dcPower
            mainsPowerKw != null && mainsPowerKw > 0.1 -> mainsPowerKw
            else -> dcPower.coerceAtLeast(0.0)
        }
        mainsPowerKw != null -> mainsPowerKw.coerceAtLeast(0.0)
        else -> fields[Sid.AvailableChargingPower]
            ?.takeIf { it.isValid && it.value <= 45.0 }
            ?.value
            ?.coerceAtLeast(0.0)
    }
}

internal fun resolvePilotAmps(fields: Map<String, FieldSnapshot>): Double? {
    fields[Sid.ACPilot]?.takeIf { it.isValid }?.value?.let { return it }
    fields[Sid.ACPilotAmps]?.takeIf { it.isValid }?.value?.let { return it }
    return fields[Sid.ACPilotDutyCycle]?.takeIf { it.isValid }?.value?.let { duty ->
        if (duty < 80.0) duty * 0.6 else (duty - 64.0) * 2.5
    }
}

internal fun resolveChargingStatusCode(
    fields: Map<String, FieldSnapshot>,
    chargingPowerKw: Double?
): Int {
    fields[Sid.ChargingStatusDisplay]?.takeIf { it.isValid }?.value?.toInt()
        ?.takeIf { it in 0..6 }
        ?.let { return it }

    val plug = fields[Sid.PlugConnected]?.takeIf { it.isValid }?.value?.toInt()
    fields[Sid.SupervisorState]?.takeIf { it.isValid }?.value?.toInt()?.let { sup ->
        when (sup) {
            6 -> return 3
            8, 9 -> return 2
            11, 12, 13 -> return 4
            1, 2, 3, 4, 5, 7, 14 -> return 5
            0, 10 -> return if (plug == 1 && (chargingPowerKw ?: 0.0) > 0.4) 3 else 0
        }
    }

    val soc = fields[Sid.SoC]?.takeIf { it.isValid }?.value ?: 0.0
    return when {
        (chargingPowerKw ?: 0.0) > 0.4 && plug != 0 -> 3
        plug == 1 && soc >= 99.5 -> 2
        plug == 1 -> 5
        plug == 0 -> 0
        else -> -1
    }
}

@Composable
private fun ObserveBcbSession() {
    ObserveCanFields(listOf(Sid.BcbTesterInit, Sid.BcbVersion), intervalMs = Device.INTERVAL_ONCE)
    ObserveCanFields(listOf(Sid.BcbTesterAwake), intervalMs = 1500)
}

@Composable
private fun ChargingOverviewContent(onExplainMetric: (String) -> Unit) {
    ObserveBcbSession()
    val fields = ObserveCanFields(
        listOf(
            Sid.SoC, Sid.RealSoC, Sid.ChargingPower, Sid.AvailableChargingPower,
            Sid.DcPowerIn, Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.MainsActivePower, Sid.ACPilot, Sid.ACPilotAmps, Sid.ACPilotDutyCycle,
            Sid.ChargingStatusDisplay, Sid.SupervisorState, Sid.PlugConnected,
            Sid.AvailableEnergy, Sid.HvTemp, Sid.RangeEstimate, Sid.MaxCharge
        )
    )
    val colors = CanzeTokens.colors
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val chargingPowerKw = resolveChargingPowerKw(fields)
    val pilotAmps = resolvePilotAmps(fields)
    val chaStatus = resolveChargingStatusCode(fields, chargingPowerKw)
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
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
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

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(
            stringResource(R.string.ui_chg_power),
            chargingPowerKw?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
            "kW",
            Modifier.weight(1f).fillMaxHeight(),
            accentColor = colors.charge,
            onClick = { onExplainMetric("charging_power") }
        )
        MetricTile(
            stringResource(R.string.ui_chg_max_pilot),
            pilotAmps?.let { String.format(Locale.US, "%.0f", it) } ?: "--",
            "A",
            Modifier.weight(1f).fillMaxHeight(),
            onClick = { onExplainMetric("pilot_amps") }
        )
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_max_battery_in), fields[Sid.MaxCharge]?.format(1) ?: "--", "kW", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("charging_power") })
        MetricTile(stringResource(R.string.ui_drv_battery_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("hv_temp") })
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTile(stringResource(R.string.ui_chg_avail_energy), fields[Sid.AvailableEnergy]?.format(1) ?: "--", "kWh", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("avail_energy") })
        val tripState by DrivingTripTracker.state.collectAsState()
        val effRange = RangeEstimator.resolveEffectiveRangeKm(
            rawRangeKm = fields[Sid.RangeEstimate]?.takeIf { it.isValid }?.value,
            availEnergyKwh = fields[Sid.AvailableEnergy]?.takeIf { it.isValid }?.value,
            soc = soc.takeIf { !it.isNaN() },
            soh = fields[Sid.SOH]?.takeIf { it.isValid }?.value,
            tripAvgCons = tripState.tripAvgConsumptionKwh100,
            carAvgCons = tripState.lastCarAvgConsumption
        )
        val rangeVal = effRange?.let {
            (if (it.isEstimated) "~" else "") + String.format(Locale.US, "%.0f", it.km)
        } ?: "--"
        MetricTile(stringResource(R.string.ui_chg_range), rangeVal, "km", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("range") })
    }
}

@Composable
private fun ChargingPredictionContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.SoC, Sid.AvailableEnergy, Sid.ChargingPower, Sid.AvailableChargingPower,
            Sid.DcPowerIn, Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.MainsActivePower, Sid.HvTemp
        )
    )
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val pwr = (resolveChargingPowerKw(fields) ?: 0.0).coerceAtLeast(0.0)
    val targetCapacityKwh = 22.0
    val targets = listOf(50, 70, 80, 90, 100)

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_chg_eta_header))
        KeyValueRow(stringResource(R.string.ui_chg_current_soc), if (!soc.isNaN()) String.format(Locale.US, "%.1f %%", soc) else "--", onClick = { onExplainMetric("soc") })
        KeyValueRow(stringResource(R.string.ui_chg_current_ac_power), String.format(Locale.US, "%.1f kW", pwr), onClick = { onExplainMetric("charging_power") })
        KeyValueRow(stringResource(R.string.ui_drv_battery_temp), "${fields[Sid.HvTemp]?.format(1) ?: "--"} °C", onClick = { onExplainMetric("hv_temp") })
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
        targets.forEachIndexed { idx, target ->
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
            if (idx < targets.lastIndex) {
                HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
            }
        }
    }
}

@Composable
private fun ChargingGraphsContent() {
    ObserveBcbSession()
    ObserveCanFields(
        listOf(Sid.SoC, Sid.ChargingPower, Sid.DcPowerIn, Sid.ACPilotAmps, Sid.ACPilot, Sid.AvailableEnergy, Sid.HvTemp)
    )
    val history by CanzeFieldBridge.history.collectAsState()
    val curvePoints by ChargingCurveTracker.points.collectAsState()
    val colors = CanzeTokens.colors
    CanzeChargingCurveChart(
        title = stringResource(R.string.ui_chg_curve_title),
        points = curvePoints
    )
    CanzeLineChart(
        title = stringResource(R.string.ui_chg_chart_power_pilot),
        series = listOf(
            ChartSeries(
                label = stringResource(R.string.ui_chg_chart_power),
                points = history[Sid.ChargingPower].orEmpty().ifEmpty { history[Sid.DcPowerIn].orEmpty() },
                color = colors.charge,
                unit = "kW",
                decimals = 1
            ),
            ChartSeries(
                label = stringResource(R.string.ui_chg_chart_pilot),
                points = history[Sid.ACPilotAmps].orEmpty().ifEmpty { history[Sid.ACPilot].orEmpty() },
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
    val historySids = buildList {
        for (i in 0 until 10) {
            add(Sid.Preamble_KM + (240 - i * 24))
            add(Sid.Preamble_END + (96 - i * 8))
            add(Sid.Preamble_TYP + (96 - i * 8))
            add(Sid.Preamble_SOC + (168 - i * 16))
            add(Sid.Preamble_TMP + (96 - i * 8))
            add(Sid.Preamble_DUR + (168 - i * 16))
        }
    }
    val summarySids = listOf(Sid.Total_kWh, Sid.Counter_Full, Sid.Counter_Partial, Sid.HvKilometers)
    val fields = ObserveCanFields(summarySids + historySids, intervalMs = 15_000)

    val endLabels = stringArrayResource(R.array.list_ChargingHistEnd)
    val typeLabels = stringArrayResource(R.array.list_ChargingHistTyp)
    val colors = CanzeTokens.colors

    data class BmsHistoryRow(
        val index: Int,
        val odometerKm: Int?,
        val endSoc: Int?,
        val tempC: Int?,
        val durationMin: Int?,
        val endCode: Int?,
        val typeCode: Int?
    )

    val rows = (0 until 10).mapNotNull { i ->
        val km = fields[Sid.Preamble_KM + (240 - i * 24)]?.takeIf { it.isValid }?.value?.toInt()
        val end = fields[Sid.Preamble_END + (96 - i * 8)]?.takeIf { it.isValid }?.value?.toInt()
        val typ = fields[Sid.Preamble_TYP + (96 - i * 8)]?.takeIf { it.isValid }?.value?.toInt()
        val soc = fields[Sid.Preamble_SOC + (168 - i * 16)]?.takeIf { it.isValid }?.value?.toInt()
        val tmp = fields[Sid.Preamble_TMP + (96 - i * 8)]?.takeIf { it.isValid }?.value?.toInt()
        val dur = fields[Sid.Preamble_DUR + (168 - i * 16)]?.takeIf { it.isValid }?.value?.toInt()
        val hasData = (km != null && km > 0) || (soc != null && soc > 0) || (dur != null && dur > 0)
        if (hasData) BmsHistoryRow(i + 1, km, soc, tmp, dur, end, typ) else null
    }

    CanzeCard {
        SectionHeader(stringResource(R.string.ui_chg_evc_summary))
        KeyValueRow(stringResource(R.string.ui_chg_total_kwh), "${fields[Sid.Total_kWh]?.format(1) ?: "--"} kWh")
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_full_count), fields[Sid.Counter_Full]?.formatInt() ?: "--")
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_partial_count), fields[Sid.Counter_Partial]?.formatInt() ?: "--")
        HorizontalDivider(color = colors.borderSubtle)
        KeyValueRow(stringResource(R.string.ui_chg_battery_odo), "${fields[Sid.HvKilometers]?.formatInt() ?: "--"} km")
    }

    CanzeCard {
        SectionHeader(stringResource(R.string.header_ChargingHistory))
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.ui_chg_history_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            rows.forEachIndexed { idx, row ->
                if (idx > 0) {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = colors.borderSubtle)
                    Spacer(Modifier.height(6.dp))
                }
                val endText = row.endCode?.takeIf { it in endLabels.indices }?.let { endLabels[it] } ?: "--"
                val typeText = row.typeCode?.takeIf { it in typeLabels.indices }?.let { typeLabels[it] } ?: "--"
                val durText = row.durationMin?.let { mins ->
                    if (mins >= 60) String.format(Locale.getDefault(), "%dh %02dm", mins / 60, mins % 60)
                    else "$mins min"
                } ?: "--"
                val odoText = row.odometerKm?.let { String.format(Locale.getDefault(), "%,d km", it) } ?: "--"
                val socText = row.endSoc?.let { "$it %" } ?: "--"
                val tempText = row.tempC?.let { "$it °C" } ?: "--"
                val badgeColor = when (row.endCode) {
                    0 -> colors.ok
                    1, 2 -> colors.warn
                    3 -> colors.critical
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val badgeBg = when (row.endCode) {
                    0 -> colors.okDim
                    1, 2 -> colors.warnDim
                    3 -> colors.criticalDim
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "#${row.index} • $odoText",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        StatusBadge(
                            text = "$typeText · $endText",
                            color = badgeColor,
                            backgroundColor = badgeBg
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${stringResource(R.string.label_EndSoc)}: $socText",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.charge,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${stringResource(R.string.label_HistDuration)}: $durText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${stringResource(R.string.label_EndBatteryTemp)}: $tempText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChargingTechContent(onExplainMetric: (String) -> Unit) {
    ObserveBcbSession()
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
    val mainsTypeLabels = stringArrayResource(R.array.list_MainsCurrentType)
    val supervisorLabels = stringArrayResource(R.array.list_SupervisorState)
    val completionLabels = stringArrayResource(R.array.list_CompletionStatus)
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
        KeyValueRow(stringResource(R.string.ui_chg_mains_type), formatEnumField(fields[Sid.MainsCurrentType]?.value, mainsTypeLabels))
        KeyValueRow(stringResource(R.string.ui_chg_supervisor_state), formatEnumField(fields[Sid.SupervisorState]?.value, supervisorLabels))
        KeyValueRow(stringResource(R.string.ui_chg_completion_status), formatEnumField(fields[Sid.CompletionStatus]?.value, completionLabels))
    }
}
