package lu.fisch.canze.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.telemetry.DrivingTripTracker
import lu.fisch.canze.telemetry.RangeEstimator
import lu.fisch.canze.ui.components.BiDirectionalPowerBar
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.CanzeLineChart
import lu.fisch.canze.ui.components.ChartSeries
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.LinearGaugeBar
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.components.niceCeil
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.util.Locale

private const val ZOE_REDUCTION_RATIO = 9.32

internal val DRIVING_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_drv_tab_cockpit, Icons.Filled.Speed),
    SubtabIconItem(R.string.ui_drv_tab_overview, Icons.Filled.Dashboard),
    SubtabIconItem(R.string.ui_drv_tab_consumption, Icons.Filled.ElectricBolt),
    SubtabIconItem(R.string.ui_drv_tab_range, Icons.Filled.Route),
    SubtabIconItem(R.string.ui_drv_tab_braking, Icons.Filled.StopCircle),
    SubtabIconItem(R.string.ui_drv_tab_avg_speed, Icons.Filled.Timer)
)

@Composable
fun DrivingHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabCount = DRIVING_SUBTABS.size
    val pagerState = rememberLoopingPagerState(initialTab = selectedTab, tabCount = tabCount)

    SyncLoopingPager(
        pagerState = pagerState,
        selectedTab = selectedTab,
        tabCount = tabCount,
        onPageSettled = { settledTab ->
            onSelectTab(settledTab)
            onActiveScreenChanged(routeKeyForDrivingTab(settledTab))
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
                items = DRIVING_SUBTABS,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForDrivingTab(idx))
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { virtualPage ->
            when (loopingActualTab(virtualPage, tabCount)) {
                0 -> CockpitDashContent(onExplainMetric, isLandscape)
                1 -> DrivingOverviewContent(onExplainMetric, isLandscape)
                2 -> ConsumptionContent(onExplainMetric, isLandscape)
                3 -> RangeContent(onExplainMetric, isLandscape)
                4 -> BrakingContent(onExplainMetric, isLandscape)
                5 -> SpeedControlContent(onExplainMetric, isLandscape)
            }
        }
    }
}

internal fun routeKeyForDrivingTab(idx: Int): String = when (idx) {
    0 -> "cockpit"
    1 -> "driving"
    2 -> "consumption"
    3 -> "range"
    4 -> "braking"
    else -> "speedcontrol"
}

/**
 * ZOE Q210 sign convention:
 *   V * A / 1000.0 is negative during driving/discharge, positive during regen/charging.
 *   We invert it so positive = power draw (odběr), negative = regen (rekuperace).
 */
private fun computeDrivePowerKw(hvV: Double, hvA: Double): Double {
    return if (!hvV.isNaN() && !hvA.isNaN() && hvV.isFinite() && hvA.isFinite()) {
        -(hvV * hvA) / 1000.0
    } else {
        0.0
    }
}

private fun formatTripSubtitle(distKm: Double, movingTimeMs: Long): String {
    val mins = (movingTimeMs / 60_000L).toInt()
    return String.format(Locale.US, "Trip %.1f km • %d min", distKm, mins)
}

