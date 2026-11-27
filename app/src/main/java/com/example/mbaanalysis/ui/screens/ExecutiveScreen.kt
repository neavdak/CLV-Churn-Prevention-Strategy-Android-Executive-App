package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.components.KpiTile
import com.example.mbaanalysis.ui.components.PrioritizationMatrixChart
import com.example.mbaanalysis.ui.components.RoiSensitivityChart
import com.example.mbaanalysis.ui.components.SectionCard
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor
import kotlin.math.roundToInt

@Composable
fun ExecutiveScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    onSelectDataset: (DatasetType) -> Unit,
    onToggleCurrency: () -> Unit,
    onSelectMatrixQuadrant: (ChurnQuadrant?) -> Unit,
    onUpdateAssumptions: ((BusinessAssumptions) -> BusinessAssumptions) -> Unit,
    onInspectCustomer: (CustomerRecord) -> Unit,
    onShareExecutiveReport: () -> Unit,
) {
    val snap = state.snapshot ?: return
    val sym = snap.assumptions.currencySymbol
    val target = snap.currentTargetMetrics
    val optimal = snap.optimalTargetPoint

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
        // Dataset & Currency Switcher Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatasetType.entries.forEach { ds ->
                        val selected = ds == state.selectedDataset
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDataset(ds) },
                            label = { Text(ds.shortLabel, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onToggleCurrency,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.CurrencyExchange,
                                contentDescription = "Switch currency",
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = sym,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    IconButton(onClick = onShareExecutiveReport) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = "Share Executive Brief",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Hero Executive Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1E1B4B), Color(0xFF312E81), Color(0xFF0F766E))
                        )
                    )
                    .padding(18.dp),
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "5x Cheaper to Retain Than Acquire",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.25f),
                        ) {
                            Text(
                                text = "Optimal @ ${optimal.targetPct.toInt()}%",
                                color = Color(0xFF6EE7B7),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Net Revenue Saved (Top ${Formatters.roundPercentInt(snap.assumptions.targetFraction)}%)",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = Formatters.formatCurrency(target.netRevenueSaved, sym),
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "${Formatters.formatCount(target.accounts)} priority accounts • Gross saved ${Formatters.formatCurrency(target.grossRevenueSaved, sym, compact = true)} minus ${Formatters.formatCurrency(target.discountCost, sym, compact = true)} offer cost",
                        color = Color.White.copy(alpha = 0.82f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }

        // 2x2 KPI Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "Portfolio 12M CLV",
                        value = Formatters.formatCurrency(snap.totalPortfolioClv12m, sym, compact = true),
                        caption = "${Formatters.formatCount(snap.totalAccounts)} accounts",
                        accentColor = ExecutiveColors.IndigoBright,
                        icon = Icons.Rounded.Groups,
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "Revenue at Risk",
                        value = Formatters.formatCurrency(snap.totalPortfolioRevenueAtRisk, sym, compact = true),
                        caption = "${Formatters.formatPercent(snap.actualChurnRate)} base churn",
                        accentColor = ExecutiveColors.Crimson,
                        icon = Icons.Rounded.WarningAmber,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    KpiTile(
                        label = "Targeted Risk Pool",
                        value = Formatters.formatCurrency(target.expectedRevenueAtRisk, sym, compact = true),
                        caption = "Top ${Formatters.roundPercentInt(snap.assumptions.targetFraction)}% value-risk",
                        accentColor = ExecutiveColors.Amber,
                        icon = Icons.AutoMirrored.Rounded.TrendingDown,
                        modifier = Modifier.weight(1f),
                    )
                    KpiTile(
                        label = "Peak Net ROI",
                        value = Formatters.formatCurrency(optimal.netRevenueSaved, sym, compact = true),
                        caption = "At ${optimal.targetPct.toInt()}% depth",
                        accentColor = ExecutiveColors.Emerald,
                        icon = Icons.Rounded.Savings,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // 2x2 Prioritization Matrix Card
        item {
            SectionCard(
                title = "2×2 Retention Prioritization Matrix",
                subtitle = "Predicted 12-Month CLV vs. Calibrated Next-Month Churn Risk",
            ) {
                PrioritizationMatrixChart(
                    points = snap.matrixSample,
                    clvCutoff = snap.clvMedianCutoff,
                    riskCutoff = snap.churnProbMedianCutoff,
                    currencySymbol = sym,
                    selectedQuadrant = state.selectedMatrixQuadrant,
                    onSelectCustomer = onInspectCustomer,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    snap.quadrantSummaries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { qs ->
                                val isSelected = state.selectedMatrixQuadrant == qs.quadrant
                                val qColor = qs.quadrant.accentColor()
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onSelectMatrixQuadrant(qs.quadrant) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) qColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) qColor else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(qColor),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = qs.quadrant.shortLabel,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "${Formatters.formatCount(qs.count)} accts • ${Formatters.formatCurrency(qs.revenueAtRisk, sym, compact = true)} risk",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ROI Sensitivity Curve (5% - 50%)
        item {
            SectionCard(
                title = "ROI Sensitivity Curve (5%–50%)",
                subtitle = "Net revenue saved after retention offer cost across targeting depths",
                trailing = {
                    Icon(
                        Icons.Rounded.AutoGraph,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
            ) {
                RoiSensitivityChart(
                    curve = snap.roiCurve,
                    currentTargetPct = snap.assumptions.targetFraction * 100.0,
                    optimalTargetPct = optimal.targetPct,
                    currencySymbol = sym,
                )
            }
        }

        // Live Business Assumptions Simulator
        item {
            SectionCard(
                title = "Strategy & ROI Calibration Levers",
                subtitle = "Matches src/config.py BusinessConfig — updates all charts live",
            ) {
                AssumptionSlider(
                    label = "Targeting Depth (Top Value-at-Risk)",
                    valueLabel = "${Formatters.roundPercentInt(snap.assumptions.targetFraction)}%",
                    value = snap.assumptions.targetFraction.toFloat(),
                    range = 0.05f..0.50f,
                    steps = 8,
                    onValueChange = { v ->
                        val snapped = ((v * 20f).roundToInt() / 20.0).coerceIn(0.05, 0.50)
                        onUpdateAssumptions { it.copy(targetFraction = snapped) }
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                AssumptionSlider(
                    label = "Retention Offer Discount Rate",
                    valueLabel = "${Formatters.roundPercentInt(snap.assumptions.retentionDiscountRate)}%",
                    value = snap.assumptions.retentionDiscountRate.toFloat(),
                    range = 0.05f..0.35f,
                    steps = 5,
                    onValueChange = { v ->
                        val snapped = ((v * 20f).roundToInt() / 20.0).coerceIn(0.05, 0.35)
                        onUpdateAssumptions { it.copy(retentionDiscountRate = snapped) }
                    },
                )
                Spacer(modifier = Modifier.height(10.dp))
                AssumptionSlider(
                    label = "Expected Retention Lift (Save Rate)",
                    valueLabel = "${Formatters.roundPercentInt(snap.assumptions.expectedRetentionLift)}%",
                    value = snap.assumptions.expectedRetentionLift.toFloat(),
                    range = 0.10f..0.70f,
                    steps = 11,
                    onValueChange = { v ->
                        val snapped = ((v * 20f).roundToInt() / 20.0).coerceIn(0.10, 0.70)
                        onUpdateAssumptions { it.copy(expectedRetentionLift = snapped) }
                    },
                )
            }
        }
    }
}

@Composable
private fun AssumptionSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}
