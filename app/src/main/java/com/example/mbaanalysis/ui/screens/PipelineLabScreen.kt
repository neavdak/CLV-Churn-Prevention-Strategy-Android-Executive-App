package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.components.LocalShapForceList
import com.example.mbaanalysis.ui.components.QuadrantBadge
import com.example.mbaanalysis.ui.components.SectionCard
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor
import kotlin.math.roundToInt

@Composable
fun PipelineLabScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    onUpdateScenario: ((CustomScenarioInput) -> CustomScenarioInput) -> Unit,
    onImportCsvClick: () -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onShareExecutiveReport: () -> Unit,
) {
    val snap = state.snapshot ?: return
    val scenario = state.customScenario
    val scored = state.customScoredCustomer
    val sym = snap.assumptions.currencySymbol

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
        // 1. Live Scoring Output Card
        if (scored != null) {
            item {
                val riskColor = scored.quadrant.accentColor()
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.5.dp, riskColor.copy(alpha = 0.5f)),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "LIVE SCORING SANDBOX",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = riskColor,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Custom Account Prediction",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            QuadrantBadge(quadrant = scored.quadrant, compact = true)
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            LabStat("Churn Risk", Formatters.formatPercent(scored.calibratedChurnProb), riskColor)
                            LabStat("12M CLV", Formatters.formatCurrency(scored.predictedClv12m, sym), MaterialTheme.colorScheme.onSurface)
                            LabStat("Rev at Risk", Formatters.formatCurrency(scored.expectedRevenueAtRisk, sym), riskColor)
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        LocalShapForceList(drivers = scored.topShapDrivers)
                    }
                }
            }
        }

        // 2. Scenario Input Controls
        item {
            SectionCard(
                title = "Configure Customer Profile",
                subtitle = "Test how tenure, contract, payment, and 30d activity affect Hybrid Risk + CLV",
            ) {
                Text(
                    text = "Tenure: ${scenario.tenureMonths} months",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = scenario.tenureMonths.toFloat(),
                    onValueChange = { v -> onUpdateScenario { it.copy(tenureMonths = v.roundToInt()) } },
                    valueRange = 1f..72f,
                )

                Text(
                    text = "Monthly Charges: ${Formatters.formatCurrency(scenario.monthlySpend * snap.assumptions.currencyMultiplier, sym)}",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = scenario.monthlySpend.toFloat(),
                    onValueChange = { v -> onUpdateScenario { it.copy(monthlySpend = v.roundToInt().toDouble()) } },
                    valueRange = 20f..140f,
                )

                Text(
                    text = "Recent 30-Day Activity Drop: -${scenario.recentActivityDropPct}%",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = scenario.recentActivityDropPct.toFloat(),
                    onValueChange = { v -> onUpdateScenario { it.copy(recentActivityDropPct = v.roundToInt()) } },
                    valueRange = 0f..80f,
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text("Contract Commitment", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Month-to-month", "One year", "Two year").forEach { c ->
                        FilterChip(
                            selected = scenario.contractType == c,
                            onClick = { onUpdateScenario { it.copy(contractType = c) } },
                            label = { Text(c, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Electronic check", "Credit card (automatic)").forEach { pm ->
                        FilterChip(
                            selected = scenario.paymentMethod == pm,
                            onClick = { onUpdateScenario { it.copy(paymentMethod = pm) } },
                            label = {
                                Text(
                                    if (pm.startsWith("Credit")) "Auto-Pay Card" else "Electronic Check",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                LabToggle("Fiber Optic / High-Cost Tier", scenario.fiberOrPremiumTier) { v ->
                    onUpdateScenario { it.copy(fiberOrPremiumTier = v) }
                }
                LabToggle("Online Security Add-On", scenario.hasOnlineSecurity) { v ->
                    onUpdateScenario { it.copy(hasOnlineSecurity = v) }
                }
                LabToggle("Tech Support Add-On", scenario.hasTechSupport) { v ->
                    onUpdateScenario { it.copy(hasTechSupport = v) }
                }
            }
        }

        // 3. Data Import & Executive Export Actions
        item {
            SectionCard(
                title = "Data Import & Deliverables",
                subtitle = "Bring your own CRM / DGX predictions CSV or export boardroom deliverables",
            ) {
                OutlinedButton(
                    onClick = onImportCsvClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import Custom Customer / DGX Predictions CSV")
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onExportPdf,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("PDF Brief", style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = onExportCsv,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Target CSV", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onShareExecutiveReport,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share Plain Text Summary")
                }
            }
        }

        // 4. Repo Architecture & Methodology Card
        item {
            SectionCard(
                title = "DGX Hybrid Pipeline Architecture",
                subtitle = "neavdak/1.-Customer-Lifetime-Value--CLV----Churn-Prevention-Strategy",
            ) {
                PipelineStepRow("1", "Polars Streaming + 30d Sequence Tensor", "src/data_prep.py • (N, 30, 7) memory-mapped behavioral logs + RFM summary")
                PipelineStepRow("2", "Trained L2 Weights & Hybrid Sequence Architecture", "telco_trained_model.json (80/20 Telco split) + DGX Conv1D+BiGRU+Attention CSV ingestion")
                PipelineStepRow("3", "BG/NBD + Gamma-Gamma 12M CLV", "src/clv_model.py • lifetimes probabilistic purchase & monetary value forecast")
                PipelineStepRow("4", "Dual-Input SHAP + 30-Day Temporal Heatmap", "src/explain_shap.py • Exact standardized feature attributions + sequence heatmap")
                PipelineStepRow("5", "2×2 Matrix, ROI Curve & Campaign Tracker", "src/prioritization_matrix.py • Room-persisted outreach tracking vs. predicted lift")
            }
        }
    }
}

@Composable
private fun LabStat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun LabToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PipelineStepRow(step: String, title: String, desc: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(ExecutiveColors.IndigoBright.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = step,
                style = MaterialTheme.typography.labelSmall,
                color = ExecutiveColors.IndigoBright,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