@Composable
private fun CockpitDashContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(
        listOf(
            Sid.RealSpeed, Sid.SoC, Sid.RealSoC, Sid.RangeEstimate,
            Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.AverageConsumption, Sid.AvailableEnergy, Sid.EVC_Odometer, Sid.HvTemp, Sid.SOH
        )
    )
    val tripState by DrivingTripTracker.state.collectAsState()
    val history by CanzeFieldBridge.history.collectAsState()
    val colors = CanzeTokens.colors

    val hvV = fields[Sid.TractionBatteryVoltage]?.value ?: Double.NaN
    val hvA = fields[Sid.TractionBatteryCurrent]?.value ?: Double.NaN
    val drivePowerKw = computeDrivePowerKw(hvV, hvA)
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val carAvg = fields[Sid.AverageConsumption]?.value?.takeIf { !it.isNaN() && it > 0.0 }
        ?: tripState.lastCarAvgConsumption

    val effRange = RangeEstimator.resolveEffectiveRangeKm(
        rawRangeKm = fields[Sid.RangeEstimate]?.takeIf { it.isValid }?.value,
        availEnergyKwh = fields[Sid.AvailableEnergy]?.takeIf { it.isValid }?.value,
        soc = soc.takeIf { !it.isNaN() },
        soh = fields[Sid.SOH]?.takeIf { it.isValid }?.value,
        tripAvgCons = tripState.tripAvgConsumptionKwh100,
        carAvgCons = carAvg
    )
    val rangeText = effRange?.let {
        (if (it.isEstimated) "~" else "") + String.format(Locale.US, "%.0f", it.km)
    } ?: "--"

    val hvTempText = fields[Sid.HvTemp]?.format(1) ?: "--"
    val speedText = fields[Sid.RealSpeed]?.formatInt() ?: "--"
    val socText = if (!soc.isNaN()) String.format(Locale.US, "%.1f", soc) else "--"
    val powerText = if (!hvV.isNaN() && !hvA.isNaN()) String.format(Locale.US, "%+.1f", drivePowerKw) else "--"
    val avgSpeedText = tripState.tripAvgSpeedKmh?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val tripDistText = if (tripState.tripDistanceKm >= 0.05) String.format(Locale.US, "%.1f", tripState.tripDistanceKm) else "0.0"
    val tripConsText = (tripState.tripAvgConsumptionKwh100 ?: carAvg)?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val instantCons = tripState.instantConsumptionKwh100
    val rolling1kmText = instantCons?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val instantAccent = when {
        instantCons != null && instantCons < -0.2 -> colors.ok
        else -> colors.warn
    }

    val powerAccent = when {
        drivePowerKw < -0.2 -> colors.ok
        drivePowerKw > 0.2 -> colors.charge
        else -> null
    }
    val socColor = when {
        soc.isNaN() -> MaterialTheme.colorScheme.onSurface
        soc < 15.0 -> colors.critical
        soc < 30.0 -> colors.warn
        else -> colors.ok
    }

    val rawRangePoints = tripState.tripRangeSeries.ifEmpty { history[Sid.RangeEstimate].orEmpty() }
    val rangePoints = rawRangePoints.filter { it.value in 0.0..999.0 }
    val maxRangeScale = niceCeil(
        value = maxOf(
            tripState.tripStartRangeKm ?: 0.0,
            rangePoints.maxOfOrNull { it.value } ?: 0.0,
            effRange?.km ?: 0.0
        ),
        step = 10.0,
        minVal = 20.0
    )
    val tripMins = (tripState.tripMovingTimeMs / 60_000L).toInt()
    val tripSubtitle = if (tripState.tripDistanceKm >= 0.05) {
        stringResource(R.string.ui_drv_trip_subtitle_fmt, String.format(Locale.US, "%.1f", tripState.tripDistanceKm), tripMins)
    } else {
        null
    }

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1.05f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CanzeCard(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    onClick = { onExplainMetric("soc") }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Text(
                                stringResource(R.string.ui_drv_speed_upper),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    speedText,
                                    style = MaterialTheme.typography.headlineLarge,
                                    modifier = Modifier.alignByBaseline()
                                )
                                Text(
                                    " km/h",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                stringResource(R.string.ui_drv_soc_short_upper),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    socText,
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = socColor,
                                    modifier = Modifier.alignByBaseline()
                                )
                                Text(
                                    " %",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                stringResource(R.string.ui_drv_range_upper),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    rangeText,
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = colors.ok,
                                    modifier = Modifier.alignByBaseline()
                                )
                                Text(
                                    " km",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    BiDirectionalPowerBar(powerKw = drivePowerKw)
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricTile(
                        label = stringResource(R.string.ui_drv_trip_distance),
                        value = tripDistText,
                        unit = "km",
                        modifier = Modifier.weight(1f),
                        accentColor = colors.ok,
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("range") }
                    )
                    MetricTile(
                        label = stringResource(R.string.ui_drv_trip_avg_speed),
                        value = avgSpeedText,
                        unit = "km/h",
                        modifier = Modifier.weight(1f),
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("consumption") }
                    )
                    MetricTile(
                        label = stringResource(R.string.ui_drv_current_power),
                        value = powerText,
                        unit = "kW",
                        modifier = Modifier.weight(1f),
                        accentColor = powerAccent,
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("power") }
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricTile(
                        label = stringResource(R.string.ui_drv_trip_avg_cons),
                        value = tripConsText,
                        unit = "kWh/100",
                        modifier = Modifier.weight(1f),
                        accentColor = colors.charge,
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("consumption") }
                    )
                    MetricTile(
                        label = stringResource(R.string.ui_drv_rolling_1km_cons),
                        value = rolling1kmText,
                        unit = "kWh/100",
                        modifier = Modifier.weight(1f),
                        accentColor = instantAccent,
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("consumption") }
                    )
                    MetricTile(
                        label = stringResource(R.string.ui_drv_battery_temp),
                        value = hvTempText,
                        unit = "°C",
                        modifier = Modifier.weight(1f),
                        compact = true,
                        fillHeight = true,
                        onClick = { onExplainMetric("hv_temp") }
                    )
                }
            }

            CanzeLineChart(
                title = stringResource(R.string.ui_drv_chart_range_title),
                subtitle = tripSubtitle,
                series = listOf(
                    ChartSeries(
                        label = stringResource(R.string.ui_chg_range),
                        points = rangePoints,
                        color = colors.ok,
                        unit = "km",
                        yMin = 0.0,
                        yMax = maxRangeScale,
                        decimals = 0
                    )
                ),
                compact = true,
                fillHeight = true,
                dualAxis = false,
                modifier = Modifier.weight(0.95f).fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CanzeCard(onClick = { onExplainMetric("soc") }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            stringResource(R.string.ui_drv_speed_upper),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                speedText,
                                style = MaterialTheme.typography.displayMedium,
                                modifier = Modifier.alignByBaseline()
                            )
                            Text(
                                " km/h",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            stringResource(R.string.ui_drv_soc_short_upper),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                socText,
                                style = MaterialTheme.typography.displayMedium,
                                color = socColor,
                                modifier = Modifier.alignByBaseline()
                            )
                            Text(
                                " %",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            stringResource(R.string.ui_drv_range_upper),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                rangeText,
                                style = MaterialTheme.typography.displayMedium,
                                color = colors.ok,
                                modifier = Modifier.alignByBaseline()
                            )
                            Text(
                                " km",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.alignByBaseline()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                BiDirectionalPowerBar(powerKw = drivePowerKw)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.ui_drv_trip_distance),
                    value = tripDistText,
                    unit = "km",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = colors.ok,
                    onClick = { onExplainMetric("range") }
                )
                MetricTile(
                    label = stringResource(R.string.ui_drv_trip_avg_speed),
                    value = avgSpeedText,
                    unit = "km/h",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { onExplainMetric("consumption") }
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.ui_drv_trip_avg_cons),
                    value = tripConsText,
                    unit = "kWh/100",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = colors.charge,
                    onClick = { onExplainMetric("consumption") }
                )
                MetricTile(
                    label = stringResource(R.string.ui_drv_rolling_1km_cons),
                    value = rolling1kmText,
                    unit = "kWh/100",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = instantAccent,
                    onClick = { onExplainMetric("consumption") }
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.ui_drv_current_power),
                    value = powerText,
                    unit = "kW",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = powerAccent,
                    onClick = { onExplainMetric("power") }
                )
                MetricTile(
                    label = stringResource(R.string.ui_drv_battery_temp),
                    value = hvTempText,
                    unit = "°C",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { onExplainMetric("hv_temp") }
                )
            }

            CanzeLineChart(
                title = stringResource(R.string.ui_drv_chart_range_title),
                subtitle = tripSubtitle,
                series = listOf(
                    ChartSeries(
                        label = stringResource(R.string.ui_chg_range),
                        points = rangePoints,
                        color = colors.ok,
                        unit = "km",
                        yMin = 0.0,
                        yMax = maxRangeScale,
                        decimals = 0
                    )
                ),
                heightDp = 120,
                compact = true,
                dualAxis = false
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DrivingOverviewContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(
        listOf(
            Sid.SoC, Sid.RealSoC, Sid.RangeEstimate, Sid.RealSpeed,
            Sid.TractionBatteryVoltage, Sid.TractionBatteryCurrent,
            Sid.AverageConsumption, Sid.AvailableEnergy, Sid.HvTemp,
            Sid.SOH, Sid.Pedal, Sid.EVC_Odometer
        )
    )
    val colors = CanzeTokens.colors
    val tripState by DrivingTripTracker.state.collectAsState()
    val soc = fields[Sid.SoC]?.value ?: Double.NaN
    val hvV = fields[Sid.TractionBatteryVoltage]?.value ?: Double.NaN
    val hvA = fields[Sid.TractionBatteryCurrent]?.value ?: Double.NaN
    val drivePowerKw = computeDrivePowerKw(hvV, hvA)
    val effRange = RangeEstimator.resolveEffectiveRangeKm(
        rawRangeKm = fields[Sid.RangeEstimate]?.takeIf { it.isValid }?.value,
        availEnergyKwh = fields[Sid.AvailableEnergy]?.takeIf { it.isValid }?.value,
        soc = soc.takeIf { !it.isNaN() },
        soh = fields[Sid.SOH]?.takeIf { it.isValid }?.value,
        tripAvgCons = tripState.tripAvgConsumptionKwh100,
        carAvgCons = fields[Sid.AverageConsumption]?.takeIf { it.isValid }?.value ?: tripState.lastCarAvgConsumption
    )
    val ovRangeText = effRange?.let {
        (if (it.isEstimated) "~" else "") + String.format(Locale.US, "%.0f km", it.km)
    } ?: "-- km"

    val heroCard: @Composable (Modifier) -> Unit = { mod ->
        CanzeCard(modifier = mod, onClick = { onExplainMetric("soc") }) {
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
                            style = if (isLandscape) MaterialTheme.typography.displayMedium else NumericStyles.HeroValue,
                            modifier = Modifier.alignByBaseline()
                        )
                        Text(
                            text = " %",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.alignByBaseline()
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
                        text = ovRangeText,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.ok
                    )
                }
            }
            Spacer(Modifier.height(if (isLandscape) 6.dp else 10.dp))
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
            Spacer(Modifier.height(if (isLandscape) 8.dp else 12.dp))
            BiDirectionalPowerBar(powerKw = drivePowerKw)
        }
    }

    if (isLandscape) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            heroCard(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricTile(stringResource(R.string.ui_drv_speed), fields[Sid.RealSpeed]?.formatInt() ?: "--", "km/h", Modifier.weight(1f), compact = true, fillHeight = true, onClick = { onExplainMetric("power") })
                MetricTile(stringResource(R.string.ui_drv_consumption), fields[Sid.AverageConsumption]?.format(1) ?: "--", "kWh/100", Modifier.weight(1f), compact = true, fillHeight = true, onClick = { onExplainMetric("consumption") })
                MetricTile(stringResource(R.string.ui_drv_battery_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f), accentColor = colors.charge, compact = true, fillHeight = true, onClick = { onExplainMetric("hv_temp") })
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricTile(stringResource(R.string.ui_drv_health_soh), fields[Sid.SOH]?.formatInt() ?: "--", "%", Modifier.weight(1f), accentColor = colors.ok, compact = true, fillHeight = true, onClick = { onExplainMetric("soh") })
                MetricTile(stringResource(R.string.ui_drv_pedal), fields[Sid.Pedal]?.formatInt() ?: "--", "%", Modifier.weight(1f), compact = true, fillHeight = true, onClick = { onExplainMetric("power") })
                MetricTile(stringResource(R.string.ui_drv_odometer), fields[Sid.EVC_Odometer]?.formatInt() ?: "--", "km", Modifier.weight(1f), compact = true, fillHeight = true, onClick = { onExplainMetric("range") })
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            heroCard(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.ui_drv_speed), fields[Sid.RealSpeed]?.formatInt() ?: "--", "km/h", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("power") })
                MetricTile(stringResource(R.string.ui_drv_consumption), fields[Sid.AverageConsumption]?.format(1) ?: "--", "kWh/100", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("consumption") })
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.ui_drv_battery_temp), fields[Sid.HvTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f).fillMaxHeight(), accentColor = colors.charge, onClick = { onExplainMetric("hv_temp") })
                MetricTile(stringResource(R.string.ui_drv_health_soh), fields[Sid.SOH]?.formatInt() ?: "--", "%", Modifier.weight(1f).fillMaxHeight(), accentColor = colors.ok, onClick = { onExplainMetric("soh") })
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.ui_drv_pedal), fields[Sid.Pedal]?.formatInt() ?: "--", "%", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("power") })
                MetricTile(stringResource(R.string.ui_drv_odometer), fields[Sid.EVC_Odometer]?.formatInt() ?: "--", "km", Modifier.weight(1f).fillMaxHeight(), onClick = { onExplainMetric("range") })
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ConsumptionContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(
        listOf(
            Sid.AverageConsumption, Sid.BestAverageConsumption, Sid.WorstAverageConsumption,
            Sid.RealSpeed, Sid.TotalPositiveTorque, Sid.TotalNegativeTorque,
            Sid.PEBTorque, Sid.MeanEffectiveTorque, Sid.TripMeterB, Sid.TripEnergyB
        )
    )
    val tripState by DrivingTripTracker.state.collectAsState()
    val history by CanzeFieldBridge.history.collectAsState()
    val colors = CanzeTokens.colors

    // Retain consumption values across disconnect using DrivingTripTracker fallback
    val avgCons = fields[Sid.AverageConsumption]?.value?.takeIf { !it.isNaN() && it > 0.0 }
        ?: tripState.lastCarAvgConsumption
    val bestCons = fields[Sid.BestAverageConsumption]?.value?.takeIf { !it.isNaN() && it > 0.5 }
        ?: tripState.lastBestAvgConsumption
    val worstConsRaw = fields[Sid.WorstAverageConsumption]?.value?.takeIf { !it.isNaN() && it >= 5.0 }
        ?: tripState.lastWorstAvgConsumption?.takeIf { it >= 5.0 }
    val worstCons = worstConsRaw?.takeIf { bestCons == null || it >= bestCons }

    // Reliable wheel torque computation for ZOE Q210
    val posTorque = fields[Sid.TotalPositiveTorque]?.value?.takeIf { !it.isNaN() && it.isFinite() }
    val negTorque = fields[Sid.TotalNegativeTorque]?.value?.takeIf { !it.isNaN() && it.isFinite() }
    val pebTorque = fields[Sid.PEBTorque]?.value?.takeIf { !it.isNaN() && it.isFinite() }
    val meanTorque = fields[Sid.MeanEffectiveTorque]?.value?.takeIf { !it.isNaN() && it.isFinite() }
    val wheelTorqueNm: Double? = when {
        posTorque != null || negTorque != null -> (posTorque ?: 0.0) - (negTorque ?: 0.0)
        pebTorque != null -> pebTorque * ZOE_REDUCTION_RATIO
        meanTorque != null -> meanTorque * ZOE_REDUCTION_RATIO
        else -> null
    }

    val avgText = avgCons?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val bestText = bestCons?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val worstText = worstCons?.let { String.format(Locale.US, "%.1f", it) } ?: "--"
    val torqueText = wheelTorqueNm?.let { String.format(Locale.US, "%.0f", it) } ?: "--"

    val speedPts = history[Sid.RealSpeed].orEmpty()
    val consPts = history[Sid.AverageConsumption].orEmpty().filter { it.value > 0.5 && it.value <= 99.9 }
    val maxSpeedScale = niceCeil(speedPts.maxOfOrNull { it.value } ?: 0.0, 20.0, minVal = 60.0)
    val maxConsScale = niceCeil(consPts.maxOfOrNull { it.value } ?: 0.0, 5.0, minVal = 25.0)

    val chart: @Composable (Int, Boolean, Boolean, Modifier) -> Unit = { heightDp, compact, fillHeight, mod ->
        CanzeLineChart(
            title = stringResource(R.string.ui_drv_chart_speed_cons),
            series = listOf(
                ChartSeries(
                    label = stringResource(R.string.ui_drv_speed),
                    points = speedPts,
                    color = colors.charge,
                    unit = "km/h",
                    yMin = 0.0,
                    yMax = maxSpeedScale,
                    decimals = 0
                ),
                ChartSeries(
                    label = stringResource(R.string.ui_drv_consumption),
                    points = consPts,
                    color = colors.warn,
                    unit = "kWh/100",
                    yMin = 0.0,
                    yMax = maxConsScale,
                    decimals = 1
                )
            ),
            modifier = mod,
            heightDp = heightDp,
            compact = compact,
            fillHeight = fillHeight,
            dualAxis = true
        )
    }

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(0.95f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetricTile(
                        label = stringResource(R.string.ui_drv_avg_consumption),
                        value = avgText,
                        unit = "kWh/100",
                        modifier = Modifier.weight(1f),
                        accentColor = colors.charge,
                        fillHeight = true,
                        onClick = { onExplainMetric("consumption") }
                    )
                    MetricTile(
                        label = stringResource(R.string.ui_drv_wheel_torque),
                        value = torqueText,
                        unit = "Nm",
                        modifier = Modifier.weight(1f),
                        fillHeight = true,
                        onClick = { onExplainMetric("power") }
                    )
                }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetricTile(stringResource(R.string.ui_drv_best_avg), bestText, "kWh/100", Modifier.weight(1f), accentColor = colors.ok, fillHeight = true)
                    MetricTile(stringResource(R.string.ui_drv_worst_avg), worstText, "kWh/100", Modifier.weight(1f), accentColor = colors.warn, fillHeight = true)
                }
            }
            chart(185, true, true, Modifier.weight(1.05f).fillMaxHeight())
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    label = stringResource(R.string.ui_drv_avg_consumption),
                    value = avgText,
                    unit = "kWh/100",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = colors.charge,
                    onClick = { onExplainMetric("consumption") }
                )
                MetricTile(
                    label = stringResource(R.string.ui_drv_wheel_torque),
                    value = torqueText,
                    unit = "Nm",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    onClick = { onExplainMetric("power") }
                )
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.ui_drv_best_avg), bestText, "kWh/100", Modifier.weight(1f).fillMaxHeight(), accentColor = colors.ok)
                MetricTile(stringResource(R.string.ui_drv_worst_avg), worstText, "kWh/100", Modifier.weight(1f).fillMaxHeight(), accentColor = colors.warn)
            }
            chart(150, false, false, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RangeContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(
        listOf(Sid.RangeEstimate, Sid.AvailableEnergy, Sid.AverageConsumption, Sid.SoC, Sid.SOH)
    )
    val tripState by DrivingTripTracker.state.collectAsState()
    val history by CanzeFieldBridge.history.collectAsState()
    var destKmText by remember { mutableStateOf("40") }
    val rawRange = fields[Sid.RangeEstimate]?.takeIf { it.isValid }?.value
    val availE = fields[Sid.AvailableEnergy]?.value ?: Double.NaN
    val socVal = fields[Sid.SoC]?.takeIf { it.isValid }?.value
    val sohVal = fields[Sid.SOH]?.takeIf { it.isValid }?.value
    val avgCons = fields[Sid.AverageConsumption]?.value?.takeIf { !it.isNaN() && it > 1.0 }
        ?: tripState.lastCarAvgConsumption
        ?: 15.0
    val effRange = RangeEstimator.resolveEffectiveRangeKm(
        rawRangeKm = rawRange,
        availEnergyKwh = availE.takeIf { !it.isNaN() },
        soc = socVal,
        soh = sohVal,
        tripAvgCons = tripState.tripAvgConsumptionKwh100,
        carAvgCons = avgCons
    )
    val carRange = effRange?.km ?: Double.NaN
    val canzeRange = if (!availE.isNaN() && avgCons > 1.0) (availE / avgCons) * 100.0 else Double.NaN
    val destKm = destKmText.toDoubleOrNull() ?: 0.0
    val atDest = if (!carRange.isNaN()) carRange - destKm else Double.NaN
    val colors = CanzeTokens.colors

    val energyPoints = tripState.tripEnergySeries.ifEmpty { history[Sid.AvailableEnergy].orEmpty() }
    val socPoints = tripState.tripSocSeries.ifEmpty { history[Sid.SoC].orEmpty() }
    val tripSubtitle = if (tripState.tripDistanceKm >= 0.05) {
        val mins = (tripState.tripMovingTimeMs / 60_000L).toInt()
        stringResource(R.string.ui_drv_trip_subtitle_fmt, String.format(Locale.US, "%.1f", tripState.tripDistanceKm), mins)
    } else {
        stringResource(R.string.ui_drv_trip_history_label)
    }

    val chart: @Composable (Int, Boolean, Boolean, Modifier) -> Unit = { heightDp, compact, fillHeight, mod ->
        CanzeLineChart(
            title = stringResource(R.string.ui_drv_avail_energy_trip),
            subtitle = tripSubtitle,
            series = listOf(
                ChartSeries(
                    label = stringResource(R.string.ui_drv_energy),
                    points = energyPoints,
                    color = colors.ok,
                    unit = "kWh",
                    yMin = 0.0,
                    yMax = 22.0,
                    decimals = 1
                ),
                ChartSeries(
                    label = "SoC",
                    points = socPoints,
                    color = colors.charge,
                    unit = "%",
                    yMin = 0.0,
                    yMax = 100.0,
                    decimals = 0
                )
            ),
            modifier = mod,
            heightDp = heightDp,
            compact = compact,
            fillHeight = fillHeight,
            dualAxis = true,
            leftAxisLabels = listOf("22 kWh", "11 kWh", "0 kWh"),
            rightAxisLabels = listOf("100%", "50%", "0%")
        )
    }

    val controls: @Composable ColumnScope.(Boolean) -> Unit = { expandDestCard ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MetricTile(
                stringResource(R.string.ui_drv_car_estimate),
                effRange?.let { (if (it.isEstimated) "~" else "") + String.format(Locale.US, "%.0f", it.km) } ?: "--",
                "km",
                Modifier.weight(1f).fillMaxHeight(),
                accentColor = colors.ok,
                onClick = { onExplainMetric("range") }
            )
            MetricTile(
                stringResource(R.string.ui_drv_canze_estimate),
                if (!canzeRange.isNaN()) String.format(Locale.US, "%.0f", canzeRange) else "--",
                "km",
                Modifier.weight(1f).fillMaxHeight(),
                accentColor = colors.charge,
                onClick = { onExplainMetric("avail_energy") }
            )
        }

        CanzeCard(
            modifier = if (expandDestCard) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            fillHeight = expandDestCard,
            verticalArrangement = if (expandDestCard) Arrangement.SpaceBetween else Arrangement.Top
        ) {
            SectionHeader(stringResource(R.string.ui_drv_dest_calc))
            OutlinedTextField(
                value = destKmText,
                onValueChange = { destKmText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                label = { Text(stringResource(R.string.ui_drv_dest_distance)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (!expandDestCard) Spacer(Modifier.height(4.dp))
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
    }

    if (isLandscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                controls(true)
            }
            chart(185, true, true, Modifier.weight(1.1f).fillMaxHeight())
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            controls(false)
            chart(150, false, false, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BrakingContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(
        listOf(
            Sid.DriverBrakeWheel_Torque_Request,
            Sid.ElecBrakeWheelsTorqueApplied,
            Sid.TotalPotentialResistiveWheelsTorque,
            Sid.HydraulicTorqueRequest
        )
    )
    val colors = CanzeTokens.colors
    val req = fields[Sid.DriverBrakeWheel_Torque_Request]?.takeIf { it.isValid }?.value
    val elec = fields[Sid.ElecBrakeWheelsTorqueApplied]?.takeIf { it.isValid }?.value
    val friction = if (req != null && elec != null) (req - elec).coerceAtLeast(0.0) else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
    ) {
        CanzeCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (isLandscape) 8.dp else 12.dp)) {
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
                if (friction != null) String.format(Locale.US, "%.0f Nm", friction) else "--",
                valueColor = if (friction != null && friction > 50.0) colors.warn else MaterialTheme.colorScheme.onSurface
            )
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(
                stringResource(R.string.ui_drv_hydraulic_req),
                "${fields[Sid.HydraulicTorqueRequest]?.formatInt() ?: "--"} Nm"
            )
            Spacer(Modifier.height(8.dp))
            LinearGaugeBar(
                label = stringResource(R.string.ui_drv_regen_share),
                valueText = if (req != null && elec != null && req > 1.0) String.format(Locale.US, "%.0f %%", (elec / req * 100.0).coerceIn(0.0, 100.0)) else "--",
                fraction = if (req != null && elec != null && req > 1.0) (elec / req).toFloat().coerceIn(0f, 1f) else 0f,
                barColor = colors.ok
            )
        }
        OutlinedButton(onClick = { onExplainMetric("power") }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ui_drv_how_regen_works))
        }
    }
}

