package lu.fisch.canze.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TireRepair
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import lu.fisch.canze.R
import lu.fisch.canze.bridge.ObserveCanFields
import lu.fisch.canze.classes.Sid
import lu.fisch.canze.dtc.DiagnosticsCacheStore
import lu.fisch.canze.dtc.DtcEventType
import lu.fisch.canze.dtc.DtcGuideEntry
import lu.fisch.canze.dtc.DtcGuideRepository
import lu.fisch.canze.dtc.DtcHistoryEntry
import lu.fisch.canze.dtc.DtcHistoryReconciler
import lu.fisch.canze.dtc.DtcHistoryStore
import lu.fisch.canze.dtc.DtcLifecycleStatus
import lu.fisch.canze.dtc.DtcReportFormatter
import lu.fisch.canze.dtc.DtcTimelineEvent
import lu.fisch.canze.dtc.EcuScanner
import lu.fisch.canze.dtc.FirmwareChangeEvent
import lu.fisch.canze.dtc.FirmwareHistoryStore
import lu.fisch.canze.dtc.ScanProgress
import lu.fisch.canze.telemetry.TelemetryCollector
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.MetricTile
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.components.SubtabIconBar
import lu.fisch.canze.ui.components.SubtabIconItem
import lu.fisch.canze.ui.components.SyncLoopingPager
import lu.fisch.canze.ui.components.formatEnumField
import lu.fisch.canze.ui.components.loopingActualTab
import lu.fisch.canze.ui.components.rememberLoopingPagerState
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal val DIAG_SUBTABS = listOf(
    SubtabIconItem(R.string.ui_diag_tab_dtc, Icons.Filled.WarningAmber),
    SubtabIconItem(R.string.ui_diag_tab_dtc_clear, Icons.Filled.DeleteSweep),
    SubtabIconItem(R.string.ui_diag_tab_tpms, Icons.Filled.TireRepair),
    SubtabIconItem(R.string.ui_diag_tab_climate, Icons.Filled.AcUnit),
    SubtabIconItem(R.string.ui_diag_tab_firmware, Icons.Filled.Memory)
)

internal fun routeKeyForDiagnosticsTab(idx: Int): String = when (idx) {
    0 -> "dtc"
    1 -> "dtc_clear"
    2 -> "tires"
    3 -> "climate"
    else -> "firmware"
}

private enum class DtcHistoryFilter {
    ALL, CLEARED, RECURRING
}

private fun formatScanTime(ms: Long): String {
    if (ms <= 0L) return "--"
    val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
    return fmt.format(Date(ms))
}

