package com.example.mbaanalysis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.ui.MainViewModel
import com.example.mbaanalysis.ui.screens.CopilotSheet
import com.example.mbaanalysis.ui.screens.CsvColumnMapperSheet
import com.example.mbaanalysis.ui.screens.CustomerDetailSheet
import com.example.mbaanalysis.ui.screens.ExecutiveScreen
import com.example.mbaanalysis.ui.screens.ExplainabilityScreen
import com.example.mbaanalysis.ui.screens.ExportOptionsSheet
import com.example.mbaanalysis.ui.screens.OnboardingScreen
import com.example.mbaanalysis.ui.screens.PipelineLabScreen
import com.example.mbaanalysis.ui.screens.SettingsAndHistorySheet
import com.example.mbaanalysis.ui.screens.TargetsScreen
import com.example.mbaanalysis.ui.theme.MbaAnalysisTheme
import com.example.mbaanalysis.worker.EXTRA_INSPECT_CUSTOMER_ID
import com.example.mbaanalysis.worker.EXTRA_OPEN_VIP_TARGETS
import dagger.hilt.android.AndroidEntryPoint

enum class AppTab(val label: String, val icon: ImageVector) {
    EXECUTIVE("Executive", Icons.Rounded.Analytics),
    TARGETS("Targets", Icons.Rounded.Groups),
    EXPLAIN("SHAP & ML", Icons.Rounded.Insights),
    LAB("Scoring Lab", Icons.Rounded.Science),
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var deepLinkVipQueue by mutableStateOf(false)
    private var deepLinkCustomerId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        handleIncomingIntent(intent)
        setContent {
            val viewModel: MainViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            MbaAnalysisTheme(
                themeMode = state.themeMode,
                dynamicColor = state.dynamicColor,
            ) {
                if (state.settingsLoaded && !state.onboardingCompleted) {
                    OnboardingScreen(onFinish = viewModel::completeOnboarding)
                } else {
                    ClvChurnApp(
                        viewModel = viewModel,
                        openVipQueueRequest = deepLinkVipQueue,
                        inspectCustomerIdRequest = deepLinkCustomerId,
                        onDeepLinkConsumed = {
                            deepLinkVipQueue = false
                            deepLinkCustomerId = null
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_VIP_TARGETS, false)) {
            deepLinkVipQueue = true
            deepLinkCustomerId = intent.getStringExtra(EXTRA_INSPECT_CUSTOMER_ID)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClvChurnApp(
    viewModel: MainViewModel,
    openVipQueueRequest: Boolean,
    inspectCustomerIdRequest: String?,
    onDeepLinkConsumed: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(AppTab.EXECUTIVE) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showExportSheet by rememberSaveable { mutableStateOf(false) }
    var showCopilotSheet by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Deep link from Glance Home Widget or Retention Alert Notification -> VIP At-Risk Queue
    LaunchedEffect(openVipQueueRequest, state.snapshot != null) {
        if (openVipQueueRequest && state.snapshot != null) {
            activeTab = AppTab.TARGETS
            viewModel.applyDeepLinkToVipQueue(inspectCustomerIdRequest)
            onDeepLinkConsumed()
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.openCsvMapperForUri(uri)
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.triggerImmediateTestAlert()
        }
    }

    fun requestNotificationPermissionIfNeeded(onGranted: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) onGranted() else notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

    fun launchCsvPicker() {
        csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/octet-stream"))
    }

    fun shareTextBrief() {
        val text = viewModel.buildExecutiveReportText()
        if (text.isNotBlank()) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "CLV & Churn Prevention Executive Summary")
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(intent, "Share Executive Brief"))
        }
    }

    fun shareFileUri(uri: Uri, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun exportCsv() {
        viewModel.exportFilteredTargetsCsv { uri ->
            shareFileUri(uri, "text/csv", "Share Priority Targets CSV")
        }
    }

    fun exportPdf() {
        viewModel.exportExecutivePdf { uri ->
            shareFileUri(uri, "application/pdf", "Share Visual Executive PDF Report")
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp
        val isWideScreen = maxWidth >= 720.dp
        val useTwoPaneTargets = maxWidth >= 840.dp

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    title = {
                        Column {
                            Text(
                                text = "CLV & Churn Strategy",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = state.snapshot?.datasetLabel?.let { "$it • ${state.selectedDataset.subtitle}" }
                                    ?: state.selectedDataset.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showCopilotSheet = true }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Executive AI Copilot")
                        }
                        IconButton(onClick = ::launchCsvPicker) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = "Import CSV")
                        }
                        IconButton(onClick = { showExportSheet = true }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Export Reports")
                        }
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings & History")
                        }
                    },
                )
            },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(top = innerPadding.calculateTopPadding()),
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        AppTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                val contentPad = if (useNavRail) {
                    PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding(),
                    )
                } else {
                    innerPadding
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        state.isLoading -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(contentPad),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Scoring ${state.selectedDataset.shortLabel} with CLV + Churn Engine…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        state.errorMessage != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(contentPad)
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = state.errorMessage ?: "Unknown error",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        else -> {
                            Crossfade(targetState = activeTab, label = "tabCrossfade") { tab ->
                                when (tab) {
                                    AppTab.EXECUTIVE -> ExecutiveScreen(
                                        state = state,
                                        contentPadding = contentPad,
                                        isWideScreen = isWideScreen,
                                        onSelectDataset = viewModel::selectDataset,
                                        onImportCsvClick = ::launchCsvPicker,
                                        onToggleCurrency = viewModel::toggleCurrencyDisplay,
                                        onSelectMatrixQuadrant = viewModel::selectMatrixQuadrant,
                                        onUpdateAssumptions = viewModel::updateAssumptions,
                                        onSaveRunSnapshot = viewModel::saveCurrentRunSnapshot,
                                        onInspectCustomer = viewModel::openCustomerInspector,
                                        onOpenExportSheet = { showExportSheet = true },
                                    )
                                    AppTab.TARGETS -> TargetsScreen(
                                        state = state,
                                        contentPadding = contentPad,
                                        useTwoPane = useTwoPaneTargets,
                                        onSearchQueryChange = viewModel::updateSearchQuery,
                                        onSelectQuadrant = viewModel::updateFilterQuadrant,
                                        onSelectContract = viewModel::updateFilterContract,
                                        onSelectCampaignStatusFilter = viewModel::updateFilterCampaignStatus,
                                        onToggleTopSlice = viewModel::toggleTopTargetSlice,
                                        onSelectSort = viewModel::updateSortOption,
                                        onSelectCustomer = viewModel::openCustomerInspector,
                                        onUpdateCampaignStatus = viewModel::updateCampaignStatus,
                                        onClearCampaignTracker = viewModel::clearCampaignTracker,
                                        onUpdateWhatIf = viewModel::updateWhatIfIntervention,
                                        onSelectOutreachChannel = viewModel::generateOutreachDraft,
                                        onExportTargetsCsv = ::exportCsv,
                                    )
                                    AppTab.EXPLAIN -> ExplainabilityScreen(
                                        state = state,
                                        contentPadding = contentPad,
                                    )
                                    AppTab.LAB -> PipelineLabScreen(
                                        state = state,
                                        contentPadding = contentPad,
                                        onUpdateScenario = viewModel::updateCustomScenario,
                                        onImportCsvClick = ::launchCsvPicker,
                                        onExportPdf = ::exportPdf,
                                        onExportCsv = ::exportCsv,
                                        onShareExecutiveReport = ::shareTextBrief,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Show ModalBottomSheet on compact/phone screens OR when inspecting from Executive tab
            val inspected = state.inspectedCustomer
            val whatIfRes = state.whatIfResult
            val embeddedInTargetsPane = useTwoPaneTargets && activeTab == AppTab.TARGETS
            if (inspected != null && whatIfRes != null && !embeddedInTargetsPane) {
                CustomerDetailSheet(
                    customer = inspected,
                    campaignStatus = state.campaignStatuses[inspected.id] ?: CampaignStatus.UNCONTACTED,
                    intervention = state.whatIfIntervention,
                    whatIfResult = whatIfRes,
                    currencySymbol = state.assumptions.currencySymbol,
                    outreachDraft = state.outreachDraft,
                    isDraftingOutreach = state.isDraftingOutreach,
                    onSelectOutreachChannel = viewModel::generateOutreachDraft,
                    onUpdateCampaignStatus = { st -> viewModel.updateCampaignStatus(inspected.id, st) },
                    onUpdateIntervention = viewModel::updateWhatIfIntervention,
                    onDismiss = viewModel::dismissCustomerInspector,
                )
            }

            if (showCopilotSheet) {
                CopilotSheet(
                    messages = state.copilotMessages,
                    isThinking = state.isCopilotThinking,
                    nanoAvailable = state.geminiNanoAvailable,
                    onAskQuestion = viewModel::askCopilot,
                    onDismiss = { showCopilotSheet = false },
                )
            }

            val csvPreview = state.pendingCsvPreview
            if (csvPreview != null) {
                CsvColumnMapperSheet(
                    preview = csvPreview,
                    onConfirmImport = viewModel::confirmMappedCsvImport,
                    onDismiss = viewModel::dismissCsvMapper,
                )
            }

            if (showSettingsSheet) {
                SettingsAndHistorySheet(
                    themeMode = state.themeMode,
                    dynamicColor = state.dynamicColor,
                    alertsEnabled = state.alertsEnabled,
                    apiSyncStatus = state.apiSyncStatus,
                    liteRtStatus = state.liteRtStatus,
                    savedRuns = state.savedRuns,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDynamicColor = viewModel::setDynamicColor,
                    onSetAlertsEnabled = { enabled ->
                        if (enabled) {
                            requestNotificationPermissionIfNeeded { viewModel.setAlertsEnabled(true) }
                        } else {
                            viewModel.setAlertsEnabled(false)
                        }
                    },
                    onSendTestAlert = {
                        requestNotificationPermissionIfNeeded { viewModel.triggerImmediateTestAlert() }
                    },
                    onTestBackendConnection = viewModel::testBackendConnection,
                    onSyncBackendScores = viewModel::syncScoresFromBackend,
                    onReplayOnboarding = viewModel::replayOnboarding,
                    onDeleteRun = viewModel::deleteSavedRun,
                    onDismiss = { showSettingsSheet = false },
                )
            }

            if (showExportSheet) {
                ExportOptionsSheet(
                    targetCount = state.filteredTargets.size,
                    onExportPdf = ::exportPdf,
                    onExportCsv = ::exportCsv,
                    onShareTextBrief = ::shareTextBrief,
                    onDismiss = { showExportSheet = false },
                )
            }
        }
    }
}
