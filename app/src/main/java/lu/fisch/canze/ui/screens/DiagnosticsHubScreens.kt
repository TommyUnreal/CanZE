package lu.fisch.canze.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import lu.fisch.canze.ui.components.loopingActualTab
import lu.fisch.canze.ui.components.loopingNearestTargetPage
import lu.fisch.canze.ui.components.rememberLoopingPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import lu.fisch.canze.R
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.dtc.DiagnosticsCacheStore
import lu.fisch.canze.dtc.DtcGuideEntry
import lu.fisch.canze.dtc.DtcGuideRepository
import lu.fisch.canze.dtc.EcuScanner
import lu.fisch.canze.dtc.ScanProgress
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val DIAG_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_diag_tab_dtc, Icons.Filled.WarningAmber),
    SubtabIconItem(R.string.ui_diag_tab_tpms, Icons.Filled.TireRepair),
    SubtabIconItem(R.string.ui_diag_tab_climate, Icons.Filled.AcUnit),
    SubtabIconItem(R.string.ui_diag_tab_firmware, Icons.Filled.Memory)
)

internal fun routeKeyForDiagnosticsTab(idx: Int): String = when (idx) {
    0 -> "dtc"
    1 -> "tires"
    2 -> "climate"
    else -> "firmware"
}

private fun formatScanTime(ms: Long): String {
    if (ms <= 0L) return "--"
    val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}

@Composable
fun DiagnosticsHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    dtcRepo: DtcGuideRepository,
    onOpenLegacyDtc: () -> Unit,
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabCount = DIAG_SUBTABS.size
    val pagerState = rememberLoopingPagerState(initialTab = selectedTab, tabCount = tabCount)
    val currentTab = loopingActualTab(pagerState.currentPage, tabCount)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(selectedTab) {
        if (currentTab != selectedTab) {
            pagerState.animateScrollToPage(
                loopingNearestTargetPage(pagerState.currentPage, selectedTab, tabCount)
            )
        }
    }
    LaunchedEffect(currentTab) {
        if (currentTab != selectedTab) {
            onSelectTab(currentTab)
            onActiveScreenChanged(routeKeyForDiagnosticsTab(currentTab))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = if (isLandscape) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 8.dp)
    ) {
        if (!isLandscape) {
            SubtabIconBar(
                items = DIAG_SUBTABS,
                selectedIndex = currentTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForDiagnosticsTab(idx))
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(
                            loopingNearestTargetPage(pagerState.currentPage, idx, tabCount)
                        )
                    }
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { virtualPage ->
            when (loopingActualTab(virtualPage, tabCount)) {
                0 -> DtcDiagnosticsContent(dtcRepo, onOpenLegacyDtc)
                1 -> TiresContent()
                2 -> ClimateContent(onExplainMetric)
                3 -> FirmwareContent()
            }
        }
    }
}