@Composable
internal fun DatePill(
    text: String,
    tint: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = tint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(backgroundColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
internal fun DtcTimelineList(
    events: List<DtcTimelineEvent>,
    maxItems: Int = 10
) {
    val colors = CanzeTokens.colors
    val shown = events.asReversed().take(maxItems)
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        shown.forEachIndexed { idx, ev ->
            val isLast = idx == shown.lastIndex
            val (dotColor, labelRes) = when (ev.type) {
                DtcEventType.DETECTED -> colors.warn to R.string.ui_dtc_mgr_ev_detected
                DtcEventType.CLEARED -> colors.ok to R.string.ui_dtc_mgr_ev_cleared
                DtcEventType.PERSISTED_AFTER_CLEAR -> colors.critical to R.string.ui_dtc_mgr_ev_persisted
                DtcEventType.REAPPEARED -> colors.critical to R.string.ui_dtc_mgr_ev_reappeared
                DtcEventType.RESOLVED_BY_CAR -> colors.charge to R.string.ui_dtc_mgr_ev_resolved
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    if (!isLast) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .weight(1f)
                                .background(colors.borderSubtle)
                        )
                    }
                }
                Column(modifier = Modifier.padding(bottom = if (isLast) 2.dp else 8.dp)) {
                    Text(
                        text = "${DtcReportFormatter.formatDateTime(ev.timestampMs)} • ${stringResource(labelRes)}${DtcReportFormatter.formatOdoSuffix(ev.odometerKm)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ev.type == DtcEventType.PERSISTED_AFTER_CLEAR || ev.type == DtcEventType.REAPPEARED) {
                            colors.critical
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (!ev.note.isNullOrBlank()) {
                        Text(
                            text = ev.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticsHubScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    dtcRepo: DtcGuideRepository,
    onExplainMetric: (String) -> Unit,
    onActiveScreenChanged: (String) -> Unit
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabCount = DIAG_SUBTABS.size
    val pagerState = rememberLoopingPagerState(initialTab = selectedTab, tabCount = tabCount)
    var dtcRefreshVersion by remember { mutableIntStateOf(0) }

    SyncLoopingPager(
        pagerState = pagerState,
        selectedTab = selectedTab,
        tabCount = tabCount,
        onPageSettled = { settledTab ->
            onSelectTab(settledTab)
            onActiveScreenChanged(routeKeyForDiagnosticsTab(settledTab))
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
                items = DIAG_SUBTABS,
                selectedIndex = selectedTab,
                onSelect = { idx ->
                    onSelectTab(idx)
                    onActiveScreenChanged(routeKeyForDiagnosticsTab(idx))
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { virtualPage ->
            when (loopingActualTab(virtualPage, tabCount)) {
                0 -> DtcDiagnosticsContent(
                    dtcRepo = dtcRepo,
                    refreshVersion = dtcRefreshVersion,
                    onDataChanged = { dtcRefreshVersion++ }
                )
                1 -> DtcClearContent(
                    dtcRepo = dtcRepo,
                    refreshVersion = dtcRefreshVersion,
                    onDataChanged = { dtcRefreshVersion++ }
                )
                2 -> TiresContent()
                3 -> ClimateContent(onExplainMetric)
                4 -> FirmwareContent()
            }
        }
    }
}

@Composable
private fun DtcDiagnosticsContent(
    dtcRepo: DtcGuideRepository,
    refreshVersion: Int,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheStore = remember(context) { DiagnosticsCacheStore(context) }
    val historyStore = remember(context) { DtcHistoryStore(context) }

    var cache by remember { mutableStateOf(cacheStore.load()) }
    var history by remember { mutableStateOf(historyStore.load()) }
    val historyByKey = remember(history) { history.associateBy { it.key } }
    var isScanning by remember { mutableStateOf(false) }
    var scanProgress by remember { mutableStateOf<ScanProgress?>(null) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var selectedEntry by remember { mutableStateOf<Pair<DtcGuideEntry, DtcHistoryEntry?>?>(null) }
    var showLibraryDialog by remember { mutableStateOf(false) }
    var historyFilter by remember { mutableStateOf(DtcHistoryFilter.ALL) }
    var editingNoteEntry by remember { mutableStateOf<DtcHistoryEntry?>(null) }
    var editingNoteText by remember { mutableStateOf("") }
    var deleteEntryTarget by remember { mutableStateOf<DtcHistoryEntry?>(null) }
    var confirmClearAllHistory by remember { mutableStateOf(false) }

    LaunchedEffect(refreshVersion) {
        cache = cacheStore.load()
        history = historyStore.load()
    }

    val colors = CanzeTokens.colors
    val inactiveHistory = remember(history) {
        history.filter { it.status == DtcLifecycleStatus.CLEARED || it.status == DtcLifecycleStatus.RESOLVED }
    }
    val filteredHistory = remember(inactiveHistory, historyFilter) {
        when (historyFilter) {
            DtcHistoryFilter.ALL -> inactiveHistory
            DtcHistoryFilter.CLEARED -> inactiveHistory.filter { it.status == DtcLifecycleStatus.CLEARED }
            DtcHistoryFilter.RECURRING -> inactiveHistory.filter { it.timesDetected > 1 || it.isRecurring }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            CanzeCard {
                SectionHeader(stringResource(R.string.ui_diag_dtc_header))
                val scanStatusText = when {
                    cache.lastDtcScanMs <= 0L -> stringResource(R.string.ui_diag_scan_intro)
                    cache.respondedEcusCount in 1 until cache.scannedEcusCount -> stringResource(
                        R.string.ui_diag_last_scan_partial_fmt,
                        formatScanTime(cache.lastDtcScanMs),
                        cache.respondedEcusCount,
                        cache.scannedEcusCount
                    )
                    else -> stringResource(
                        R.string.ui_diag_last_scan_fmt,
                        formatScanTime(cache.lastDtcScanMs),
                        cache.scannedEcusCount
                    )
                }
                Text(
                    text = scanStatusText,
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
                                    history = historyStore.load()
                                    onDataChanged()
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
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text(stringResource(R.string.ui_diag_library_btn), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { copyDtcReport(context, dtcRepo, EcuScanner.currentOdometerKm()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ui_dtc_mgr_copy_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { shareDtcReport(context, dtcRepo, EcuScanner.currentOdometerKm()) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ui_dtc_mgr_share_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                val guide = dtcRepo.lookup(rec.ecu, rec.code, rec.rawId) ?: fallbackDtcGuideEntry(
                    ecu = rec.ecu,
                    code = rec.code,
                    rawId = rec.rawId,
                    rawDescription = rec.rawDescription,
                    flags = rec.flags
                )
                val histEntry = historyByKey[DtcHistoryReconciler.keyFor(rec.ecu, rec.rawId)]
                DtcEntryCard(
                    entry = guide,
                    flagsInfo = rec.flags.takeIf { it.isNotBlank() },
                    historyEntry = histEntry,
                    onClick = { selectedEntry = guide to histEntry }
                )
            }
        }

        // Visually separated history section for cleared/resolved codes
        if (inactiveHistory.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
                SectionHeader(stringResource(R.string.ui_diag_history_section_fmt, inactiveHistory.size), topPadding = 10.dp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = historyFilter == DtcHistoryFilter.ALL,
                            onClick = { historyFilter = DtcHistoryFilter.ALL },
                            label = { Text("${stringResource(R.string.ui_dtc_mgr_filter_all)} (${inactiveHistory.size})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = historyFilter == DtcHistoryFilter.CLEARED,
                            onClick = { historyFilter = DtcHistoryFilter.CLEARED },
                            label = { Text("${stringResource(R.string.ui_dtc_mgr_filter_cleared)} (${inactiveHistory.count { it.status == DtcLifecycleStatus.CLEARED }})") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = historyFilter == DtcHistoryFilter.RECURRING,
                            onClick = { historyFilter = DtcHistoryFilter.RECURRING },
                            label = { Text("${stringResource(R.string.ui_dtc_mgr_filter_recurring)} (${inactiveHistory.count { it.timesDetected > 1 || it.isRecurring }})") }
                        )
                    }
                }
            }

            if (filteredHistory.isEmpty()) {
                item {
                    CanzeCard {
                        Text(
                            text = stringResource(R.string.ui_dtc_mgr_empty_history),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(filteredHistory, key = { "hist-${it.key}" }) { hist ->
                    val guide = dtcRepo.lookup(hist.ecu, hist.code, hist.rawId) ?: fallbackDtcGuideEntry(
                        ecu = hist.ecu,
                        code = hist.code,
                        rawId = hist.rawId,
                        rawDescription = hist.rawDescription,
                        flags = hist.flags
                    )
                    DtcRemovedHistoryCard(
                        entry = hist,
                        guide = guide,
                        onDetail = { selectedEntry = guide to hist },
                        onEditNote = {
                            editingNoteEntry = hist
                            editingNoteText = hist.userNote.orEmpty()
                        },
                        onDelete = { deleteEntryTarget = hist }
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = { confirmClearAllHistory = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ui_dtc_mgr_clear_history_btn))
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    selectedEntry?.let { (entry, hist) ->
        DtcDetailDialog(entry = entry, historyEntry = hist, onDismiss = { selectedEntry = null })
    }

    editingNoteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { editingNoteEntry = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("${stringResource(R.string.ui_dtc_mgr_edit_note_title)} • ${entry.ecu} ${entry.code}") },
            text = {
                OutlinedTextField(
                    value = editingNoteText,
                    onValueChange = { editingNoteText = it },
                    label = { Text(stringResource(R.string.ui_dtc_mgr_note_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cleanedNote = editingNoteText.trim().takeIf { it.isNotEmpty() }
                    history = historyStore.updateNote(entry.key, cleanedNote)
                    entry.events.lastOrNull()?.let { ev ->
                        TelemetryCollector.updateDtcEventNote(context, ev.id, cleanedNote)
                    }
                    onDataChanged()
                    editingNoteEntry = null
                }) {
                    Text(stringResource(R.string.ui_dtc_mgr_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNoteEntry = null }) {
                    Text(stringResource(R.string.ui_dtc_mgr_cancel))
                }
            }
        )
    }

    deleteEntryTarget?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteEntryTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ui_dtc_mgr_delete_entry_title)) },
            text = { Text(stringResource(R.string.ui_dtc_mgr_delete_entry_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        history = historyStore.deleteEntry(entry.key)
                        onDataChanged()
                        deleteEntryTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.critical)
                ) {
                    Text(stringResource(R.string.ui_dtc_mgr_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteEntryTarget = null }) {
                    Text(stringResource(R.string.ui_dtc_mgr_cancel))
                }
            }
        )
    }

    if (confirmClearAllHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearAllHistory = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ui_dtc_mgr_clear_history_title)) },
            text = { Text(stringResource(R.string.ui_dtc_mgr_clear_history_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        historyStore.clearAll()
                        history = emptyList()
                        onDataChanged()
                        confirmClearAllHistory = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.critical)
                ) {
                    Text(stringResource(R.string.ui_dtc_mgr_action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAllHistory = false }) {
                    Text(stringResource(R.string.ui_dtc_mgr_cancel))
                }
            }
        )
    }

    if (showLibraryDialog) {
        DtcLibraryDialog(
            dtcRepo = dtcRepo,
            onDismiss = { showLibraryDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtcRemovedHistoryCard(
    entry: DtcHistoryEntry,
    guide: DtcGuideEntry,
    onDetail: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = CanzeTokens.colors
    val (statusLabel, statusColor, statusBg) = when (entry.status) {
        DtcLifecycleStatus.CLEARED -> Triple(stringResource(R.string.ui_dtc_mgr_status_cleared), colors.ok, colors.okDim)
        DtcLifecycleStatus.RESOLVED -> Triple(stringResource(R.string.ui_dtc_mgr_status_resolved), colors.charge, colors.chargeDim)
        DtcLifecycleStatus.ACTIVE -> Triple(stringResource(R.string.ui_dtc_mgr_status_active), colors.warn, colors.warnDim)
    }

    CanzeCard(onClick = onDetail, accentColor = statusColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${entry.ecu} • ${entry.code}",
                style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            StatusBadge(statusLabel, statusColor, statusBg)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = guide.titleCs,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DatePill(
                text = stringResource(
                    R.string.ui_dtc_mgr_pill_detected_fmt,
                    DtcReportFormatter.formatDateTime(entry.firstSeenMs),
                    DtcReportFormatter.formatOdoSuffix(entry.firstOdometerKm)
                ),
                tint = colors.warn,
                backgroundColor = colors.warnDim
            )
            entry.lastClearedMs?.let { clearedMs ->
                DatePill(
                    text = stringResource(
                        R.string.ui_dtc_mgr_pill_cleared_fmt,
                        DtcReportFormatter.formatDateTime(clearedMs),
                        DtcReportFormatter.formatOdoSuffix(entry.lastClearedOdometerKm)
                    ),
                    tint = colors.ok,
                    backgroundColor = colors.okDim
                )
            }
            DtcReportFormatter.formatCarMemorySummary(entry.carMileageKm, entry.carOccurrenceCount)?.let { mem ->
                DatePill(
                    text = stringResource(R.string.ui_dtc_mgr_pill_ecu_fmt, mem),
                    tint = colors.textMuted,
                    backgroundColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
        if (entry.events.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            DtcTimelineList(events = entry.events, maxItems = 6)
        }
        if (!entry.userNote.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ui_dtc_mgr_note_fmt, entry.userNote),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDetail) {
                Text(stringResource(R.string.ui_dtc_mgr_action_detail))
            }
            TextButton(onClick = onEditNote) {
                Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_dtc_mgr_action_note))
            }
            TextButton(onClick = onDelete) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.critical)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_dtc_mgr_action_delete), color = colors.critical)
            }
        }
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtcEntryCard(
    entry: DtcGuideEntry,
    flagsInfo: String? = null,
    historyEntry: DtcHistoryEntry? = null,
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

    CanzeCard(onClick = onClick, accentColor = if (historyEntry?.isRecurring == true) colors.critical else sevColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${entry.ecu} • ${entry.code}",
                style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (historyEntry?.isRecurring == true) {
                    StatusBadge(
                        stringResource(R.string.ui_dtc_mgr_badge_recurring_fmt, historyEntry.timesDetected),
                        colors.critical,
                        colors.criticalDim
                    )
                }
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
        if (historyEntry != null && historyEntry.firstSeenMs > 0L) {
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DatePill(
                    text = stringResource(
                        R.string.ui_dtc_mgr_pill_detected_fmt,
                        DtcReportFormatter.formatDateTime(historyEntry.firstSeenMs),
                        DtcReportFormatter.formatOdoSuffix(historyEntry.firstOdometerKm)
                    ),
                    tint = colors.warn,
                    backgroundColor = colors.warnDim
                )
                if (historyEntry.lastSeenMs > historyEntry.firstSeenMs) {
                    DatePill(
                        text = stringResource(
                            R.string.ui_dtc_mgr_pill_last_fmt,
                            DtcReportFormatter.formatDateTime(historyEntry.lastSeenMs),
                            DtcReportFormatter.formatOdoSuffix(historyEntry.lastOdometerKm)
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        backgroundColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                DtcReportFormatter.formatCarMemorySummary(historyEntry.carMileageKm, historyEntry.carOccurrenceCount)?.let { memSummary ->
                    DatePill(
                        text = stringResource(R.string.ui_dtc_mgr_pill_ecu_fmt, memSummary),
                        tint = colors.charge,
                        backgroundColor = colors.chargeDim
                    )
                }
            }
            if (historyEntry.isRecurring && historyEntry.previousClearedMs != null) {
                val deltaKm = DtcReportFormatter.formatDeltaKmSuffix(historyEntry.previousClearedOdometerKm, historyEntry.lastOdometerKm)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.ui_dtc_mgr_recurrence_expl_fmt,
                        DtcReportFormatter.formatDateTime(historyEntry.previousClearedMs),
                        deltaKm,
                        historyEntry.timesDetected
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.critical
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = entry.plainExplanation,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}

@Composable
internal fun fallbackDtcGuideEntry(
    ecu: String,
    code: String,
    rawId: String,
    rawDescription: String,
    flags: String
): DtcGuideEntry = DtcGuideEntry(
    ecu = ecu,
    code = code,
    originalTitle = rawDescription.ifBlank { rawId },
    titleCs = rawDescription.ifBlank { stringResource(R.string.ui_diag_unknown_code_fmt, code) },
    severity = "WARNING",
    canDrive = "CAUTIOUS",
    plainExplanation = stringResource(R.string.ui_diag_unknown_expl),
    actionSteps = listOf(
        stringResource(R.string.ui_diag_unknown_step1_fmt, ecu, code, flags.ifBlank { stringResource(R.string.ui_diag_active_flag) }),
        stringResource(R.string.ui_diag_unknown_step2)
    )
)

@Composable
internal fun DtcDetailDialog(
    entry: DtcGuideEntry,
    historyEntry: DtcHistoryEntry? = null,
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
                if (historyEntry != null && historyEntry.isRecurring && historyEntry.previousClearedMs != null) {
                    val deltaKm = DtcReportFormatter.formatDeltaKmSuffix(historyEntry.previousClearedOdometerKm, historyEntry.lastOdometerKm)
                    Text(
                        text = stringResource(
                            R.string.ui_dtc_mgr_recurrence_expl_fmt,
                            DtcReportFormatter.formatDateTime(historyEntry.previousClearedMs),
                            deltaKm,
                            historyEntry.timesDetected
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.critical
                    )
                }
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
                if (historyEntry != null && historyEntry.events.isNotEmpty()) {
                    HorizontalDivider(color = colors.borderSubtle)
                    Text(stringResource(R.string.ui_dtc_mgr_timeline_title), style = MaterialTheme.typography.titleMedium)
                    DtcTimelineList(events = historyEntry.events, maxItems = 15)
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
        SectionHeader(stringResource(R.string.ui_diag_tpms_header), topPadding = 4.dp)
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
    val climaLabels = stringArrayResource(R.array.list_ClimateStatus)
    val coolingLabels = stringArrayResource(R.array.list_CoolingStatus)
    val ptcLabels = stringArrayResource(R.array.list_PtcRelay)
    val ptcSummary = listOf(
        formatEnumField(fields[Sid.PtcRelay1]?.value, ptcLabels),
        formatEnumField(fields[Sid.PtcRelay2]?.value, ptcLabels),
        formatEnumField(fields[Sid.PtcRelay3]?.value, ptcLabels)
    ).joinToString(" / ")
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
            KeyValueRow(stringResource(R.string.ui_diag_climate_loop), formatEnumField(fields[Sid.ClimaLoopMode]?.value, climaLabels))
            HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_diag_hv_cooling), formatEnumField(fields[Sid.HvCoolingState]?.value, coolingLabels))
            HorizontalDivider(color = CanzeTokens.colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_diag_ptc_relays), ptcSummary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirmwareContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheStore = remember(context) { DiagnosticsCacheStore(context) }
    val fwHistoryStore = remember(context) { FirmwareHistoryStore(context) }

    var cache by remember { mutableStateOf(cacheStore.load()) }
    var fwHistory by remember { mutableStateOf(fwHistoryStore.load()) }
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

                if (fwHistory.baselines.isNotEmpty()) {
                    val earliestMs = fwHistory.baselines.minOfOrNull { it.firstSeenMs } ?: 0L
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(
                            R.string.ui_diag_fw_tracking_fmt,
                            fwHistory.baselines.size,
                            formatScanTime(earliestMs)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ok
                    )
                }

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
                                    fwHistory = fwHistoryStore.load()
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

        if (fwHistory.changes.isNotEmpty()) {
            item {
                CanzeCard(accentColor = colors.charge) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(stringResource(R.string.ui_diag_fw_history_title_fmt, fwHistory.changes.size), topPadding = 0.dp)
                        TextButton(onClick = {
                            fwHistoryStore.clearChanges()
                            fwHistory = fwHistoryStore.load()
                        }) {
                            Text(stringResource(R.string.ui_diag_fw_clear_history), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    FirmwareChangeTimeline(fwHistory.changes)
                }
            }
        }

        if (cache.firmwares.isNotEmpty()) {
            items(cache.firmwares, key = { "${it.ecu}-${it.fromIdHex}" }) { fw ->
                CanzeCard(accentColor = if (fw.reachable) colors.ok else null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
                        HorizontalDivider(color = colors.borderSubtle)
                        KeyValueRow(stringResource(R.string.ui_diag_fw_supplier), fw.supplier.ifBlank { "--" })
                        HorizontalDivider(color = colors.borderSubtle)
                        KeyValueRow(stringResource(R.string.ui_diag_fw_software), fw.soft.ifBlank { "--" })
                        HorizontalDivider(color = colors.borderSubtle)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirmwareChangeTimeline(changes: List<FirmwareChangeEvent>) {
    val colors = CanzeTokens.colors
    Column {
        changes.forEachIndexed { idx, ev ->
            val isLast = idx == changes.lastIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(colors.charge)
                    )
                    if (!isLast) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .weight(1f)
                                .background(colors.borderSubtle)
                        )
                    }
                }
                Column(modifier = Modifier.padding(bottom = if (isLast) 2.dp else 10.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = ev.ecu,
                            style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        DatePill(
                            text = "${DtcReportFormatter.formatDateTime(ev.timestampMs)}${DtcReportFormatter.formatOdoSuffix(ev.odometerKm)}",
                            tint = colors.charge,
                            backgroundColor = colors.chargeDim
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    ev.diffParts().forEach { (label, oldVal, newVal) ->
                        Text(
                            text = "$label: ${oldVal.ifBlank { "--" }} → ${newVal.ifBlank { "--" }}",
                            style = NumericStyles.MonoCode,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
