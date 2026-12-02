package com.example.mbaanalysis.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mbaanalysis.data.repository.AnalyticsRepository
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.ExecutiveCopilotEngine
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.engine.ScoredCohort
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.ApiSyncStatus
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CopilotMessage
import com.example.mbaanalysis.model.CsvColumnMapping
import com.example.mbaanalysis.model.CsvPreviewData
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.LiteRtRuntimeStatus
import com.example.mbaanalysis.model.OutreachChannel
import com.example.mbaanalysis.model.OutreachDraft
import com.example.mbaanalysis.model.SavedRunSummary
import com.example.mbaanalysis.model.TargetSortOption
import com.example.mbaanalysis.model.ThemeMode
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class MainUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val selectedDataset: DatasetType = DatasetType.TELCO,
    val hasImportedCustomCsv: Boolean = false,
    val importedDatasetName: String? = null,
    val pendingCsvPreview: CsvPreviewData? = null,
    val assumptions: BusinessAssumptions = BusinessAssumptions(),
    val snapshot: AnalyticsSnapshot? = null,
    val selectedMatrixQuadrant: ChurnQuadrant? = null,
    // Targets tab filters
    val searchQuery: String = "",
    val filterQuadrant: ChurnQuadrant? = null,
    val filterContract: String? = null,
    val filterCampaignStatus: CampaignStatus? = null,
    val topTargetSliceOnly: Boolean = false,
    val sortOption: TargetSortOption = TargetSortOption.REVENUE_AT_RISK,
    val filteredTargets: List<CustomerRecord> = emptyList(),
    // Campaign tracker
    val campaignStatuses: Map<String, CampaignStatus> = emptyMap(),
    val campaignSummary: CampaignSummary = CampaignSummary(),
    // Customer 360 + Counterfactual What-If + Outreach Drafter
    val inspectedCustomer: CustomerRecord? = null,
    val whatIfIntervention: WhatIfIntervention = WhatIfIntervention(),
    val whatIfResult: WhatIfResult? = null,
    val outreachDraft: OutreachDraft? = null,
    val isDraftingOutreach: Boolean = false,
    // AI Executive Copilot (Gemini Nano + Offline Engine)
    val copilotMessages: List<CopilotMessage> = emptyList(),
    val isCopilotThinking: Boolean = false,
    val geminiNanoAvailable: Boolean = false,
    // On-device LiteRT Runtime status
    val liteRtStatus: LiteRtRuntimeStatus = LiteRtRuntimeStatus(isInitializing = true),
    // FastAPI / DGX Live Backend Sync
    val apiSyncStatus: ApiSyncStatus = ApiSyncStatus(),
    // Lab tab
    val customScenario: CustomScenarioInput = CustomScenarioInput(),
    val customScoredCustomer: CustomerRecord? = null,
    // Settings, Onboarding, Alerts & Saved Runs
    val settingsLoaded: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val alertsEnabled: Boolean = false,
    val onboardingCompleted: Boolean = true,
    val savedRuns: List<SavedRunSummary> = emptyList(),
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: AnalyticsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val copilotEngine = ExecutiveCopilotEngine()
    private var activeCohort: ScoredCohort? = null
    private var campaignObserverJob: Job? = null

    init {
        observeSettingsAndRuns()
        initializeStartup()
        initializeOnDeviceAiEngines()
    }

    private fun initializeOnDeviceAiEngines() {
        // 1. Initialize LiteRT CompiledModel (GPU -> CPU fallback) on its single-thread executor
        viewModelScope.launch {
            val report = repository.initializeLiteRt()
            _uiState.update {
                it.copy(
                    liteRtStatus = LiteRtRuntimeStatus(
                        isReady = report.ready,
                        isInitializing = false,
                        acceleratorLabel = report.accelerator,
                        avgLatencyMs = report.avgLatencyMs,
                        verifiedSampleProb = report.verifiedSampleProb,
                        errorNote = report.error,
                    )
                )
            }
        }
        // 2. Probe ML Kit GenAI Prompt API (Gemini Nano via AICore) availability
        viewModelScope.launch {
            val nanoReady = copilotEngine.isGeminiNanoAvailable()
            _uiState.update { it.copy(geminiNanoAvailable = nanoReady) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        copilotEngine.close()
        repository.releaseLiteRt()
    }

    private fun observeSettingsAndRuns() {
        viewModelScope.launch {
            repository.userSettings.collect { settings ->
                _uiState.update {
                    it.copy(
                        settingsLoaded = true,
                        themeMode = settings.themeMode,
                        dynamicColor = settings.dynamicColor,
                        alertsEnabled = settings.alertsEnabled,
                        onboardingCompleted = settings.onboardingCompleted,
                        apiSyncStatus = it.apiSyncStatus.copy(endpointUrl = settings.backendApiUrl),
                    )
                }
            }
        }
        viewModelScope.launch {
            repository.savedRuns.collect { runs ->
                _uiState.update { it.copy(savedRuns = runs) }
            }
        }
    }

    private fun initializeStartup() {
        viewModelScope.launch {
            val savedSettings = repository.userSettings.first()
            val hasCustom = repository.hasImportedCustomCsv()
            val customName = repository.getImportedDatasetName()
            _uiState.update {
                it.copy(
                    hasImportedCustomCsv = hasCustom,
                    importedDatasetName = customName,
                    assumptions = it.assumptions.copy(
                        targetFraction = savedSettings.savedTargetFraction,
                        retentionDiscountRate = savedSettings.savedDiscountRate,
                        expectedRetentionLift = savedSettings.savedRetentionLift,
                    ),
                )
            }
            loadDataset(DatasetType.TELCO)
        }
    }

    fun selectDataset(dataset: DatasetType) {
        if (_uiState.value.selectedDataset == dataset && activeCohort?.dataset == dataset) return
        val current = _uiState.value.assumptions
        val defaultAssumptions = when (dataset) {
            DatasetType.TELCO -> current.copy(currencySymbol = "$", currencyMultiplier = 1.0)
            DatasetType.KKBOX -> current.copy(currencySymbol = "₹", currencyMultiplier = 1.0)
            DatasetType.CUSTOM_CSV -> current.copy(currencySymbol = "$", currencyMultiplier = 1.0)
        }
        _uiState.update {
            it.copy(
                selectedDataset = dataset,
                assumptions = defaultAssumptions,
                selectedMatrixQuadrant = null,
                filterQuadrant = null,
                filterContract = null,
                filterCampaignStatus = null,
                inspectedCustomer = null,
                whatIfResult = null,
                outreachDraft = null,
            )
        }
        loadDataset(dataset)
    }

    /**
     * Step 1 of CSV Import: Parses headers & sample rows and opens the Interactive CSV Column Mapper.
     */
    fun openCsvMapperForUri(uri: Uri) {
        viewModelScope.launch {
            runCatching {
                repository.previewCsvFromUri(uri)
            }.onSuccess { preview ->
                _uiState.update { it.copy(pendingCsvPreview = preview) }
            }.onFailure { t ->
                _uiState.update {
                    it.copy(snackbarMessage = "Could not preview CSV: ${t.message ?: "Invalid file"}")
                }
            }
        }
    }

    fun dismissCsvMapper() {
        _uiState.update { it.copy(pendingCsvPreview = null) }
    }

    /**
     * Step 2 of CSV Import: Scores the dataset using the user's confirmed column mapping.
     */
    fun confirmMappedCsvImport(mapping: CsvColumnMapping) {
        val preview = _uiState.value.pendingCsvPreview ?: return
        _uiState.update { it.copy(pendingCsvPreview = null, isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val cohort = repository.importCsvWithMapping(preview, mapping)
                activeCohort = cohort
                val assumptions = _uiState.value.assumptions.copy(
                    currencySymbol = "$",
                    currencyMultiplier = 1.0,
                )
                val snapshot = withContext(Dispatchers.Default) {
                    ChurnClvEngine.buildSnapshot(cohort, assumptions)
                }
                val customScored = ChurnClvEngine.scoreCustomScenario(
                    _uiState.value.customScenario,
                    assumptions,
                    snapshot.clvMedianCutoff,
                    snapshot.churnProbMedianCutoff,
                )
                _uiState.update { state ->
                    val filtered = applyTargetFilters(
                        snapshot = snapshot,
                        statuses = emptyMap(),
                        query = "",
                        quadrant = null,
                        contract = null,
                        campaignStatus = null,
                        topSliceOnly = false,
                        sort = state.sortOption,
                    )
                    state.copy(
                        isLoading = false,
                        selectedDataset = DatasetType.CUSTOM_CSV,
                        hasImportedCustomCsv = true,
                        importedDatasetName = cohort.datasetLabel,
                        assumptions = assumptions,
                        snapshot = snapshot,
                        searchQuery = "",
                        filterQuadrant = null,
                        filterContract = null,
                        filterCampaignStatus = null,
                        topTargetSliceOnly = false,
                        filteredTargets = filtered,
                        inspectedCustomer = null,
                        whatIfResult = null,
                        outreachDraft = null,
                        customScoredCustomer = customScored,
                        snackbarMessage = "Imported ${Formatters.formatCount(snapshot.totalAccounts)} accounts from ${cohort.datasetLabel}",
                    )
                }
                observeCampaignForDataset(DatasetType.CUSTOM_CSV.name)
                syncWidgetCache(snapshot, CampaignSummary(predictedLift = assumptions.expectedRetentionLift), emptyMap())
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        snackbarMessage = "CSV import failed: ${t.message ?: "Invalid format"}",
                    )
                }
            }
        }
    }

    private fun loadDataset(dataset: DatasetType) {
        observeCampaignForDataset(dataset.name)
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val cohort = repository.getCohort(dataset)
                activeCohort = cohort
                val assumptions = _uiState.value.assumptions
                val snapshot = withContext(Dispatchers.Default) {
                    ChurnClvEngine.buildSnapshot(cohort, assumptions)
                }
                val customScored = ChurnClvEngine.scoreCustomScenario(
                    _uiState.value.customScenario,
                    assumptions,
                    snapshot.clvMedianCutoff,
                    snapshot.churnProbMedianCutoff,
                )
                var latestSummary = CampaignSummary(predictedLift = assumptions.expectedRetentionLift)
                var latestStatuses = emptyMap<String, CampaignStatus>()
                _uiState.update { state ->
                    latestStatuses = state.campaignStatuses
                    latestSummary = ChurnClvEngine.computeCampaignSummary(
                        snapshot.customers,
                        state.campaignStatuses,
                        assumptions.expectedRetentionLift,
                    )
                    val filtered = applyTargetFilters(
                        snapshot = snapshot,
                        statuses = state.campaignStatuses,
                        query = state.searchQuery,
                        quadrant = state.filterQuadrant,
                        contract = state.filterContract,
                        campaignStatus = state.filterCampaignStatus,
                        topSliceOnly = state.topTargetSliceOnly,
                        sort = state.sortOption,
                    )
                    state.copy(
                        isLoading = false,
                        snapshot = snapshot,
                        campaignSummary = latestSummary,
                        filteredTargets = filtered,
                        customScoredCustomer = customScored,
                    )
                }
                syncWidgetCache(snapshot, latestSummary, latestStatuses)
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = t.message ?: "Failed to load analytics dataset",
                    )
                }
            }
        }
    }

    private fun syncWidgetCache(
        snapshot: AnalyticsSnapshot,
        summary: CampaignSummary,
        statuses: Map<String, CampaignStatus>,
    ) {
        viewModelScope.launch {
            repository.syncWidgetAndKpiCache(snapshot, summary, statuses)
        }
    }

    private fun observeCampaignForDataset(datasetKey: String) {
        campaignObserverJob?.cancel()
        campaignObserverJob = viewModelScope.launch {
            repository.observeCampaignStatuses(datasetKey).collect { statuses ->
                var snapToSync: AnalyticsSnapshot? = null
                var summaryToSync: CampaignSummary? = null
                _uiState.update { state ->
                    val snap = state.snapshot
                    val summary = if (snap != null) {
                        ChurnClvEngine.computeCampaignSummary(
                            snap.customers,
                            statuses,
                            state.assumptions.expectedRetentionLift,
                        )
                    } else {
                        CampaignSummary(predictedLift = state.assumptions.expectedRetentionLift)
                    }
                    snapToSync = snap
                    summaryToSync = summary
                    val filtered = if (snap != null) {
                        applyTargetFilters(
                            snapshot = snap,
                            statuses = statuses,
                            query = state.searchQuery,
                            quadrant = state.filterQuadrant,
                            contract = state.filterContract,
                            campaignStatus = state.filterCampaignStatus,
                            topSliceOnly = state.topTargetSliceOnly,
                            sort = state.sortOption,
                        )
                    } else {
                        state.filteredTargets
                    }
                    state.copy(
                        campaignStatuses = statuses,
                        campaignSummary = summary,
                        filteredTargets = filtered,
                    )
                }
                val s = snapToSync
                val sum = summaryToSync
                if (s != null && sum != null) {
                    syncWidgetCache(s, sum, statuses)
                }
            }
        }
    }

    fun updateAssumptions(transform: (BusinessAssumptions) -> BusinessAssumptions) {
        val current = _uiState.value
        val cohort = activeCohort ?: return
        val newAssumptions = transform(current.assumptions)
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, newAssumptions)
        val customScored = ChurnClvEngine.scoreCustomScenario(
            current.customScenario,
            newAssumptions,
            snapshot.clvMedianCutoff,
            snapshot.churnProbMedianCutoff,
        )
        var latestSummary = CampaignSummary(predictedLift = newAssumptions.expectedRetentionLift)
        var latestStatuses = emptyMap<String, CampaignStatus>()
        _uiState.update { state ->
            latestStatuses = state.campaignStatuses
            latestSummary = ChurnClvEngine.computeCampaignSummary(
                snapshot.customers,
                state.campaignStatuses,
                newAssumptions.expectedRetentionLift,
            )
            val filtered = applyTargetFilters(
                snapshot = snapshot,
                statuses = state.campaignStatuses,
                query = state.searchQuery,
                quadrant = state.filterQuadrant,
                contract = state.filterContract,
                campaignStatus = state.filterCampaignStatus,
                topSliceOnly = state.topTargetSliceOnly,
                sort = state.sortOption,
            )
            state.copy(
                assumptions = newAssumptions,
                snapshot = snapshot,
                campaignSummary = latestSummary,
                filteredTargets = filtered,
                customScoredCustomer = customScored,
            )
        }
        viewModelScope.launch {
            repository.persistAssumptions(
                newAssumptions.targetFraction,
                newAssumptions.retentionDiscountRate,
                newAssumptions.expectedRetentionLift,
            )
            repository.syncWidgetAndKpiCache(snapshot, latestSummary, latestStatuses)
        }
    }

    fun toggleCurrencyDisplay() {
        val dataset = _uiState.value.selectedDataset
        updateAssumptions { a ->
            if (a.currencySymbol == "$") {
                a.copy(
                    currencySymbol = "₹",
                    currencyMultiplier = if (dataset != DatasetType.KKBOX) 84.0 else 1.0,
                )
            } else {
                a.copy(
                    currencySymbol = "$",
                    currencyMultiplier = if (dataset == DatasetType.KKBOX) 0.012 else 1.0,
                )
            }
        }
    }

    fun selectMatrixQuadrant(quadrant: ChurnQuadrant?) {
        _uiState.update { state ->
            state.copy(
                selectedMatrixQuadrant = if (state.selectedMatrixQuadrant == quadrant) null else quadrant,
            )
        }
    }

    fun applyDeepLinkToVipQueue(customerId: String? = null) {
        _uiState.update { state ->
            val snap = state.snapshot ?: return@update state
            val filtered = applyTargetFilters(
                snap,
                state.campaignStatuses,
                query = "",
                quadrant = ChurnQuadrant.HIGH_CLV_HIGH_RISK,
                contract = null,
                campaignStatus = null,
                topSliceOnly = false,
                sort = TargetSortOption.REVENUE_AT_RISK,
            )
            val targetCustomer = customerId?.takeIf { it.isNotBlank() }?.let { id ->
                snap.customers.firstOrNull { it.id == id }
            }
            val nextWhatIf = targetCustomer?.let { c ->
                val defaultInt = WhatIfIntervention(discountRate = state.assumptions.retentionDiscountRate)
                defaultInt to ChurnClvEngine.simulateWhatIf(
                    customer = c,
                    intervention = defaultInt,
                    clvMedianCutoff = snap.clvMedianCutoff,
                    riskMedianCutoff = snap.churnProbMedianCutoff,
                    trainedModel = repository.trainedModel,
                )
            }
            state.copy(
                searchQuery = "",
                filterQuadrant = ChurnQuadrant.HIGH_CLV_HIGH_RISK,
                filterContract = null,
                filterCampaignStatus = null,
                topTargetSliceOnly = false,
                sortOption = TargetSortOption.REVENUE_AT_RISK,
                filteredTargets = filtered,
                inspectedCustomer = targetCustomer ?: state.inspectedCustomer,
                whatIfIntervention = nextWhatIf?.first ?: state.whatIfIntervention,
                whatIfResult = nextWhatIf?.second ?: state.whatIfResult,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { state ->
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, query, state.filterQuadrant,
                state.filterContract, state.filterCampaignStatus, state.topTargetSliceOnly, state.sortOption,
            )
            state.copy(searchQuery = query, filteredTargets = filtered)
        }
    }

    fun updateFilterQuadrant(quadrant: ChurnQuadrant?) {
        _uiState.update { state ->
            val next = if (state.filterQuadrant == quadrant) null else quadrant
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, state.searchQuery, next,
                state.filterContract, state.filterCampaignStatus, state.topTargetSliceOnly, state.sortOption,
            )
            state.copy(filterQuadrant = next, filteredTargets = filtered)
        }
    }

    fun updateFilterContract(contract: String?) {
        _uiState.update { state ->
            val next = if (state.filterContract == contract) null else contract
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, state.searchQuery, state.filterQuadrant,
                next, state.filterCampaignStatus, state.topTargetSliceOnly, state.sortOption,
            )
            state.copy(filterContract = next, filteredTargets = filtered)
        }
    }

    fun updateFilterCampaignStatus(status: CampaignStatus?) {
        _uiState.update { state ->
            val next = if (state.filterCampaignStatus == status) null else status
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, state.searchQuery, state.filterQuadrant,
                state.filterContract, next, state.topTargetSliceOnly, state.sortOption,
            )
            state.copy(filterCampaignStatus = next, filteredTargets = filtered)
        }
    }

    fun toggleTopTargetSlice() {
        _uiState.update { state ->
            val next = !state.topTargetSliceOnly
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, state.searchQuery, state.filterQuadrant,
                state.filterContract, state.filterCampaignStatus, next, state.sortOption,
            )
            state.copy(topTargetSliceOnly = next, filteredTargets = filtered)
        }
    }

    fun updateSortOption(sort: TargetSortOption) {
        _uiState.update { state ->
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.campaignStatuses, state.searchQuery, state.filterQuadrant,
                state.filterContract, state.filterCampaignStatus, state.topTargetSliceOnly, sort,
            )
            state.copy(sortOption = sort, filteredTargets = filtered)
        }
    }

    fun updateCampaignStatus(customerId: String, status: CampaignStatus) {
        val datasetKey = _uiState.value.selectedDataset.name
        viewModelScope.launch {
            repository.updateCampaignStatus(datasetKey, customerId, status)
        }
    }

    fun clearCampaignTracker() {
        val datasetKey = _uiState.value.selectedDataset.name
        viewModelScope.launch {
            repository.clearCampaignStatuses(datasetKey)
            _uiState.update { it.copy(snackbarMessage = "Campaign tracker cleared for ${_uiState.value.selectedDataset.shortLabel}") }
        }
    }

    fun saveCurrentRunSnapshot() {
        val snap = _uiState.value.snapshot ?: return
        viewModelScope.launch {
            repository.saveAnalysisRun(snap)
            _uiState.update { it.copy(snackbarMessage = "Scenario saved to Room history (compare in Settings)") }
        }
    }

    fun deleteSavedRun(id: Long) {
        viewModelScope.launch {
            repository.deleteSavedRun(id)
        }
    }

    fun openCustomerInspector(customer: CustomerRecord) {
        val snap = _uiState.value.snapshot ?: return
        val defaultIntervention = WhatIfIntervention(
            discountRate = _uiState.value.assumptions.retentionDiscountRate,
        )
        val result = ChurnClvEngine.simulateWhatIf(
            customer = customer,
            intervention = defaultIntervention,
            clvMedianCutoff = snap.clvMedianCutoff,
            riskMedianCutoff = snap.churnProbMedianCutoff,
            trainedModel = repository.trainedModel,
        )
        _uiState.update {
            it.copy(
                inspectedCustomer = customer,
                whatIfIntervention = defaultIntervention,
                whatIfResult = result,
                outreachDraft = null,
            )
        }
    }

    fun dismissCustomerInspector() {
        _uiState.update { it.copy(inspectedCustomer = null, whatIfResult = null, outreachDraft = null) }
    }

    fun updateWhatIfIntervention(transform: (WhatIfIntervention) -> WhatIfIntervention) {
        val state = _uiState.value
        val customer = state.inspectedCustomer ?: return
        val snap = state.snapshot ?: return
        val updated = transform(state.whatIfIntervention)
        val result = ChurnClvEngine.simulateWhatIf(
            customer = customer,
            intervention = updated,
            clvMedianCutoff = snap.clvMedianCutoff,
            riskMedianCutoff = snap.churnProbMedianCutoff,
            trainedModel = repository.trainedModel,
        )
        _uiState.update { it.copy(whatIfIntervention = updated, whatIfResult = result) }
    }

    fun generateOutreachDraft(channel: OutreachChannel) {
        val state = _uiState.value
        val customer = state.inspectedCustomer ?: return
        _uiState.update { it.copy(isDraftingOutreach = true) }
        viewModelScope.launch {
            val draft = copilotEngine.draftRetentionOutreach(
                customer = customer,
                channel = channel,
                discountRate = state.whatIfIntervention.discountRate,
                currencySymbol = state.assumptions.currencySymbol,
            )
            _uiState.update { it.copy(isDraftingOutreach = false, outreachDraft = draft) }
        }
    }

    fun askCopilot(question: String) {
        val snap = _uiState.value.snapshot ?: return
        val runs = _uiState.value.savedRuns
        _uiState.update {
            it.copy(
                copilotMessages = it.copilotMessages + CopilotMessage(isUser = true, text = question),
                isCopilotThinking = true,
            )
        }
        viewModelScope.launch {
            val (reply, engineTag) = copilotEngine.askDashboardQuestion(question, snap, runs)
            _uiState.update {
                it.copy(
                    copilotMessages = it.copilotMessages + CopilotMessage(isUser = false, text = reply, engineTag = engineTag),
                    isCopilotThinking = false,
                )
            }
        }
    }

    fun updateCustomScenario(transform: (CustomScenarioInput) -> CustomScenarioInput) {
        val state = _uiState.value
        val snap = state.snapshot ?: return
        val updated = transform(state.customScenario)
        val scored = ChurnClvEngine.scoreCustomScenario(
            updated,
            state.assumptions,
            snap.clvMedianCutoff,
            snap.churnProbMedianCutoff,
        )
        _uiState.update { it.copy(customScenario = updated, customScoredCustomer = scored) }
    }

    fun testBackendConnection(url: String) {
        _uiState.update {
            it.copy(
                apiSyncStatus = it.apiSyncStatus.copy(
                    endpointUrl = url,
                    isChecking = true,
                    statusMessage = "Testing $url/health…",
                )
            )
        }
        viewModelScope.launch {
            repository.checkBackendHealth(url)
                .onSuccess { msg ->
                    _uiState.update {
                        it.copy(
                            apiSyncStatus = it.apiSyncStatus.copy(
                                isConnected = true,
                                isChecking = false,
                                statusMessage = msg,
                            ),
                            snackbarMessage = msg,
                        )
                    }
                }
                .onFailure { err ->
                    val fallbackMsg = "Offline (${err.message ?: "Unreachable"}) — On-Device Scoring Active"
                    _uiState.update {
                        it.copy(
                            apiSyncStatus = it.apiSyncStatus.copy(
                                isConnected = false,
                                isChecking = false,
                                statusMessage = fallbackMsg,
                            ),
                            snackbarMessage = "Backend unreachable — staying on local LiteRT/L2 scoring",
                        )
                    }
                }
        }
    }

    fun syncScoresFromBackend(url: String) {
        val cohort = activeCohort ?: return
        _uiState.update {
            it.copy(
                apiSyncStatus = it.apiSyncStatus.copy(
                    endpointUrl = url,
                    isChecking = true,
                    statusMessage = "Syncing predictions from $url/score…",
                )
            )
        }
        viewModelScope.launch {
            repository.syncCohortWithBackend(url, cohort)
                .onSuccess { (updatedCohort, syncedCount) ->
                    activeCohort = updatedCohort
                    val snapshot = withContext(Dispatchers.Default) {
                        ChurnClvEngine.buildSnapshot(updatedCohort, _uiState.value.assumptions)
                    }
                    _uiState.update { state ->
                        val filtered = applyTargetFilters(
                            snapshot,
                            state.campaignStatuses,
                            state.searchQuery,
                            state.filterQuadrant,
                            state.filterContract,
                            state.filterCampaignStatus,
                            state.topTargetSliceOnly,
                            state.sortOption,
                        )
                        state.copy(
                            snapshot = snapshot,
                            filteredTargets = filtered,
                            apiSyncStatus = state.apiSyncStatus.copy(
                                isConnected = true,
                                isChecking = false,
                                lastSyncedCount = syncedCount,
                                statusMessage = "Synced $syncedCount live scores from FastAPI/DGX",
                            ),
                            snackbarMessage = "Synced $syncedCount accounts from live backend",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            apiSyncStatus = it.apiSyncStatus.copy(
                                isConnected = false,
                                isChecking = false,
                                statusMessage = "Sync failed (${err.message ?: "Offline"}) — On-Device Active",
                            ),
                            snackbarMessage = "Remote sync failed — using on-device scores",
                        )
                    }
                }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAlertsEnabled(enabled)
            _uiState.update {
                it.copy(
                    snackbarMessage = if (enabled) {
                        "Daily VIP Retention Alerts scheduled via WorkManager"
                    } else {
                        "Scheduled Retention Alerts paused"
                    }
                )
            }
        }
    }

    fun triggerImmediateTestAlert() {
        repository.triggerImmediateAlertDigest()
        _uiState.update { it.copy(snackbarMessage = "Retention Alert digest queued via WorkManager") }
    }

    fun completeOnboarding() {
        viewModelScope.launch { repository.setOnboardingCompleted(true) }
    }

    fun replayOnboarding() {
        viewModelScope.launch { repository.setOnboardingCompleted(false) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun exportFilteredTargetsCsv(onReady: (Uri) -> Unit) {
        val state = _uiState.value
        val snap = state.snapshot ?: return
        val rows = state.filteredTargets.ifEmpty { snap.customers.take(snap.currentTargetMetrics.accounts) }
        viewModelScope.launch {
            runCatching {
                repository.exportTargetListCsv(
                    customers = rows,
                    statuses = state.campaignStatuses,
                    currencySymbol = snap.assumptions.currencySymbol,
                    datasetLabel = snap.datasetLabel,
                )
            }.onSuccess(onReady)
                .onFailure { e ->
                    _uiState.update { it.copy(snackbarMessage = "CSV export failed: ${e.message}") }
                }
        }
    }

    fun exportExecutivePdf(onReady: (Uri) -> Unit) {
        val state = _uiState.value
        val snap = state.snapshot ?: return
        viewModelScope.launch {
            runCatching {
                repository.exportExecutivePdf(snap, state.campaignSummary)
            }.onSuccess(onReady)
                .onFailure { e ->
                    _uiState.update { it.copy(snackbarMessage = "PDF export failed: ${e.message}") }
                }
        }
    }

    fun buildExecutiveReportText(): String {
        val state = _uiState.value
        val snap = state.snapshot ?: return ""
        val sym = snap.assumptions.currencySymbol
        val t = snap.currentTargetMetrics
        val opt = snap.optimalTargetPoint
        val top5 = snap.customers.take(5)

        return buildString {
            appendLine("=== CLV & CHURN PREVENTION EXECUTIVE BRIEF ===")
            appendLine("Dataset: ${snap.datasetLabel} (${Formatters.formatCount(snap.totalAccounts)} accounts)")
            appendLine("Model: ${snap.modelMetadata.sourceLabel}")
            appendLine("Metrics: ROC-AUC ${Formatters.formatDecimal(snap.ablationHybrid.rocAuc, 4)} | PR-AUC ${Formatters.formatDecimal(snap.ablationHybrid.prAuc, 4)} | Lift@10% ${Formatters.formatDecimal(snap.liftAtTop10, 2)}x")
            appendLine()
            appendLine("--- PORTFOLIO EXPOSURE ---")
            appendLine("Total 12-Month CLV: ${Formatters.formatCurrency(snap.totalPortfolioClv12m, sym, compact = true)}")
            appendLine("Total Revenue at Risk: ${Formatters.formatCurrency(snap.totalPortfolioRevenueAtRisk, sym, compact = true)}")
            appendLine()
            appendLine("--- RETENTION CAMPAIGN ROI (${Formatters.roundPercentInt(snap.assumptions.targetFraction)}% • ${snap.assumptions.targetSegmentScope.label}) ---")
            appendLine("Target Accounts: ${Formatters.formatCount(t.accounts)}")
            appendLine("Expected Revenue at Risk: ${Formatters.formatCurrency(t.expectedRevenueAtRisk, sym)}")
            appendLine("Retention Discount Cost (${Formatters.roundPercentInt(snap.assumptions.retentionDiscountRate)}%): ${Formatters.formatCurrency(t.discountCost, sym)}")
            appendLine("Gross Revenue Saved (${Formatters.roundPercentInt(snap.assumptions.expectedRetentionLift)}% lift): ${Formatters.formatCurrency(t.grossRevenueSaved, sym)}")
            appendLine("NET REVENUE SAVED: ${Formatters.formatCurrency(t.netRevenueSaved, sym)} (ROI ${Formatters.formatDecimal(t.roiPercent, 0)}%)")
            appendLine("Optimal Targeting Depth: ${opt.targetPct.toInt()}% (Peak Net Saved: ${Formatters.formatCurrency(opt.netRevenueSaved, sym)})")
            if (state.campaignSummary.totalTracked > 0) {
                val obs = state.campaignSummary.observedSaveRate?.let { Formatters.formatPercent(it) } ?: "Pending"
                appendLine()
                appendLine("--- CAMPAIGN TRACKER ---")
                appendLine("Contacted: ${state.campaignSummary.contactedCount} | Retained: ${state.campaignSummary.retainedCount} | Lost: ${state.campaignSummary.lostCount}")
                appendLine("Observed Save Rate: $obs vs Predicted Lift ${Formatters.roundPercentInt(state.campaignSummary.predictedLift)}%")
            }
            appendLine()
            appendLine("--- TOP 5 PRIORITY ACCOUNTS ---")
            top5.forEachIndexed { idx, c ->
                appendLine("${idx + 1}. ${c.id} | Churn ${Formatters.formatPercent(c.calibratedChurnProb)} | 12M CLV ${Formatters.formatCurrency(c.predictedClv12m, sym)} | At Risk ${Formatters.formatCurrency(c.expectedRevenueAtRisk, sym)}")
            }
        }
    }

    private fun applyTargetFilters(
        snapshot: AnalyticsSnapshot,
        statuses: Map<String, CampaignStatus>,
        query: String,
        quadrant: ChurnQuadrant?,
        contract: String?,
        campaignStatus: CampaignStatus?,
        topSliceOnly: Boolean,
        sort: TargetSortOption,
    ): List<CustomerRecord> {
        val base = if (topSliceOnly) {
            snapshot.customers.take(snapshot.currentTargetMetrics.accounts)
        } else {
            snapshot.customers
        }
        val trimmed = query.trim().lowercase()
        val filtered = base.filter { c ->
            val matchesQuad = quadrant == null || c.quadrant == quadrant
            val matchesContract = contract == null || c.contractType.contains(contract, ignoreCase = true)
            val actualStatus = statuses[c.id] ?: CampaignStatus.UNCONTACTED
            val matchesStatus = campaignStatus == null || actualStatus == campaignStatus
            val matchesQuery = trimmed.isEmpty() ||
                c.id.lowercase().contains(trimmed) ||
                c.contractType.lowercase().contains(trimmed) ||
                c.paymentMethod.lowercase().contains(trimmed)
            matchesQuad && matchesContract && matchesStatus && matchesQuery
        }
        return when (sort) {
            TargetSortOption.REVENUE_AT_RISK -> filtered.sortedByDescending { it.expectedRevenueAtRisk }
            TargetSortOption.CHURN_PROB -> filtered.sortedByDescending { it.calibratedChurnProb }
            TargetSortOption.CLV_12M -> filtered.sortedByDescending { it.predictedClv12m }
        }
    }
}
