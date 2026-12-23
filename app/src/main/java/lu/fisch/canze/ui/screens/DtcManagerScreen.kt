package lu.fisch.canze.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import lu.fisch.canze.dtc.ClearBatchResult
import lu.fisch.canze.dtc.DiagnosticsCacheStore
import lu.fisch.canze.dtc.DtcGuideEntry
import lu.fisch.canze.dtc.DtcGuideRepository
import lu.fisch.canze.dtc.DtcHistoryEntry
import lu.fisch.canze.dtc.DtcHistoryStore
import lu.fisch.canze.dtc.DtcLifecycleStatus
import lu.fisch.canze.dtc.DtcReportFormatter
import lu.fisch.canze.dtc.EcuScanner
import lu.fisch.canze.dtc.ScanProgress
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.theme.CanzeTokens
import lu.fisch.canze.ui.theme.NumericStyles
import java.util.Locale
import kotlin.math.roundToInt

private enum class BusyMode {
    NONE, SCANNING, CLEARING
}

private data class ClearConfirmTarget(
    val ecus: List<String>,
    val isBatchAll: Boolean,
    val hasCritical: Boolean
)

internal fun copyDtcReport(context: Context, dtcRepo: DtcGuideRepository, odometerKm: Double?) {
    val history = DtcHistoryStore(context).load()
    val isCs = Locale.getDefault().language.startsWith("cs")
    val report = DtcReportFormatter.formatReport(
        activeEntries = history.filter { it.status == DtcLifecycleStatus.ACTIVE },
        historyEntries = history,
        dtcRepo = dtcRepo,
        odometerKm = odometerKm,
        isCzech = isCs
    )
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("CanZE DTC Report", report))
    Toast.makeText(context, context.getString(R.string.ui_dtc_mgr_copied), Toast.LENGTH_SHORT).show()
}

internal fun shareDtcReport(context: Context, dtcRepo: DtcGuideRepository, odometerKm: Double?) {
    val history = DtcHistoryStore(context).load()
    val isCs = Locale.getDefault().language.startsWith("cs")
    val report = DtcReportFormatter.formatReport(
        activeEntries = history.filter { it.status == DtcLifecycleStatus.ACTIVE },
        historyEntries = history,
        dtcRepo = dtcRepo,
        odometerKm = odometerKm,
        isCzech = isCs
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Renault ZOE DTC Report")
        putExtra(Intent.EXTRA_TEXT, report)
    }
    try {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.ui_dtc_mgr_share)))
    } catch (_: Exception) {
        copyDtcReport(context, dtcRepo, odometerKm)
    }
}

