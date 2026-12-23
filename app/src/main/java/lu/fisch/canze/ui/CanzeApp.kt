package lu.fisch.canze.ui

import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import lu.fisch.canze.R
import lu.fisch.canze.bridge.CanzeFieldBridge
import lu.fisch.canze.config.AppConfigStore
import lu.fisch.canze.dtc.DtcGuideRepository
import lu.fisch.canze.help.HelpRepository
import lu.fisch.canze.telemetry.ChargingCurveTracker
import lu.fisch.canze.telemetry.DrivingTripTracker
import lu.fisch.canze.telemetry.LanSyncWorker
import lu.fisch.canze.telemetry.TelemetryCollector
import lu.fisch.canze.ui.components.CanzeTopBar
import lu.fisch.canze.ui.components.ConnectionState
import lu.fisch.canze.ui.components.ExplainBottomSheet
import lu.fisch.canze.ui.components.HelpContent
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SyncVisualState
import lu.fisch.canze.ui.screens.BATTERY_SUBTABS
import lu.fisch.canze.ui.screens.BatteryHubScreen
import lu.fisch.canze.ui.screens.CHARGING_SUBTABS
import lu.fisch.canze.ui.screens.ChargingHubScreen
import lu.fisch.canze.ui.screens.DIAG_SUBTABS
import lu.fisch.canze.ui.screens.DRIVING_SUBTABS
import lu.fisch.canze.ui.screens.DiagnosticsHubScreen
import lu.fisch.canze.ui.screens.DrivingHubScreen
import lu.fisch.canze.ui.screens.ToolsAndSettingsScreen
import lu.fisch.canze.ui.screens.routeKeyForBatteryTab
import lu.fisch.canze.ui.screens.routeKeyForChargingTab
import lu.fisch.canze.ui.screens.routeKeyForDiagnosticsTab
import lu.fisch.canze.ui.screens.routeKeyForDrivingTab
import lu.fisch.canze.ui.theme.CanzeTheme

private data class TopTab(
    val labelRes: Int,
    val icon: ImageVector,
    val defaultHelpKey: String
)

private val TOP_TABS = listOf(
    TopTab(R.string.ui_tab_driving, Icons.Filled.DirectionsCar, "cockpit"),
    TopTab(R.string.ui_tab_charging, Icons.Filled.EvStation, "charging"),
    TopTab(R.string.ui_tab_battery, Icons.Filled.BatteryChargingFull, "battery"),
    TopTab(R.string.ui_tab_diagnostics, Icons.Filled.Build, "dtc"),
    TopTab(R.string.ui_tab_tools, Icons.Filled.Settings, "settings")
)

