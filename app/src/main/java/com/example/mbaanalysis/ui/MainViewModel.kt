package com.example.mbaanalysis.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.mbaanalysis.data.repository.AnalyticsRepository
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.engine.ScoredCohort
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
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
    // Customer 360 + What-If sheet / detail pane
    val inspectedCustomer: CustomerRecord? = null,
    val whatIfIntervention: WhatIfIntervention = WhatIfIntervention(),
    val whatIfResult: WhatIfResult? = null,
    // Lab tab
    val customScenario: CustomScenarioInput = CustomScenarioInput(),
    val customScoredCustomer: CustomerRecord? = null,
    // Settings, Onboarding & Saved Runs
    val settingsLoaded: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val onboardingCompleted: Boolean = true,
    val savedRuns: List<SavedRunSummary> = emptyList(),
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: AnalyticsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeCohort: ScoredCohort? = null
    private var campaignObserverJob: Job? = null

    init {
        observeSettingsAndRuns()
        initializeStartup()
    }

    private fun observeSettingsAndRuns() {
        viewModelScope.launch {
            repository.userSettings.collect { settings ->
                _uiState.update {
                    it.copy(
                        settingsLoaded = true,
                        themeMode = settings.themeMode,
                        dynamicColor = settings.dynamicColor,
                        onboardingCompleted = settings.onboardingCompleted,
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
            )
        }
        loadDataset(dataset)
    }

    fun importCsvFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val cohort = repository.importCsvFromUri(uri)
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
                        customScoredCustomer = customScored,
                        snackbarMessage = "Imported ${Formatters.formatCount(snapshot.totalAccounts)} accounts from ${cohort.datasetLabel}",
                    )
                }
                observeCampaignForDataset(DatasetType.CUSTOM_CSV.name)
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
                _uiState.update { state ->
                    val summary = ChurnClvEngine.computeCampaignSummary(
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
                        campaignSummary = summary,
                        filteredTargets = filtered,
                        customScoredCustomer = customScored,
                    )
                }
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

    private fun observeCampaignForDataset(datasetKey: String) {
        campaignObserverJob?.cancel()
        campaignObserverJob = viewModelScope.launch {
            repository.observeCampaignStatuses(datasetKey).collect { statuses ->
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
        _uiState.update { state ->
            val summary = ChurnClvEngine.computeCampaignSummary(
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
                campaignSummary = summary,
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
            _uiState.update { it.copy(snackbarMessage = "Scenario saved to Room history") }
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
        )
        _uiState.update {
            it.copy(
                inspectedCustomer = customer,
                whatIfIntervention = defaultIntervention,
                whatIfResult = result,
            )
        }
    }

    fun dismissCustomerInspector() {
        _uiState.update { it.copy(inspectedCustomer = null, whatIfResult = null) }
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
        )
        _uiState.update { it.copy(whatIfIntervention = updated, whatIfResult = result) }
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

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { repository.setDynamicColor(enabled) }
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
            appendLine("Metrics: ROC-AUC ${Formatters.formatDecimal(snap.ablationHybrid.rocAuc, 4)} | PR-AUC ${Formatters.formatDecimal(snap.ablationHybrid.prAuc, 4)}")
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
