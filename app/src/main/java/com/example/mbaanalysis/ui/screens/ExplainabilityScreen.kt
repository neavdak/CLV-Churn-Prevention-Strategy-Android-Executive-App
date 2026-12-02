package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.ModelAblationMetrics
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.components.AblationCurvesChart
import com.example.mbaanalysis.ui.components.CalibrationReliabilityChart
import com.example.mbaanalysis.ui.components.CohortSurvivalCurveChart
import com.example.mbaanalysis.ui.components.GainLiftCurveChart
import com.example.mbaanalysis.ui.components.SectionCard
import com.example.mbaanalysis.ui.components.ShapSummaryBarChart
import com.example.mbaanalysis.ui.components.TemporalHeatmapChart
import com.example.mbaanalysis.ui.theme.ExecutiveColors

@Composable
fun ExplainabilityScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
) {
    val snap = state.snapshot ?: return
    var showRocCurve by rememberSaveable { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(contentPadding),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 10.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 0. Model Provenance & LiteRT On-Device Runtime Card
        item {
            val meta = snap.modelMetadata
            val litert = state.liteRtStatus
            SectionCard(
                title = "Active On-Device Scoring Engine",
                subtitle = meta.modelVersion,
            ) {
                Text(
                    text = meta.sourceLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = (if (litert.isReady) ExecutiveColors.Emerald else ExecutiveColors.IndigoBright).copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, (if (litert.isReady) ExecutiveColors.Emerald else ExecutiveColors.IndigoBright).copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        val latencyStr = litert.avgLatencyMs?.let { " • ${Formatters.formatDecimal(it, 2)} ms/infer" }.orEmpty()
                        Text(
                            text = "LiteRT MLP (18→16→8→1 .tflite): ${litert.acceleratorLabel}$latencyStr",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (litert.isReady) ExecutiveColors.Emerald else ExecutiveColors.IndigoBright,
                        )
                        if (meta.isTrainedWeights && meta.holdoutHybridRocAuc > 0.0) {
                            Text(
                                text = "80/20 stratified holdout (${Formatters.formatCount(meta.trainedOnRows)} train / ${Formatters.formatCount(meta.validatedOnRows)} test) • Ensemble AUC ${Formatters.formatDecimal(meta.holdoutHybridRocAuc, 4)} • MLP AUC ${Formatters.formatDecimal(meta.mlpHoldoutRocAuc, 4)} vs Baseline ${Formatters.formatDecimal(meta.holdoutBaselineRocAuc, 4)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // 1. Global SHAP Churn Triggers
        item {
            SectionCard(
                title = "Top Tabular Churn Triggers (SHAP)",
                subtitle = "Mean |SHAP| impact across ${Formatters.formatCount(snap.totalAccounts)} accounts • Red = Churn Risk, Teal = Retention",
            ) {
                ShapSummaryBarChart(drivers = snap.globalShapDrivers)
            }
        }

        // 2. Cumulative Gains & Lift Chart
        if (snap.gainLiftCurve.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Cumulative Gains & Lift Curve",
                    subtitle = "How many churners are captured when targeting the top risk deciles vs. random outreach",
                ) {
                    GainLiftCurveChart(
                        points = snap.gainLiftCurve,
                        liftAtTop10 = snap.liftAtTop10,
                    )
                }
            }
        }

        // 3. Probability Calibration Reliability Plot
        if (snap.calibrationBins.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Probability Calibration & Reliability",
                    subtitle = "Predicted churn probabilities vs. observed churn rates across 10 reliability bins",
                ) {
                    CalibrationReliabilityChart(
                        bins = snap.calibrationBins,
                        ece = snap.expectedCalibrationError,
                        brierScore = snap.ablationHybrid.brierScore,
                    )
                }
            }
        }

        // 4. Cohort Survival / Tenure Retention Curve
        if (snap.survivalCurves.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Cohort Survival Curve by Contract",
                    subtitle = "Kaplan–Meier style retention curve highlighting Month 1–6 churn cliffs",
                ) {
                    CohortSurvivalCurveChart(series = snap.survivalCurves)
                }
            }
        }

        // 5. 30-Day Temporal Behavioral Heatmap
        item {
            SectionCard(
                title = "30-Day Temporal Churn Heatmap",
                subtitle = "Sequence branch attribution (D-29 to D-0) mirroring explain_shap.py",
            ) {
                TemporalHeatmapChart(heatmap = snap.temporalHeatmap)
            }
        }

        // 6. Model Ablation
        item {
            SectionCard(
                title = "Model Ablation & Discrimination",
                subtitle = "${snap.ablationHybrid.modelName} vs. ${snap.ablationBaseline.modelName}",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = showRocCurve,
                            onClick = { showRocCurve = true },
                            label = { Text("ROC", style = MaterialTheme.typography.labelSmall) },
                        )
                        FilterChip(
                            selected = !showRocCurve,
                            onClick = { showRocCurve = false },
                            label = { Text("PR", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                },
            ) {
                AblationCurvesChart(
                    baseline = snap.ablationBaseline,
                    hybrid = snap.ablationHybrid,
                    showRoc = showRocCurve,
                )
                Spacer(modifier = Modifier.height(14.dp))
                AblationMetricsTable(
                    baseline = snap.ablationBaseline,
                    hybrid = snap.ablationHybrid,
                )
            }
        }
    }
}

@Composable
private fun AblationMetricsTable(
    baseline: ModelAblationMetrics,
    hybrid: ModelAblationMetrics,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Metric", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                Text("Baseline", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("Hybrid", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ExecutiveColors.IndigoBright, modifier = Modifier.weight(1f))
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            MetricRow("ROC-AUC", Formatters.formatDecimal(baseline.rocAuc, 4), Formatters.formatDecimal(hybrid.rocAuc, 4), higherIsBetter = true)
            MetricRow("PR-AUC", Formatters.formatDecimal(baseline.prAuc, 4), Formatters.formatDecimal(hybrid.prAuc, 4), higherIsBetter = true)
            MetricRow("Prec@Top10%", Formatters.formatPercent(baseline.precisionAtTop10), Formatters.formatPercent(hybrid.precisionAtTop10), higherIsBetter = true)
            MetricRow("F1 @ 0.50", Formatters.formatDecimal(baseline.f1AtHalf, 3), Formatters.formatDecimal(hybrid.f1AtHalf, 3), higherIsBetter = true)
            MetricRow("Log Loss", Formatters.formatDecimal(baseline.logLoss, 4), Formatters.formatDecimal(hybrid.logLoss, 4), higherIsBetter = false)
            MetricRow("Brier Score", Formatters.formatDecimal(baseline.brierScore, 4), Formatters.formatDecimal(hybrid.brierScore, 4), higherIsBetter = false)
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    baseVal: String,
    hybridVal: String,
    higherIsBetter: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.2f),
        )
        Text(
            text = baseVal,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$hybridVal ${if (higherIsBetter) "↑" else "↓"}",
            style = MaterialTheme.typography.labelMedium,
            color = ExecutiveColors.Emerald,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
    }
}