@Composable
fun CanzeApp() {
    val context = LocalContext.current
    val configStore = remember { AppConfigStore(context) }
    val initialConfig = remember { configStore.load() }

    var darkMode by remember { mutableStateOf(initialConfig.darkMode) }
    var language by remember { mutableStateOf(initialConfig.language) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var drivingTab by remember { mutableIntStateOf(0) }
    var chargingTab by remember { mutableIntStateOf(0) }
    var batteryTab by remember { mutableIntStateOf(0) }
    var diagTab by remember { mutableIntStateOf(0) }
    var activeHelpKey by remember { mutableStateOf(TOP_TABS[0].defaultHelpKey) }
    var sheetContent by remember { mutableStateOf<HelpContent?>(null) }

    val btState by CanzeFieldBridge.connectionState.collectAsState()
    val helpRepo = remember(language) { HelpRepository(context, language) }
    val dtcRepo = remember { DtcGuideRepository.fromContext(context) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    LaunchedEffect(Unit) {
        CanzeFieldBridge.refreshConnectionState()
        TelemetryCollector.start(context)
        DrivingTripTracker.start(context)
        ChargingCurveTracker.init(context)
        if (initialConfig.autoSyncEnabled && initialConfig.apiKey.isNotBlank()) {
            LanSyncWorker.schedulePeriodic(context, initialConfig.wifiOnlySync)
        }
    }

    val btLabel = when (btState) {
        ConnectionState.CONNECTED -> stringResource(R.string.ui_bt_ok)
        ConnectionState.CONNECTING -> stringResource(R.string.ui_bt_connecting)
        ConnectionState.DISCONNECTED -> stringResource(R.string.ui_bt_disconnected)
    }

    val syncState = when {
        !configStore.hasApiKey() -> SyncVisualState.OFFLINE
        configStore.getLastSyncTimeMs() > 0L -> SyncVisualState.OK
        else -> SyncVisualState.IDLE
    }

    CanzeTheme(darkTheme = darkMode) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CanzeTopBar(
                    title = stringResource(TOP_TABS[selectedTab].labelRes),
                    subtitle = null,
                    btState = btState,
                    btLabel = btLabel,
                    syncState = syncState,
                    compact = isLandscape,
                    centerContent = if (isLandscape) {
                        when (selectedTab) {
                            0 -> {
                                {
                                    SubtabIconBar(
                                        items = DRIVING_SUBTABS,
                                        selectedIndex = drivingTab,
                                        onSelect = { idx ->
                                            drivingTab = idx
                                            activeHelpKey = routeKeyForDrivingTab(idx)
                                        },
                                        inline = true
                                    )
                                }
                            }
                            1 -> {
                                {
                                    SubtabIconBar(
                                        items = CHARGING_SUBTABS,
                                        selectedIndex = chargingTab,
                                        onSelect = { idx ->
                                            chargingTab = idx
                                            activeHelpKey = routeKeyForChargingTab(idx)
                                        },
                                        inline = true
                                    )
                                }
                            }
                            2 -> {
                                {
                                    SubtabIconBar(
                                        items = BATTERY_SUBTABS,
                                        selectedIndex = batteryTab,
                                        onSelect = { idx ->
                                            batteryTab = idx
                                            activeHelpKey = routeKeyForBatteryTab(idx)
                                        },
                                        inline = true
                                    )
                                }
                            }
                            3 -> {
                                {
                                    SubtabIconBar(
                                        items = DIAG_SUBTABS,
                                        selectedIndex = diagTab,
                                        onSelect = { idx ->
                                            diagTab = idx
                                            activeHelpKey = routeKeyForDiagnosticsTab(idx)
                                        },
                                        inline = true
                                    )
                                }
                            }
                            else -> null
                        }
                    } else {
                        null
                    },
                    onBtClick = { CanzeFieldBridge.reconnectBluetooth() },
                    onHelpClick = { sheetContent = helpRepo.getScreenHelp(activeHelpKey) }
                )
            },
            bottomBar = {
                if (!isLandscape) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        TOP_TABS.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = {
                                    selectedTab = idx
                                    activeHelpKey = when (idx) {
                                        0 -> routeKeyForDrivingTab(drivingTab)
                                        1 -> routeKeyForChargingTab(chargingTab)
                                        2 -> routeKeyForBatteryTab(batteryTab)
                                        3 -> routeKeyForDiagnosticsTab(diagTab)
                                        else -> tab.defaultHelpKey
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isLandscape) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TOP_TABS.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                modifier = Modifier.weight(1f),
                                selected = selectedTab == idx,
                                onClick = {
                                    selectedTab = idx
                                    activeHelpKey = when (idx) {
                                        0 -> routeKeyForDrivingTab(drivingTab)
                                        1 -> routeKeyForChargingTab(chargingTab)
                                        2 -> routeKeyForBatteryTab(batteryTab)
                                        3 -> routeKeyForDiagnosticsTab(diagTab)
                                        else -> tab.defaultHelpKey
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        0 -> DrivingHubScreen(
                            selectedTab = drivingTab,
                            onSelectTab = { idx ->
                                drivingTab = idx
                                activeHelpKey = routeKeyForDrivingTab(idx)
                            },
                            onExplainMetric = { key -> sheetContent = helpRepo.getMetricHelp(key) },
                            onActiveScreenChanged = { activeHelpKey = it }
                        )
                        1 -> ChargingHubScreen(
                            selectedTab = chargingTab,
                            onSelectTab = { idx ->
                                chargingTab = idx
                                activeHelpKey = routeKeyForChargingTab(idx)
                            },
                            onExplainMetric = { key -> sheetContent = helpRepo.getMetricHelp(key) },
                            onActiveScreenChanged = { activeHelpKey = it }
                        )
                        2 -> BatteryHubScreen(
                            selectedTab = batteryTab,
                            onSelectTab = { idx ->
                                batteryTab = idx
                                activeHelpKey = routeKeyForBatteryTab(idx)
                            },
                            onExplainMetric = { key -> sheetContent = helpRepo.getMetricHelp(key) },
                            onActiveScreenChanged = { activeHelpKey = it }
                        )
                        3 -> DiagnosticsHubScreen(
                            selectedTab = diagTab,
                            onSelectTab = { idx ->
                                diagTab = idx
                                activeHelpKey = routeKeyForDiagnosticsTab(idx)
                            },
                            dtcRepo = dtcRepo,
                            onExplainMetric = { key -> sheetContent = helpRepo.getMetricHelp(key) },
                            onActiveScreenChanged = { activeHelpKey = it }
                        )
                        4 -> ToolsAndSettingsScreen(
                            darkMode = darkMode,
                            onToggleDarkMode = {
                                darkMode = it
                                configStore.updateDarkMode(it)
                            },
                            language = language,
                            onSelectLanguage = { lang ->
                                language = lang
                                configStore.updateLanguage(lang)
                                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
                            },
                            onReconnectBt = { CanzeFieldBridge.reconnectBluetooth() },
                            onOpenHelp = { key -> sheetContent = helpRepo.getScreenHelp(key) }
                        )
                    }
                }
            }
        }

        sheetContent?.let { content ->
            ExplainBottomSheet(content = content, onDismiss = { sheetContent = null })
        }
    }
}
