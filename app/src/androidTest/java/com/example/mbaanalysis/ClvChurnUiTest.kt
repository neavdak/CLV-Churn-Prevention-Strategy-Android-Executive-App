package com.example.mbaanalysis

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.LiteRtRuntimeStatus
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.screens.ExecutiveScreen
import com.example.mbaanalysis.ui.screens.ExplainabilityScreen
import com.example.mbaanalysis.ui.screens.OnboardingScreen
import com.example.mbaanalysis.ui.theme.MbaAnalysisTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClvChurnUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingScreen_skipTriggersFinishCallback() {
        var finished = false
        composeRule.setContent {
            MbaAnalysisTheme {
                OnboardingScreen(onFinish = { finished = true })
            }
        }

        composeRule.onNodeWithText("Retention is 5× Cheaper Than Acquisition").assertIsDisplayed()
        composeRule.onNodeWithText("Skip").performClick()
        assertTrue(finished)
    }

    @Test
    fun executiveScreen_displaysHeroRoiAndImportCsvAction() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 120, seed = 42)
        val assumptions = BusinessAssumptions(currencySymbol = "₹")
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, assumptions)
        val state = MainUiState(
            isLoading = false,
            selectedDataset = DatasetType.KKBOX,
            assumptions = assumptions,
            snapshot = snapshot,
            filteredTargets = snapshot.customers,
        )

        var importClicked = false
        composeRule.setContent {
            MbaAnalysisTheme {
                ExecutiveScreen(
                    state = state,
                    contentPadding = PaddingValues(0.dp),
                    onSelectDataset = {},
                    onImportCsvClick = { importClicked = true },
                    onToggleCurrency = {},
                    onSelectMatrixQuadrant = {},
                    onUpdateAssumptions = {},
                    onSaveRunSnapshot = {},
                    onInspectCustomer = {},
                    onOpenExportSheet = {},
                )
            }
        }

        composeRule.onNodeWithText("Import CSV").assertIsDisplayed()
        composeRule.onNodeWithText("Import CSV").performClick()
        assertTrue(importClicked)
    }

    @Test
    fun explainabilityScreen_rendersLiteRtEngineAndShapSection() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 120, seed = 42)
        val assumptions = BusinessAssumptions()
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, assumptions)
        val state = MainUiState(
            isLoading = false,
            selectedDataset = DatasetType.KKBOX,
            assumptions = assumptions,
            snapshot = snapshot,
            liteRtStatus = LiteRtRuntimeStatus(isReady = true, acceleratorLabel = "LiteRT CPU (Play Services)", avgLatencyMs = 0.42),
        )

        composeRule.setContent {
            MbaAnalysisTheme {
                ExplainabilityScreen(
                    state = state,
                    contentPadding = PaddingValues(0.dp),
                )
            }
        }

        composeRule.onNodeWithText("Active On-Device Scoring Engine").assertIsDisplayed()
        composeRule.onNodeWithText("Top Tabular Churn Triggers (SHAP)").assertIsDisplayed()
    }
}
