package com.example.mbaanalysis.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.ui.screens.ExecutiveScreen
import com.example.mbaanalysis.ui.screens.ExplainabilityScreen
import com.example.mbaanalysis.ui.theme.MbaAnalysisTheme

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExecutiveDashboardPreview() {
    val state = remember {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 240, seed = 42)
        val assumptions = BusinessAssumptions(currencySymbol = "₹")
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, assumptions)
        MainUiState(
            isLoading = false,
            selectedDataset = DatasetType.KKBOX,
            assumptions = assumptions,
            snapshot = snapshot,
            filteredTargets = snapshot.customers,
        )
    }
    MbaAnalysisTheme {
        ExecutiveScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
            onSelectDataset = {},
            onToggleCurrency = {},
            onSelectMatrixQuadrant = {},
            onUpdateAssumptions = {},
            onInspectCustomer = {},
            onShareExecutiveReport = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun ExplainabilityPreview() {
    val state = remember {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 240, seed = 42)
        val assumptions = BusinessAssumptions(currencySymbol = "₹")
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, assumptions)
        MainUiState(
            isLoading = false,
            selectedDataset = DatasetType.KKBOX,
            assumptions = assumptions,
            snapshot = snapshot,
            filteredTargets = snapshot.customers,
        )
    }
    MbaAnalysisTheme {
        ExplainabilityScreen(
            state = state,
            contentPadding = PaddingValues(0.dp),
        )
    }
}