@Composable
private fun DtcDiagnosticsContent(
    dtcRepo: DtcGuideRepository,
    onOpenLegacyDtc: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheStore = remember(context) { DiagnosticsCacheStore(context) }

    var cache by remember { mutableStateOf(cacheStore.load()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<ScanProgress?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var selectedEntry by remember { mutableStateOf<DtcGuideEntry?>(null) }
    var showLibraryDialog by remember { mutableStateOf(false) }

    val colors = CanzeTokens.colors

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            CanzeCard {
                SectionHeader(stringResource(R.string.ui_diag_dtc_header))
                Text(
                    text = if (cache.lastDtcScanMs > 0L) {
                        stringResource(R.string.ui_diag_last_scan_fmt, formatScanTime(cache.lastDtcScanMs), cache.scannedEcusCount)
                    } else {
                        stringResource(R.string.ui_diag_scan_intro)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isScanning) {
                    Spacer(Modifier.height(10.dp))
                    val progress = scanProgress
                    val fraction = if (progress != null && progress.total > 0) {
                        progress.currentIndex.toFloat() / progress.total.toFloat()
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (progress != null) {
                            stringResource(R.string.ui_diag_scanning_ecu_fmt, progress.currentEcu, progress.currentIndex, progress.total)
                        } else {
                            stringResource(R.string.ui_diag_init_adapter)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }

                scanError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.critical
                    )
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scanError = null
                        isScanning = true
                        scanProgress = null
                        scope.launch {
                            val result = EcuScanner.scanAllDtcs(context, dtcRepo) { prog ->
                                scanProgress = prog
                            }
                            isScanning = false
                            scanProgress = null
                            result
                                .onSuccess {
                                    cache = cacheStore.load()
                                }
                                .onFailure { exc ->
                                    scanError = exc.message ?: context.getString(R.string.ui_diag_scan_failed)
                                }
                        }
                    },
                    enabled = !isScanning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isScanning) stringResource(R.string.ui_diag_scanning_btn) else stringResource(R.string.ui_diag_scan_all_btn))
                }

                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLibraryDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.ui_diag_library_btn), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenLegacyDtc,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.ui_diag_clear_dtc_btn), maxLines = 1)
                    }
                }
            }
        }

        if (cache.lastDtcScanMs == 0L) {
            item {
                CanzeCard {
                    Text(
                        text = stringResource(R.string.ui_diag_no_scan_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ui_diag_no_scan_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (cache.activeDtcs.isEmpty()) {
            item {
                CanzeCard(accentColor = colors.ok) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.ui_diag_no_dtcs_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ok
                        )
                        StatusBadge("OK", colors.ok, colors.okDim)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.ui_diag_no_dtcs_body_fmt, cache.scannedEcusCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                SectionHeader(stringResource(R.string.ui_diag_active_dtcs_fmt, cache.activeDtcs.size))
            }
            itemsIndexed(
                cache.activeDtcs,
                key = { idx, it -> "$idx-${it.ecu}-${it.rawId}-${it.flags}" }
            ) { _, rec ->
                val guide = dtcRepo.lookup(rec.ecu, rec.code, rec.rawId) ?: DtcGuideEntry(
                    ecu = rec.ecu,
                    code = rec.code,
                    originalTitle = rec.rawDescription.ifBlank { rec.rawId },
                    titleCs = rec.rawDescription.ifBlank { stringResource(R.string.ui_diag_unknown_code_fmt, rec.code) },
                    severity = "WARNING",
                    canDrive = "CAUTIOUS",
                    plainExplanation = stringResource(R.string.ui_diag_unknown_expl),
                    actionSteps = listOf(
                        stringResource(R.string.ui_diag_unknown_step1_fmt, rec.ecu, rec.code, rec.flags.ifBlank { stringResource(R.string.ui_diag_active_flag) }),
                        stringResource(R.string.ui_diag_unknown_step2)
                    )
                )
                DtcEntryCard(
                    entry = guide,
                    flagsInfo = rec.flags.takeIf { it.isNotBlank() },
                    onClick = { selectedEntry = guide }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    selectedEntry?.let { entry ->
        DtcDetailDialog(entry = entry, onDismiss = { selectedEntry = null })
    }

    if (showLibraryDialog) {
        DtcLibraryDialog(
            dtcRepo = dtcRepo,
            onDismiss = { showLibraryDialog = false }
        )
    }
}

@Composable
private fun DtcLibraryDialog(
    dtcRepo: DtcGuideRepository,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedEcu by remember { mutableStateOf("ALL") }
    var selectedEntry by remember { mutableStateOf<DtcGuideEntry?>(null) }

    val ecuList = remember(dtcRepo) { listOf("ALL") + dtcRepo.ecus }
    val filtered = remember(dtcRepo, searchQuery, selectedEcu) {
        dtcRepo.search(searchQuery, selectedEcu).take(120)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ui_diag_lib_title_fmt, dtcRepo.allEntries.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.ui_diag_lib_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.ui_diag_close))
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(stringResource(R.string.ui_diag_search_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ecuList, key = { it }) { ecu ->
                        FilterChip(
                            selected = selectedEcu == ecu,
                            onClick = { selectedEcu = ecu },
                            label = { Text(if (ecu == "ALL") stringResource(R.string.ui_diag_all) else ecu, maxLines = 1) }
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.ui_diag_lib_count_fmt, filtered.size, dtcRepo.allEntries.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = CanzeTokens.colors.textMuted
                )

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { "${it.ecu}-${it.code}-${it.originalTitle.hashCode()}" }) { entry ->
                        DtcEntryCard(entry = entry, onClick = { selectedEntry = entry })
                    }
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        DtcDetailDialog(entry = entry, onDismiss = { selectedEntry = null })
    }
}

@Composable
private fun DtcEntryCard(
    entry: DtcGuideEntry,
    flagsInfo: String? = null,
    onClick: () -> Unit
) {
    val colors = CanzeTokens.colors
    val (sevColor, sevBg) = when (entry.severity.uppercase()) {
        "CRITICAL" -> colors.critical to colors.criticalDim
        "WARNING" -> colors.warn to colors.warnDim
        else -> colors.charge to colors.chargeDim
    }
    val (drvColor, drvBg) = when (entry.canDrive.uppercase()) {
        "NO" -> colors.critical to colors.criticalDim
        "CAUTIOUS" -> colors.warn to colors.warnDim
        else -> colors.ok to colors.okDim
    }

    CanzeCard(onClick = onClick, accentColor = sevColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${entry.ecu} • ${entry.code}",
                style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusBadge(entry.severityLabelCs, sevColor, sevBg)
                StatusBadge(
                    text = when (entry.canDrive.uppercase()) {
                        "NO" -> stringResource(R.string.ui_diag_drive_no)
                        "CAUTIOUS" -> stringResource(R.string.ui_diag_drive_caution)
                        else -> stringResource(R.string.ui_diag_drive_ok)
                    },
                    color = drvColor,
                    backgroundColor = drvBg
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = entry.titleCs,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!flagsInfo.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.ui_diag_state_fmt, flagsInfo),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = entry.plainExplanation,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

@Composable
private fun DtcDetailDialog(
    entry: DtcGuideEntry,
    onDismiss: () -> Unit
) {
    val colors = CanzeTokens.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column {
                Text("${entry.ecu} • ${entry.code}", style = NumericStyles.MonoCode, color = colors.textMuted)
                Text(entry.titleCs, style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.ui_diag_can_drive_fmt, entry.canDriveLabelCs),
                    style = MaterialTheme.typography.titleMedium,
                    color = when (entry.canDrive.uppercase()) {
                        "NO" -> colors.critical
                        "CAUTIOUS" -> colors.warn
                        else -> colors.ok
                    }
                )
                Text(entry.plainExplanation, style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider(color = colors.borderSubtle)
                Text(stringResource(R.string.ui_diag_recommended_steps), style = MaterialTheme.typography.titleMedium)
                entry.actionSteps.forEachIndexed { idx, step ->
                    Text("${idx + 1}. $step", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = colors.borderSubtle)
                Text(
                    text = stringResource(R.string.ui_diag_original_title_fmt, entry.originalTitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_diag_close)) }
        }
    )
}

@Composable
private fun TiresContent() {
    val fields = ObserveCanFields(
        listOf(
            Sid.TireFLPressure, Sid.TireFRPressure,
            Sid.TireRLPressure, Sid.TireRRPressure,
            Sid.TireFLState, Sid.TireFRState, Sid.TireRLState, Sid.TireRRState
        )
    )
    fun fmtBar(sid: String): String {
        val v = fields[sid]?.value ?: return "--"
        if (v.isNaN() || v <= 0.0) return "--"
        val bar = if (v > 20.0) v / 1000.0 else v
        return String.format(Locale.US, "%.2f", bar)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SectionHeader(stringResource(R.string.ui_diag_tpms_header))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(stringResource(R.string.ui_diag_tire_fl), fmtBar(Sid.TireFLPressure), "bar", Modifier.weight(1f))
            MetricTile(stringResource(R.string.ui_diag_tire_fr), fmtBar(Sid.TireFRPressure), "bar", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(stringResource(R.string.ui_diag_tire_rl), fmtBar(Sid.TireRLPressure), "bar", Modifier.weight(1f))
            MetricTile(stringResource(R.string.ui_diag_tire_rr), fmtBar(Sid.TireRRPressure), "bar", Modifier.weight(1f))
        }
        CanzeCard {
            Text(
                stringResource(R.string.ui_diag_tpms_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ClimateContent(onExplainMetric: (String) -> Unit) {
    val fields = ObserveCanFields(
        listOf(
            Sid.ThermalComfortPower, Sid.Pressure, Sid.HvEvaporationTemp,
            Sid.HvCoolingState, Sid.EngineFanSpeed, Sid.ClimaLoopMode,
            Sid.PtcRelay1, Sid.PtcRelay2, Sid.PtcRelay3, Sid.HvTemp
        )
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(stringResource(R.string.ui_diag_climate_power), fields[Sid.ThermalComfortPower]?.formatInt() ?: "--", "W", Modifier.weight(1f))
            MetricTile(stringResource(R.string.ui_diag_coolant_pressure), fields[Sid.Pressure]?.format(1) ?: "--", "bar", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(stringResource(R.string.ui_diag_evaporator), fields[Sid.HvEvaporationTemp]?.format(1) ?: "--", "°C", Modifier.weight(1f))
            MetricTile(stringResource(R.string.ui_diag_fan), fields[Sid.EngineFanSpeed]?.formatInt() ?: "--", "%", Modifier.weight(1f))
        }
        CanzeCard(onClick = { onExplainMetric("hv_temp") }) {
            SectionHeader(stringResource(R.string.ui_diag_ptc_header))
            KeyValueRow(stringResource(R.string.ui_diag_climate_loop), fields[Sid.ClimaLoopMode]?.formatInt() ?: "--")
            KeyValueRow(stringResource(R.string.ui_diag_hv_cooling), fields[Sid.HvCoolingState]?.formatInt() ?: "--")
            KeyValueRow(stringResource(R.string.ui_diag_ptc_relays), "${fields[Sid.PtcRelay1]?.formatInt() ?: "-"} / ${fields[Sid.PtcRelay2]?.formatInt() ?: "-"} / ${fields[Sid.PtcRelay3]?.formatInt() ?: "-"}")
        }
    }
}

@Composable
private fun FirmwareContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheStore = remember(context) { DiagnosticsCacheStore(context) }

    var cache by remember { mutableStateOf(cacheStore.load()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<ScanProgress?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }

    val colors = CanzeTokens.colors
    val knownEcus = remember { EcuScanner.reachableEcus() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            CanzeCard {
                SectionHeader(stringResource(R.string.ui_diag_fw_header))
                Text(
                    text = if (cache.lastFirmwareScanMs > 0L) {
                        val okCount = cache.firmwares.count { it.reachable }
                        stringResource(R.string.ui_diag_fw_last_scan_fmt, formatScanTime(cache.lastFirmwareScanMs), okCount, cache.firmwares.size)
                    } else {
                        stringResource(R.string.ui_diag_fw_intro)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isScanning) {
                    Spacer(Modifier.height(10.dp))
                    val progress = scanProgress
                    val fraction = if (progress != null && progress.total > 0) {
                        progress.currentIndex.toFloat() / progress.total.toFloat()
                    } else {
                        0f
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (progress != null) {
                            stringResource(R.string.ui_diag_fw_reading_fmt, progress.currentEcu, progress.currentIndex, progress.total)
                        } else {
                            stringResource(R.string.ui_diag_init_adapter)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }

                scanError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.critical
                    )
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        scanError = null
                        isScanning = true
                        scanProgress = null
                        scope.launch {
                            val result = EcuScanner.scanAllFirmwares(context) { prog ->
                                scanProgress = prog
                            }
                            isScanning = false
                            scanProgress = null
                            result
                                .onSuccess {
                                    cache = cacheStore.load()
                                }
                                .onFailure { exc ->
                                    scanError = exc.message ?: context.getString(R.string.ui_diag_fw_failed)
                                }
                        }
                    },
                    enabled = !isScanning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isScanning) stringResource(R.string.ui_diag_fw_reading_btn) else stringResource(R.string.ui_diag_fw_read_btn))
                }
            }
        }

        if (cache.firmwares.isNotEmpty()) {
            items(cache.firmwares, key = { "${it.ecu}-${it.fromIdHex}" }) { fw ->
                CanzeCard(accentColor = if (fw.reachable) colors.ok else null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(fw.ecu, style = MaterialTheme.typography.titleMedium)
                            Text(
                                fw.fromIdHex,
                                style = NumericStyles.MonoCode,
                                color = colors.textMuted
                            )
                        }
                        StatusBadge(
                            text = if (fw.reachable) "OK" else stringResource(R.string.ui_diag_fw_no_reply),
                            color = if (fw.reachable) colors.ok else colors.textMuted,
                            backgroundColor = if (fw.reachable) colors.okDim else MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                    if (fw.ecuName.isNotBlank()) {
                        Text(
                            fw.ecuName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (fw.reachable) {
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow(stringResource(R.string.ui_diag_fw_diag_ver), fw.diagVersion.ifBlank { "--" })
                        KeyValueRow(stringResource(R.string.ui_diag_fw_supplier), fw.supplier.ifBlank { "--" })
                        KeyValueRow(stringResource(R.string.ui_diag_fw_software), fw.soft.ifBlank { "--" })
                        KeyValueRow(stringResource(R.string.ui_diag_fw_version), fw.version.ifBlank { "--" })
                    }
                }
            }
        } else {
            item { SectionHeader(stringResource(R.string.ui_diag_fw_known_fmt, knownEcus.size)) }
            items(knownEcus, key = { "${it.mnemonic}-${it.fromId}" }) { ecu ->
                CanzeCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ecu.mnemonic ?: "ECU", style = MaterialTheme.typography.titleMedium)
                        Text(
                            String.format(Locale.US, "0x%X", ecu.fromId),
                            style = NumericStyles.MonoCode,
                            color = colors.textMuted
                        )
                    }
                    if (!ecu.name.isNullOrBlank()) {
                        Text(
                            ecu.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}
