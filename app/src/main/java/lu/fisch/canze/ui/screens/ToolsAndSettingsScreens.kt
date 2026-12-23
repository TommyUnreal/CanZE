package lu.fisch.canze.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import lu.fisch.canze.BuildConfig
import lu.fisch.canze.R
import lu.fisch.canze.activities.AllDataActivity
import lu.fisch.canze.activities.CanSeeActivity
import lu.fisch.canze.activities.ElmTestActivity
import lu.fisch.canze.activities.FieldTestActivity
import lu.fisch.canze.activities.LoggingActivity
import lu.fisch.canze.activities.ResearchActivity
import lu.fisch.canze.activities.SettingsActivity
import lu.fisch.canze.activities.SettingsCustomActivity
import lu.fisch.canze.activities.TwingoTestActivity
import lu.fisch.canze.activities.TwizyTestActivity
import lu.fisch.canze.activities.WidgetActivity
import lu.fisch.canze.config.AppConfigStore
import lu.fisch.canze.config.CanzeAppConfig
import lu.fisch.canze.config.ConfigImportManager
import lu.fisch.canze.config.ConfigImportResult
import lu.fisch.canze.telemetry.LanSyncWorker
import lu.fisch.canze.telemetry.TelemetryDatabase
import lu.fisch.canze.ui.components.CanzeCard
import lu.fisch.canze.ui.components.KeyValueRow
import lu.fisch.canze.ui.components.SectionHeader
import lu.fisch.canze.ui.components.StatusBadge
import lu.fisch.canze.ui.theme.CanzeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ToolsAndSettingsScreen(
    darkMode: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    language: String,
    onSelectLanguage: (String) -> Unit,
    onReconnectBt: () -> Unit,
    onOpenHelp: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AppConfigStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    var importFeedback by remember { mutableStateOf<String?>(null) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pendingCount by remember { mutableIntStateOf(0) }
    var isSyncing by remember { mutableStateOf(false) }
    var lastSyncMs by remember { mutableLongStateOf(store.getLastSyncTimeMs()) }
    var lastSyncStatus by remember { mutableStateOf(store.getLastSyncStatus()) }
    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPerm = (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
    }

    suspend fun refreshSyncStats() {
        runCatching {
            val dao = TelemetryDatabase.getInstance(context).telemetryDao()
            pendingCount = dao.countUnsyncedSamples() +
                dao.countUnsyncedTrips() +
                dao.countUnsyncedCharges() +
                dao.countUnsyncedSnapshots() +
                dao.countUnsyncedDtcEvents()
        }
        lastSyncMs = store.getLastSyncTimeMs()
        lastSyncStatus = store.getLastSyncStatus()
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.onSuccess { raw ->
                if (raw != null) {
                    when (val res = ConfigImportManager.importFromJson(context, raw)) {
                        is ConfigImportResult.Success -> {
                            config = res.config
                            importFeedback = res.summary
                            LanSyncWorker.schedulePeriodic(context, res.config.wifiOnlySync)
                        }
                        is ConfigImportResult.Error -> importFeedback = res.message
                    }
                }
            }.onFailure {
                importFeedback = context.getString(R.string.ui_set_read_err_fmt, it.message ?: "")
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshSyncStats()
    }

    val lastSyncFormatted = if (lastSyncMs > 0L) {
        SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(lastSyncMs))
    } else {
        stringResource(R.string.ui_set_never)
    }
    val colors = CanzeTokens.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Vehicle & Adapter section
        CanzeCard {
            SectionHeader(stringResource(R.string.ui_set_car_header))
            KeyValueRow(stringResource(R.string.ui_set_model), "Renault ZOE Ph1 Q210 (22 kWh)")
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow("VIN", config.vin)
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_set_bt_adapter), config.btDeviceName.ifBlank { stringResource(R.string.ui_set_bt_not_set) })
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onReconnectBt, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_set_bt_connect))
                }
                OutlinedButton(
                    onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.ui_set_bt_pairing))
                }
            }
        }

        // Home Server & Wi-Fi Sync section
        CanzeCard(accentColor = if (store.hasApiKey()) colors.ok else colors.warn) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(stringResource(R.string.ui_set_server_header), modifier = Modifier.weight(1f))
                StatusBadge(
                    text = if (store.hasApiKey()) stringResource(R.string.ui_set_key_ok) else stringResource(R.string.ui_set_key_missing),
                    color = if (store.hasApiKey()) colors.ok else colors.warn,
                    backgroundColor = if (store.hasApiKey()) colors.okDim else colors.warnDim
                )
            }
            KeyValueRow(stringResource(R.string.ui_set_api_url), config.serverUrl)
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_set_upload_mode), if (config.wifiOnlySync) stringResource(R.string.ui_set_wifi_only) else stringResource(R.string.ui_set_any_network))
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_set_pending), "$pendingCount")
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_set_last_sync), lastSyncFormatted)
            Text(
                text = lastSyncStatus,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !isSyncing,
                    onClick = {
                        scope.launch {
                            isSyncing = true
                            importFeedback = context.getString(R.string.ui_set_syncing)
                            val outcome = LanSyncWorker.syncNowDirect(context)
                            refreshSyncStats()
                            importFeedback = outcome.message
                            isSyncing = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isSyncing) stringResource(R.string.ui_set_syncing) else stringResource(R.string.ui_set_sync_now))
                }
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.ui_set_import_json))
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { showPasteDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ui_set_paste_json))
            }
            importFeedback?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = colors.charge)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = colors.borderSubtle)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_set_gps_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (hasLocationPerm) stringResource(R.string.ui_set_gps_on) else stringResource(R.string.ui_set_gps_off),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }
                if (hasLocationPerm) {
                    StatusBadge(stringResource(R.string.ui_set_gps_ok), colors.ok, colors.okDim)
                } else {
                    OutlinedButton(onClick = {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }) {
                        Text(stringResource(R.string.ui_set_allow))
                    }
                }
            }
        }

        // Appearance & Language
        CanzeCard {
            SectionHeader(stringResource(R.string.ui_set_appearance_header))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_set_dark_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (darkMode) stringResource(R.string.ui_set_dark_on) else stringResource(R.string.ui_set_dark_off),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted
                    )
                }
                Switch(checked = darkMode, onCheckedChange = onToggleDarkMode)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = colors.borderSubtle)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (language == "cs") {
                    Button(onClick = { onSelectLanguage("cs") }, modifier = Modifier.weight(1f)) { Text("Čeština") }
                    OutlinedButton(onClick = { onSelectLanguage("en") }, modifier = Modifier.weight(1f)) { Text("English") }
                } else {
                    OutlinedButton(onClick = { onSelectLanguage("cs") }, modifier = Modifier.weight(1f)) { Text("Čeština") }
                    Button(onClick = { onSelectLanguage("en") }, modifier = Modifier.weight(1f)) { Text("English") }
                }
            }
        }

        // All expert & legacy CanZE screens (complete 30-screen parity)
        CanzeCard {
            SectionHeader(stringResource(R.string.ui_set_expert_header))
            val tools = listOf(
                Triple(stringResource(R.string.ui_set_tool_alldata), "alldata", AllDataActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_elmtest), "elmtest", ElmTestActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_cansee), "cansee", CanSeeActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_logging), "logging", LoggingActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_fieldtest), "fieldtest", FieldTestActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_research), "research", ResearchActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_widgets), "widgets", WidgetActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_custom), "settings", SettingsCustomActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_twingo), "legacytest", TwingoTestActivity::class.java),
                Triple(stringResource(R.string.ui_set_tool_twizy), "legacytest", TwizyTestActivity::class.java)
            )
            val openLabel = stringResource(R.string.ui_set_open)
            tools.forEachIndexed { idx, (label, helpKey, activityCls) ->
                KeyValueRow(
                    label = label,
                    value = openLabel,
                    valueColor = colors.charge,
                    onClick = { context.startActivity(Intent(context, activityCls)) }
                )
                if (idx < tools.lastIndex) {
                    HorizontalDivider(color = colors.borderSubtle)
                }
            }
        }

        CanzeCard {
            KeyValueRow(stringResource(R.string.ui_set_app_version), BuildConfig.VERSION_NAME)
            HorizontalDivider(color = colors.borderSubtle)
            KeyValueRow(stringResource(R.string.ui_set_branch), BuildConfig.BRANCH)
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showPasteDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.ui_set_import_title)) },
            text = {
                OutlinedTextField(
                    value = jsonInput,
                    onValueChange = { jsonInput = it },
                    label = { Text(stringResource(R.string.ui_set_import_label)) },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    when (val res = ConfigImportManager.importFromJson(context, jsonInput)) {
                        is ConfigImportResult.Success -> {
                            config = res.config
                            importFeedback = res.summary
                            LanSyncWorker.schedulePeriodic(context, res.config.wifiOnlySync)
                        }
                        is ConfigImportResult.Error -> importFeedback = res.message
                    }
                    showPasteDialog = false
                }) { Text(stringResource(R.string.ui_set_import_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text(stringResource(R.string.ui_set_cancel)) }
            }
        )
    }
}
