package com.example.mbaanalysis.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.ThemeMode
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.ui.screens.ExecutiveScreen
import com.example.mbaanalysis.ui.screens.ExplainabilityScreen
import com.example.mbaanalysis.ui.screens.OnboardingScreen
import com.example.mbaanalysis.ui.screens.TargetsScreen
import com.example.mbaanalysis.ui.theme.MbaAnalysisTheme

private fun buildPreviewState(): MainUiState {
    val cohort = ChurnClvEngine.generateKkboxCohort(count = 240, seed = 42)
    val assumptions = BusinessAssumptions(currencySymbol = "₹")
    val snapshot = ChurnClvEngine.buildSnapshot(cohort, assumptions)
    val first = snapshot.customers.first()
    val statuses = mapOf(
        snapshot.customers[0].id to CampaignStatus.RETAINED,
        snapshot.customers[1].id to CampaignStatus.CONTACTED,
        snapshot.customers[2].id to CampaignStatus.RETAINED,
        snapshot.customers[3].id to CampaignStatus.LOST,
    )
    val summary = ChurnClvEngine.computeCampaignSummary(snapshot.customers, statuses, assumptions.expectedRetentionLift)
    val whatIf = ChurnClvEngine.simulateWhatIf(
        first,
        WhatIfIntervention(upgradeToAnnualContract = true, applyRetentionDiscount = true),
        snapshot.clvMedianCutoff,
        snapshot.churnProbMedianCutoff,
    )
    return MainUiState(
        isLoading = false,
        selectedDataset = DatasetType.KKBOX,
        assumptions = assumptions,
        snapshot = snapshot,
        filteredTargets = snapshot.customers,
        campaignStatuses = statuses,
        campaignSummary = summary,
        inspectedCustomer = first,
        whatIfIntervention = WhatIfIntervention(upgradeToAnnualContract = true, applyRetentionDiscount = true),
        whatIfResult = whatIf,
    )
}

@Preview(name = "Executive Light", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExecutiveDashboardPreview() {
    val state = remember { buildPreviewState() }
    MbaAnalysisTheme(themeMode = ThemeMode.LIGHT) {
        ExecutiveScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
            isWideScreen = false,
            onSelectDataset = {},
            onImportCsvClick = {},
            onToggleCurrency = {},
            onSelectMatrixQuadrant = {},
            onUpdateAssumptions = {},
            onSaveRunSnapshot = {},
            onInspectCustomer = {},
            onOpenExportSheet = {},
        )
    }
}

@Preview(name = "Executive Dark", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExecutiveDarkPreview() {
    val state = remember { buildPreviewState() }
    MbaAnalysisTheme(themeMode = ThemeMode.DARK) {
        ExecutiveScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
            isWideScreen = false,
            onSelectDataset = {},
            onImportCsvClick = {},
            onToggleCurrency = {},
            onSelectMatrixQuadrant = {},
            onUpdateAssumptions = {},
            onSaveRunSnapshot = {},
            onInspectCustomer = {},
            onOpenExportSheet = {},
        )
    }
}

@Preview(name = "Targets Tablet Two-Pane", showBackground = true, widthDp = 1024, heightDp = 768)
@Composable
fun TargetsTabletPreview() {
    val state = remember { buildPreviewState() }
    MbaAnalysisTheme(themeMode = ThemeMode.LIGHT) {
        TargetsScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
            useTwoPane = true,
            onSearchQueryChange = {},
            onSelectQuadrant = {},
            onSelectContract = {},
            onSelectCampaignStatusFilter = {},
            onToggleTopSlice = {},
            onSelectSort = {},
            onSelectCustomer = {},
            onUpdateCampaignStatus = { _, _ -> },
            onClearCampaignTracker = {},
            onUpdateWhatIf = {},
            onExportTargetsCsv = {},
        )
    }
}

@Preview(name = "Explainability", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExplainabilityPreview() {
    val state = remember { buildPreviewState() }
    MbaAnalysisTheme(themeMode = ThemeMode.LIGHT) {
        ExplainabilityScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Onboarding", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun OnboardingPreview() {
    MbaAnalysisTheme(themeMode = ThemeMode.LIGHT) {
        OnboardingScreen(onFinish = {})
    }
}
