package com.example.mbaanalysis

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.mbaanalysis.ui.MainViewModel
import com.example.mbaanalysis.ui.screens.CustomerDetailSheet
import com.example.mbaanalysis.ui.screens.ExecutiveScreen
import com.example.mbaanalysis.ui.screens.ExplainabilityScreen
import com.example.mbaanalysis.ui.screens.PipelineLabScreen
import com.example.mbaanalysis.ui.screens.TargetsScreen
import com.example.mbaanalysis.ui.theme.MbaAnalysisTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    EXECUTIVE("Executive", Icons.Rounded.Analytics),
    TARGETS("Targets", Icons.Rounded.Groups),
    EXPLAIN("SHAP & ML", Icons.Rounded.Insights),
    LAB("Scoring Lab", Icons.Rounded.Science),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            MbaAnalysisTheme {
                ClvChurnApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClvChurnApp(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeTab by rememberSaveable { mutableStateOf(AppTab.EXECUTIVE) }
    val context = LocalContext.current

    fun shareBrief() {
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                            text = state.selectedDataset.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        },
    ) { innerPadding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Scoring ${state.selectedDataset.shortLabel} with Hybrid CLV + Churn Engine…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            state.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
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
                when (activeTab) {
                    AppTab.EXECUTIVE -> ExecutiveScreen(
                        state = state,
                        contentPadding = innerPadding,
                        onSelectDataset = viewModel::selectDataset,
                        onToggleCurrency = viewModel::toggleCurrencyDisplay,
                        onSelectMatrixQuadrant = viewModel::selectMatrixQuadrant,
                        onUpdateAssumptions = viewModel::updateAssumptions,
                        onInspectCustomer = viewModel::openCustomerInspector,
                        onShareExecutiveReport = ::shareBrief,
                    )
                    AppTab.TARGETS -> TargetsScreen(
                        state = state,
                        contentPadding = innerPadding,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onSelectQuadrant = viewModel::updateFilterQuadrant,
                        onToggleTopSlice = viewModel::toggleTopTargetSlice,
                        onSelectSort = viewModel::updateSortOption,
                        onSelectCustomer = viewModel::openCustomerInspector,
                    )
                    AppTab.EXPLAIN -> ExplainabilityScreen(
                        state = state,
                        contentPadding = innerPadding,
                    )
                    AppTab.LAB -> PipelineLabScreen(
                        state = state,
                        contentPadding = innerPadding,
                        onUpdateScenario = viewModel::updateCustomScenario,
                        onShareExecutiveReport = ::shareBrief,
                    )
                }
            }
        }

        val inspected = state.inspectedCustomer
        val whatIfRes = state.whatIfResult
        if (inspected != null && whatIfRes != null) {
            CustomerDetailSheet(
                customer = inspected,
                intervention = state.whatIfIntervention,
                whatIfResult = whatIfRes,
                currencySymbol = state.assumptions.currencySymbol,
                onUpdateIntervention = viewModel::updateWhatIfIntervention,
                onDismiss = viewModel::dismissCustomerInspector,
            )
        }
    }
}
