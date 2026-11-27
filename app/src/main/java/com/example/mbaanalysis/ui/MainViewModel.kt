package com.example.mbaanalysis.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.engine.ScoredCohort
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.TargetSortOption
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class MainUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val selectedDataset: DatasetType = DatasetType.TELCO,
    val assumptions: BusinessAssumptions = BusinessAssumptions(),
    val snapshot: AnalyticsSnapshot? = null,
    val selectedMatrixQuadrant: ChurnQuadrant? = null,
    // Targets tab filters
    val searchQuery: String = "",
    val filterQuadrant: ChurnQuadrant? = null,
    val topTargetSliceOnly: Boolean = false,
    val sortOption: TargetSortOption = TargetSortOption.REVENUE_AT_RISK,
    val filteredTargets: List<CustomerRecord> = emptyList(),
    // Customer 360 + What-If sheet
    val inspectedCustomer: CustomerRecord? = null,
    val whatIfIntervention: WhatIfIntervention = WhatIfIntervention(),
    val whatIfResult: WhatIfResult? = null,
    // Lab tab
    val customScenario: CustomScenarioInput = CustomScenarioInput(),
    val customScoredCustomer: CustomerRecord? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val cohortCache = ConcurrentHashMap<DatasetType, ScoredCohort>()

    init {
        loadDataset(DatasetType.TELCO)
    }

    fun selectDataset(dataset: DatasetType) {
        if (_uiState.value.selectedDataset == dataset && cohortCache.containsKey(dataset)) return
        val defaultAssumptions = when (dataset) {
            DatasetType.TELCO -> BusinessAssumptions(
                targetFraction = 0.10,
                retentionDiscountRate = 0.15,
                expectedRetentionLift = 0.40,
                currencySymbol = "$",
                currencyMultiplier = 1.0,
            )
            DatasetType.KKBOX -> BusinessAssumptions(
                targetFraction = 0.10,
                retentionDiscountRate = 0.15,
                expectedRetentionLift = 0.40,
                currencySymbol = "₹",
                currencyMultiplier = 1.0,
            )
        }
        _uiState.update {
            it.copy(
                selectedDataset = dataset,
                assumptions = defaultAssumptions,
                selectedMatrixQuadrant = null,
                filterQuadrant = null,
                inspectedCustomer = null,
            )
        }
        loadDataset(dataset)
    }

    private fun loadDataset(dataset: DatasetType) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val cohort = cohortCache[dataset] ?: withContext(Dispatchers.IO) {
                    when (dataset) {
                        DatasetType.TELCO -> {
                            getApplication<Application>().assets
                                .open("telco_customer_churn.csv")
                                .use { stream -> ChurnClvEngine.loadTelcoCohort(stream) }
                        }
                        DatasetType.KKBOX -> {
                            ChurnClvEngine.generateKkboxCohort(count = 2500, seed = 42)
                        }
                    }.also { loaded ->
                        cohortCache[dataset] = loaded
                    }
                }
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
                    val filtered = applyTargetFilters(
                        snapshot = snapshot,
                        query = state.searchQuery,
                        quadrant = state.filterQuadrant,
                        topSliceOnly = state.topTargetSliceOnly,
                        sort = state.sortOption,
                    )
                    state.copy(
                        isLoading = false,
                        snapshot = snapshot,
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

    fun updateAssumptions(transform: (BusinessAssumptions) -> BusinessAssumptions) {
        val current = _uiState.value
        val cohort = cohortCache[current.selectedDataset] ?: return
        val newAssumptions = transform(current.assumptions)
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, newAssumptions)
        val customScored = ChurnClvEngine.scoreCustomScenario(
            current.customScenario,
            newAssumptions,
            snapshot.clvMedianCutoff,
            snapshot.churnProbMedianCutoff,
        )
        _uiState.update { state ->
            val filtered = applyTargetFilters(
                snapshot = snapshot,
                query = state.searchQuery,
                quadrant = state.filterQuadrant,
                topSliceOnly = state.topTargetSliceOnly,
                sort = state.sortOption,
            )
            state.copy(
                assumptions = newAssumptions,
                snapshot = snapshot,
                filteredTargets = filtered,
                customScoredCustomer = customScored,
            )
        }
    }

    fun toggleCurrencyDisplay() {
        val dataset = _uiState.value.selectedDataset
        updateAssumptions { a ->
            if (a.currencySymbol == "$") {
                a.copy(
                    currencySymbol = "₹",
                    currencyMultiplier = if (dataset == DatasetType.TELCO) 84.0 else 1.0,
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
                snap, query, state.filterQuadrant, state.topTargetSliceOnly, state.sortOption
            )
            state.copy(searchQuery = query, filteredTargets = filtered)
        }
    }

    fun updateFilterQuadrant(quadrant: ChurnQuadrant?) {
        _uiState.update { state ->
            val next = if (state.filterQuadrant == quadrant) null else quadrant
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.searchQuery, next, state.topTargetSliceOnly, state.sortOption
            )
            state.copy(filterQuadrant = next, filteredTargets = filtered)
        }
    }

    fun toggleTopTargetSlice() {
        _uiState.update { state ->
            val next = !state.topTargetSliceOnly
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.searchQuery, state.filterQuadrant, next, state.sortOption
            )
            state.copy(topTargetSliceOnly = next, filteredTargets = filtered)
        }
    }

    fun updateSortOption(sort: TargetSortOption) {
        _uiState.update { state ->
            val snap = state.snapshot
            val filtered = if (snap == null) emptyList() else applyTargetFilters(
                snap, state.searchQuery, state.filterQuadrant, state.topTargetSliceOnly, sort
            )
            state.copy(sortOption = sort, filteredTargets = filtered)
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

    fun buildExecutiveReportText(): String {
        val snap = _uiState.value.snapshot ?: return ""
        val sym = snap.assumptions.currencySymbol
        val t = snap.currentTargetMetrics
        val opt = snap.optimalTargetPoint
        val top5 = snap.customers.take(5)

        return buildString {
            appendLine("=== CLV & CHURN PREVENTION EXECUTIVE BRIEF ===")
            appendLine("Dataset: ${snap.dataset.displayName} (${Formatters.formatCount(snap.totalAccounts)} accounts)")
            appendLine("Model: ${snap.ablationHybrid.modelName} | ROC-AUC: ${Formatters.formatDecimal(snap.ablationHybrid.rocAuc, 4)} | PR-AUC: ${Formatters.formatDecimal(snap.ablationHybrid.prAuc, 4)}")
            appendLine()
            appendLine("--- PORTFOLIO EXPOSURE ---")
            appendLine("Total 12-Month CLV: ${Formatters.formatCurrency(snap.totalPortfolioClv12m, sym, compact = true)}")
            appendLine("Total Revenue at Risk: ${Formatters.formatCurrency(snap.totalPortfolioRevenueAtRisk, sym, compact = true)}")
            appendLine()
            appendLine("--- RETENTION CAMPAIGN ROI (${Formatters.roundPercentInt(snap.assumptions.targetFraction)}% TARGET DEPTH) ---")
            appendLine("Target Accounts: ${Formatters.formatCount(t.accounts)}")
            appendLine("Expected Revenue at Risk: ${Formatters.formatCurrency(t.expectedRevenueAtRisk, sym)}")
            appendLine("Retention Discount Cost (${Formatters.roundPercentInt(snap.assumptions.retentionDiscountRate)}%): ${Formatters.formatCurrency(t.discountCost, sym)}")
            appendLine("Gross Revenue Saved (${Formatters.roundPercentInt(snap.assumptions.expectedRetentionLift)}% lift): ${Formatters.formatCurrency(t.grossRevenueSaved, sym)}")
            appendLine("NET REVENUE SAVED: ${Formatters.formatCurrency(t.netRevenueSaved, sym)}")
            appendLine("Optimal Targeting Depth: ${opt.targetPct.toInt()}% (Peak Net Saved: ${Formatters.formatCurrency(opt.netRevenueSaved, sym)})")
            appendLine()
            appendLine("--- TOP 5 PRIORITY ACCOUNTS ---")
            top5.forEachIndexed { idx, c ->
                appendLine("${idx + 1}. ${c.id} | Churn ${Formatters.formatPercent(c.calibratedChurnProb)} | 12M CLV ${Formatters.formatCurrency(c.predictedClv12m, sym)} | At Risk ${Formatters.formatCurrency(c.expectedRevenueAtRisk, sym)}")
            }
        }
    }

    private fun applyTargetFilters(
        snapshot: AnalyticsSnapshot,
        query: String,
        quadrant: ChurnQuadrant?,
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
            val matchesQuery = trimmed.isEmpty() ||
                c.id.lowercase().contains(trimmed) ||
                c.contractType.lowercase().contains(trimmed) ||
                c.paymentMethod.lowercase().contains(trimmed)
            matchesQuad && matchesQuery
        }
        return when (sort) {
            TargetSortOption.REVENUE_AT_RISK -> filtered.sortedByDescending { it.expectedRevenueAtRisk }
            TargetSortOption.CHURN_PROB -> filtered.sortedByDescending { it.calibratedChurnProb }
            TargetSortOption.CLV_12M -> filtered.sortedByDescending { it.predictedClv12m }
        }
    }
}