@Composable
private fun SpeedControlContent(
    onExplainMetric: (String) -> Unit,
    isLandscape: Boolean
) {
    val fields = ObserveCanFields(listOf(Sid.RealSpeed, Sid.EVC_Odometer))
    var startTimeMs by remember { mutableLongStateOf(0L) }
    var startOdo by remember { mutableDoubleStateOf(0.0) }
    var measurePhase by remember { mutableIntStateOf(0) } // 0=idle, 1=running, 2=finished, 3=reset
    var finishedDistKm by remember { mutableDoubleStateOf(0.0) }
    var avgSpeedText by remember { mutableStateOf("--") }

    val statusText = when (measurePhase) {
        1 -> stringResource(R.string.ui_drv_measuring_from_fmt, String.format(Locale.US, "%.1f", startOdo))
        2 -> stringResource(R.string.ui_drv_finished_dist_fmt, String.format(Locale.US, "%.2f", finishedDistKm))
        3 -> stringResource(R.string.ui_drv_reset_done)
        else -> stringResource(R.string.ui_drv_avg_speed_prompt)
    }

    val speed = fields[Sid.RealSpeed]?.formatInt() ?: "--"
    val odo = fields[Sid.EVC_Odometer]?.value ?: Double.NaN

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
    ) {
        CanzeCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (isLandscape) 8.dp else 12.dp)) {
            SectionHeader(stringResource(R.string.ui_drv_avg_speed_header))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(stringResource(R.string.ui_drv_current_speed), speed, "km/h", modifier = Modifier.weight(1f).fillMaxHeight())
                MetricTile(
                    stringResource(R.string.ui_drv_section_avg_speed),
                    avgSpeedText,
                    "km/h",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    accentColor = CanzeTokens.colors.charge,
                    onClick = { onExplainMetric("consumption") }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(statusText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        if (startTimeMs == 0L) {
                            startTimeMs = now
                            startOdo = if (!odo.isNaN()) odo else 0.0
                            measurePhase = 1
                        } else {
                            val hours = (now - startTimeMs) / 3_600_000.0
                            val dist = if (!odo.isNaN()) (odo - startOdo).coerceAtLeast(0.0) else 0.0
                            avgSpeedText = if (hours > 0.0001) String.format(Locale.US, "%.1f", dist / hours) else "--"
                            finishedDistKm = dist
                            measurePhase = 2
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
                        finishedDistKm = 0.0
                        avgSpeedText = "--"
                        measurePhase = 3
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.ui_drv_reset))
                }
            }
        }
    }
}
