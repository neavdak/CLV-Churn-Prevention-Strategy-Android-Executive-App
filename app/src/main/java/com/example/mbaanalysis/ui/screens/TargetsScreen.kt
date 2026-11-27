package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.TargetSortOption
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.components.QuadrantBadge
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor

@Composable
fun TargetsScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    onSearchQueryChange: (String) -> Unit,
    onSelectQuadrant: (ChurnQuadrant?) -> Unit,
    onToggleTopSlice: () -> Unit,
    onSelectSort: (TargetSortOption) -> Unit,
    onSelectCustomer: (CustomerRecord) -> Unit,
) {
    val snap = state.snapshot ?: return
    val sym = snap.assumptions.currencySymbol
    val displayed = state.filteredTargets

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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                        }
                    }
                },
                placeholder = { Text("Search customer ID, contract, or payment…") },
            )
        }

        // Filter Chips Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.topTargetSliceOnly,
                    onClick = onToggleTopSlice,
                    label = {
                        Text(
                            "Top ${Formatters.roundPercentInt(snap.assumptions.targetFraction)}% Priority",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                ChurnQuadrant.entries.forEach { q ->
                    FilterChip(
                        selected = state.filterQuadrant == q,
                        onClick = { onSelectQuadrant(q) },
                        label = { Text(q.shortLabel, style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }
        }

        // Sort & Count Banner
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${Formatters.formatCount(displayed.size)} accounts • Tap to simulate offer",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TargetSortOption.entries.forEach { opt ->
                        val active = state.sortOption == opt
                        Surface(
                            onClick = { onSelectSort(opt) },
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }

        items(
            items = displayed.take(250),
            key = { it.id },
        ) { customer ->
            CustomerTargetCard(
                customer = customer,
                currencySymbol = sym,
                onClick = { onSelectCustomer(customer) },
            )
        }

        if (displayed.size > 250) {
            item {
                Text(
                    text = "Showing top 250 of ${Formatters.formatCount(displayed.size)} matching accounts. Use search or filters to narrow down.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun CustomerTargetCard(
    customer: CustomerRecord,
    currencySymbol: String,
    onClick: () -> Unit,
) {
    val riskColor = when {
        customer.calibratedChurnProb >= 0.60 -> ExecutiveColors.Crimson
        customer.calibratedChurnProb >= 0.35 -> ExecutiveColors.Amber
        else -> ExecutiveColors.Emerald
    }
    val topDriver = customer.topShapDrivers.firstOrNull()

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = customer.id,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${customer.contractType} • ${customer.tenureMonths} mo • ${customer.paymentMethod}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                QuadrantBadge(quadrant = customer.quadrant, compact = true)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                MetricMini("Churn Risk", Formatters.formatPercent(customer.calibratedChurnProb), riskColor)
                MetricMini("12M CLV", Formatters.formatCurrency(customer.predictedClv12m, currencySymbol), MaterialTheme.colorScheme.onSurface)
                MetricMini("Rev at Risk", Formatters.formatCurrency(customer.expectedRevenueAtRisk, currencySymbol), customer.quadrant.accentColor())
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { customer.calibratedChurnProb.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = riskColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            if (topDriver != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Top Driver: ${topDriver.displayName} (${topDriver.valueLabel})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}