@Composable
internal fun DtcClearContent(
    dtcRepo: DtcGuideRepository,
    refreshVersion: Int,
    onDataChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheStore = remember(context) { DiagnosticsCacheStore(context) }
    val historyStore = remember(context) { DtcHistoryStore(context) }
    val colors = CanzeTokens.colors

    var cache by remember { mutableStateOf(cacheStore.load()) }
    var history by remember { mutableStateOf(historyStore.load()) }
    var busyMode by remember { mutableStateOf(BusyMode.NONE) }
    val isBusy = busyMode != BusyMode.NONE
    var progress by remember { mutableStateOf<ScanProgress?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var lastBatchResult by remember { mutableStateOf<ClearBatchResult?>(null) }
    var showOtherEcus by remember { mutableStateOf(false) }

    var confirmTarget by remember { mutableStateOf<ClearConfirmTarget?>(null) }
    var clearNoteInput by remember { mutableStateOf("") }
    var historyDialogEcu by remember { mutableStateOf<Pair<String, String>?>(null) }
    var detailPair by remember { mutableStateOf<Pair<DtcGuideEntry, DtcHistoryEntry?>?>(null) }

    LaunchedEffect(refreshVersion) {
        cache = cacheStore.load()
        history = historyStore.load()
    }

    val liveFields = ObserveCanFields(listOf(Sid.RealSpeed, Sid.EVC_Odometer))
    val currentSpeed = liveFields[Sid.RealSpeed]?.value?.takeIf { !it.isNaN() && it.isFinite() } ?: 0.0
    val liveOdo = liveFields[Sid.EVC_Odometer]?.value?.takeIf { !it.isNaN() && it.isFinite() && it > 0.0 }
        ?: EcuScanner.currentOdometerKm()
    val isMoving = currentSpeed > 1.0

    val allReachableEcus = remember { EcuScanner.dtcSupportedEcus() }
    val activeByEcu = remember(cache.activeDtcs) {
        cache.activeDtcs.groupBy { it.ecu.uppercase(Locale.US) }
    }
    val historyByKey = remember(history) { history.associateBy { it.key } }
    val recurringCount = remember(history) { history.count { it.status == DtcLifecycleStatus.ACTIVE && it.isRecurring } }
    val clearedCount = remember(history) { history.count { it.status == DtcLifecycleStatus.CLEARED || it.status == DtcLifecycleStatus.RESOLVED } }

    BackHandler(enabled = isBusy) {}

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isMoving) {
            item {
                CanzeCard(accentColor = colors.critical) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = colors.critical)
                        Text(
                            text = stringResource(R.string.ui_dtc_mgr_driving_warn, currentSpeed.roundToInt()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.critical
                        )
                    }
                }
            }
        }

        item {
            CanzeCard {
                SectionHeader(stringResource(R.string.ui_dtc_mgr_summary_title))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    MiniCountColumn(
                        label = stringResource(R.string.ui_dtc_mgr_active_count),
                        count = cache.activeDtcs.size,
                        color = if (cache.activeDtcs.isNotEmpty()) colors.warn else colors.ok
                    )
                    MiniCountColumn(
                        label = stringResource(R.string.ui_dtc_mgr_recurring_count),
                        count = recurringCount,
                        color = if (recurringCount > 0) colors.critical else colors.textMuted
                    )
                    MiniCountColumn(
                        label = stringResource(R.string.ui_dtc_mgr_cleared_count),
                        count = clearedCount,
                        color = colors.ok
                    )
                }

                if (isBusy) {
                    Spacer(Modifier.height(10.dp))
                    val prog = progress
                    val frac = if (prog != null && prog.total > 0) {
                        prog.currentIndex.toFloat() / prog.total.toFloat()
                    } else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (prog != null) {
                            val fmtRes = if (busyMode == BusyMode.SCANNING) {
                                R.string.ui_diag_scanning_ecu_fmt
                            } else {
                                R.string.ui_dtc_mgr_clearing_fmt
                            }
                            stringResource(fmtRes, prog.currentEcu, prog.currentIndex, prog.total)
                        } else {
                            stringResource(R.string.ui_diag_init_adapter)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }

                errorMsg?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = colors.critical)
                }

                Spacer(Modifier.height(10.dp))
                val ecusWithDtcs = activeByEcu.keys.toList()
                if (ecusWithDtcs.isNotEmpty()) {
                    val anyCrit = cache.activeDtcs.any {
                        dtcRepo.lookup(it.ecu, it.code, it.rawId)?.severity.equals("CRITICAL", true)
                    }
                    Button(
                        onClick = {
                            clearNoteInput = ""
                            confirmTarget = ClearConfirmTarget(ecusWithDtcs, isBatchAll = true, hasCritical = anyCrit)
                        },
                        enabled = !isBusy && !isMoving,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.critical),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.ui_dtc_mgr_clear_all_btn))
                    }
                    Spacer(Modifier.height(6.dp))
                }

                OutlinedButton(
                    onClick = {
                        errorMsg = null
                        busyMode = BusyMode.SCANNING
                        progress = null
                        scope.launch {
                            val res = EcuScanner.scanAllDtcs(context, dtcRepo) { progress = it }
                            busyMode = BusyMode.NONE
                            progress = null
                            res.onSuccess {
                                cache = cacheStore.load()
                                history = historyStore.load()
                                onDataChanged()
                            }.onFailure {
                                errorMsg = it.message ?: context.getString(R.string.ui_diag_scan_failed)
                            }
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.ui_dtc_mgr_rescan_btn))
                }

                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { copyDtcReport(context, dtcRepo, liveOdo) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_dtc_mgr_copy_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { shareDtcReport(context, dtcRepo, liveOdo) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_dtc_mgr_share_short), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        lastBatchResult?.let { batch ->
            item {
                val hasPersisted = batch.outcomes.any { it.persistedDtcs.isNotEmpty() }
                CanzeCard(accentColor = if (hasPersisted) colors.warn else colors.ok) {
                    SectionHeader(stringResource(R.string.ui_dtc_mgr_verify_title))
                    batch.outcomes.forEachIndexed { idx, out ->
                        if (idx > 0) HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(vertical = 6.dp))
                        Text(
                            text = "${out.ecu} — ${out.ecuName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!out.commandSucceeded) {
                            Text(
                                text = out.errorMessage ?: "Error",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.critical
                            )
                        } else {
                            if (out.clearedDtcs.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.ui_dtc_mgr_verify_cleared_fmt,
                                        out.clearedDtcs.joinToString(", ") { it.code }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.ok
                                )
                            }
                            if (out.persistedDtcs.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.ui_dtc_mgr_verify_persisted_fmt,
                                        out.persistedDtcs.joinToString(", ") { it.code }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.warn
                                )
                            }
                            if (out.clearedDtcs.isEmpty() && out.persistedDtcs.isEmpty()) {
                                Text("OK (0 DTC)", style = MaterialTheme.typography.bodySmall, color = colors.ok)
                            }
                        }
                    }
                    if (hasPersisted) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.ui_dtc_mgr_verify_persisted_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                }
            }
        }

        val ecusWithDtcsList = allReachableEcus.filter {
            activeByEcu.containsKey((it.mnemonic ?: "").uppercase(Locale.US))
        }
        val ecusWithoutDtcsList = allReachableEcus.filterNot {
            activeByEcu.containsKey((it.mnemonic ?: "").uppercase(Locale.US))
        }

        if (ecusWithDtcsList.isEmpty()) {
            item {
                CanzeCard(accentColor = colors.ok) {
                    Text(
                        text = stringResource(R.string.ui_dtc_mgr_no_active_clear),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                SectionHeader(stringResource(R.string.ui_dtc_mgr_ecus_with_dtcs_fmt, ecusWithDtcsList.size))
            }
            items(ecusWithDtcsList, key = { it.mnemonic ?: it.fromId.toString() }) { ecu ->
                val mnemonic = ecu.mnemonic ?: "ECU"
                val dtcs = activeByEcu[mnemonic.uppercase(Locale.US)].orEmpty()
                val hasCrit = dtcs.any {
                    dtcRepo.lookup(it.ecu, it.code, it.rawId)?.severity.equals("CRITICAL", true)
                }
                val hasRec = dtcs.any {
                    historyByKey["${it.ecu.uppercase(Locale.US)}|${it.rawId.uppercase(Locale.US)}"]?.isRecurring == true
                }
                CanzeCard(accentColor = if (hasCrit) colors.critical else colors.warn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mnemonic,
                                style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = ecu.name ?: mnemonic,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (hasRec) {
                                StatusBadge("↺", colors.critical, colors.criticalDim)
                            }
                            StatusBadge(
                                text = "${dtcs.size} DTC",
                                color = if (hasCrit) colors.critical else colors.warn,
                                backgroundColor = if (hasCrit) colors.criticalDim else colors.warnDim
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    dtcs.take(5).forEach { rec ->
                        val guide = dtcRepo.lookup(rec.ecu, rec.code, rec.rawId)
                        Text(
                            text = "• ${rec.code}: ${guide?.titleCs ?: rec.rawDescription.ifBlank { rec.rawId }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (dtcs.size > 5) {
                        Text("+${dtcs.size - 5}…", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { historyDialogEcu = mnemonic to (ecu.name ?: mnemonic) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.ui_dtc_mgr_ecu_history_btn),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                clearNoteInput = ""
                                confirmTarget = ClearConfirmTarget(listOf(mnemonic), isBatchAll = false, hasCritical = hasCrit)
                            },
                            enabled = !isBusy && !isMoving,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_dtc_mgr_clear_ecu_btn),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        if (ecusWithoutDtcsList.isNotEmpty()) {
            item {
                CanzeCard(onClick = { showOtherEcus = !showOtherEcus }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ui_dtc_mgr_other_ecus_fmt, ecusWithoutDtcsList.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (showOtherEcus) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null
                        )
                    }
                    AnimatedVisibility(visible = showOtherEcus) {
                        Column(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ecusWithoutDtcsList.forEach { ecu ->
                                val mnemonic = ecu.mnemonic ?: "ECU"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mnemonic, style = NumericStyles.MonoCode, color = MaterialTheme.colorScheme.onSurface)
                                        Text(ecu.name ?: "", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton(
                                            onClick = { historyDialogEcu = mnemonic to (ecu.name ?: mnemonic) }
                                        ) {
                                            Text(stringResource(R.string.ui_dtc_mgr_ecu_history_short))
                                        }
                                        TextButton(
                                            onClick = {
                                                clearNoteInput = ""
                                                confirmTarget = ClearConfirmTarget(listOf(mnemonic), isBatchAll = false, hasCritical = false)
                                            },
                                            enabled = !isBusy && !isMoving
                                        ) {
                                            Text(stringResource(R.string.ui_dtc_mgr_clear_ecu_btn))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    confirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    if (target.isBatchAll) {
                        stringResource(R.string.ui_dtc_mgr_confirm_all_title_fmt, target.ecus.size)
                    } else {
                        stringResource(R.string.ui_dtc_mgr_confirm_title_fmt, target.ecus.first())
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ui_dtc_mgr_confirm_body), style = MaterialTheme.typography.bodyMedium)
                    if (target.hasCritical) {
                        Text(
                            stringResource(R.string.ui_dtc_mgr_confirm_critical),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.critical
                        )
                    }
                    if (isMoving) {
                        Text(
                            stringResource(R.string.ui_dtc_mgr_driving_warn, currentSpeed.roundToInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.critical
                        )
                    }
                    OutlinedTextField(
                        value = clearNoteInput,
                        onValueChange = { clearNoteInput = it },
                        label = { Text(stringResource(R.string.ui_dtc_mgr_note_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val ecusToClear = target.ecus
                        val note = clearNoteInput.trim().takeIf { it.isNotEmpty() }
                        confirmTarget = null
                        errorMsg = null
                        busyMode = BusyMode.CLEARING
                        progress = null
                        scope.launch {
                            val res = EcuScanner.clearEcusDtcs(
                                context = context,
                                dtcRepo = dtcRepo,
                                ecuMnemonics = ecusToClear,
                                userNote = note
                            ) { progress = it }
                            busyMode = BusyMode.NONE
                            progress = null
                            res.onSuccess { batch ->
                                lastBatchResult = batch
                                cache = cacheStore.load()
                                history = historyStore.load()
                                onDataChanged()
                            }.onFailure {
                                errorMsg = it.message ?: "Clear failed"
                            }
                        }
                    },
                    enabled = !isBusy && !isMoving,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.critical)
                ) {
                    Text(stringResource(R.string.ui_dtc_mgr_confirm_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTarget = null }) {
                    Text(stringResource(R.string.ui_dtc_mgr_cancel))
                }
            }
        )
    }

    historyDialogEcu?.let { (mnemonic, ecuName) ->
        val ecuEntries = remember(history, mnemonic) {
            history.filter { it.ecu.equals(mnemonic, ignoreCase = true) }
        }
        EcuHistoryDialog(
            ecuMnemonic = mnemonic,
            ecuName = ecuName,
            dtcRepo = dtcRepo,
            entries = ecuEntries,
            onSelectDetail = { guide, hist -> detailPair = guide to hist },
            onDismiss = { historyDialogEcu = null }
        )
    }

    detailPair?.let { (guide, hist) ->
        DtcDetailDialog(
            entry = guide,
            historyEntry = hist,
            onDismiss = { detailPair = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EcuHistoryDialog(
    ecuMnemonic: String,
    ecuName: String,
    dtcRepo: DtcGuideRepository,
    entries: List<DtcHistoryEntry>,
    onSelectDetail: (DtcGuideEntry, DtcHistoryEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = CanzeTokens.colors
    val active = remember(entries) { entries.filter { it.status == DtcLifecycleStatus.ACTIVE } }
    val past = remember(entries) { entries.filter { it.status != DtcLifecycleStatus.ACTIVE } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f),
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
                            text = stringResource(R.string.ui_dtc_mgr_ecu_history_title_fmt, ecuMnemonic),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (ecuName.isNotBlank() && ecuName != ecuMnemonic) {
                            Text(
                                text = ecuName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.ui_diag_close))
                    }
                }

                if (entries.isEmpty()) {
                    CanzeCard {
                        Text(
                            text = stringResource(R.string.ui_dtc_mgr_ecu_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (active.isNotEmpty()) {
                            item {
                                SectionHeader(stringResource(R.string.ui_dtc_mgr_ecu_history_active_fmt, active.size), topPadding = 0.dp)
                            }
                            items(active, key = { "ecu-act-${it.key}" }) { entry ->
                                val guide = dtcRepo.lookup(entry.ecu, entry.code, entry.rawId) ?: fallbackDtcGuideEntry(
                                    ecu = entry.ecu,
                                    code = entry.code,
                                    rawId = entry.rawId,
                                    rawDescription = entry.rawDescription,
                                    flags = entry.flags
                                )
                                CanzeCard(
                                    onClick = { onSelectDetail(guide, entry) },
                                    accentColor = if (entry.isRecurring) colors.critical else colors.warn
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.code,
                                            style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            if (entry.isRecurring) {
                                                StatusBadge(
                                                    stringResource(R.string.ui_dtc_mgr_badge_recurring_fmt, entry.timesDetected),
                                                    colors.critical,
                                                    colors.criticalDim
                                                )
                                            }
                                            StatusBadge(
                                                stringResource(R.string.ui_dtc_mgr_status_active),
                                                colors.warn,
                                                colors.warnDim
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(guide.titleCs, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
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
                                        if (entry.lastSeenMs > entry.firstSeenMs) {
                                            DatePill(
                                                text = stringResource(
                                                    R.string.ui_dtc_mgr_pill_last_fmt,
                                                    DtcReportFormatter.formatDateTime(entry.lastSeenMs),
                                                    DtcReportFormatter.formatOdoSuffix(entry.lastOdometerKm)
                                                ),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                backgroundColor = MaterialTheme.colorScheme.surfaceVariant
                                            )
                                        }
                                        DtcReportFormatter.formatCarMemorySummary(entry.carMileageKm, entry.carOccurrenceCount)?.let { mem ->
                                            DatePill(
                                                text = stringResource(R.string.ui_dtc_mgr_pill_ecu_fmt, mem),
                                                tint = colors.charge,
                                                backgroundColor = colors.chargeDim
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (past.isNotEmpty()) {
                            item {
                                if (active.isNotEmpty()) {
                                    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                                }
                                SectionHeader(stringResource(R.string.ui_dtc_mgr_ecu_history_past_fmt, past.size), topPadding = 4.dp)
                            }
                            items(past, key = { "ecu-past-${it.key}" }) { entry ->
                                val guide = dtcRepo.lookup(entry.ecu, entry.code, entry.rawId) ?: fallbackDtcGuideEntry(
                                    ecu = entry.ecu,
                                    code = entry.code,
                                    rawId = entry.rawId,
                                    rawDescription = entry.rawDescription,
                                    flags = entry.flags
                                )
                                val (statusLabel, statusColor, statusBg) = if (entry.status == DtcLifecycleStatus.CLEARED) {
                                    Triple(stringResource(R.string.ui_dtc_mgr_status_cleared), colors.ok, colors.okDim)
                                } else {
                                    Triple(stringResource(R.string.ui_dtc_mgr_status_resolved), colors.charge, colors.chargeDim)
                                }
                                CanzeCard(
                                    onClick = { onSelectDetail(guide, entry) },
                                    accentColor = statusColor
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.code,
                                            style = NumericStyles.MonoCode.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        StatusBadge(statusLabel, statusColor, statusBg)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(guide.titleCs, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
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
                                        DtcTimelineList(events = entry.events, maxItems = 5)
                                    }
                                    if (!entry.userNote.isNullOrBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = stringResource(R.string.ui_dtc_mgr_note_fmt, entry.userNote),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniCountColumn(
    label: String,
    count: Int,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = NumericStyles.TileValue.copy(fontWeight = FontWeight.Bold),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = CanzeTokens.colors.textMuted
        )
    }
}
