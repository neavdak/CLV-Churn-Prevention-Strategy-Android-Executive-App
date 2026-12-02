package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.OutreachChannel
import com.example.mbaanalysis.model.TargetSortOption
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.ui.MainUiState
import com.example.mbaanalysis.ui.components.QuadrantBadge
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor

@Composable
fun TargetsScreen(
    state: MainUiState,
    contentPadding: PaddingValues,
    useTwoPane: Boolean = false,
    onSearchQueryChange: (String) -> Unit,
    onSelectQuadrant: (ChurnQuadrant?) -> Unit,
    onSelectContract: (String?) -> Unit,
    onSelectCampaignStatusFilter: (CampaignStatus?) -> Unit,
    onToggleTopSlice: () -> Unit,
    onSelectSort: (TargetSortOption) -> Unit,
    onSelectCustomer: (CustomerRecord) -> Unit,
    onUpdateCampaignStatus: (String, CampaignStatus) -> Unit,
    onClearCampaignTracker: () -> Unit,
    onUpdateWhatIf: ((WhatIfIntervention) -> WhatIfIntervention) -> Unit,
    onSelectOutreachChannel: (OutreachChannel) -> Unit = {},
    onExportTargetsCsv: () -> Unit,
) {
    val snap = state.snapshot ?: return
    val sym = snap.assumptions.currencySymbol

    if (useTwoPane) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(contentPadding)
                .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
        ) {
            TargetsListColumn(
                state = state,
                currencySymbol = sym,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                onSearchQueryChange = onSearchQueryChange,
                onSelectQuadrant = onSelectQuadrant,
                onSelectContract = onSelectContract,
                onSelectCampaignStatusFilter = onSelectCampaignStatusFilter,
                onToggleTopSlice = onToggleTopSlice,
                onSelectSort = onSelectSort,
                onSelectCustomer = onSelectCustomer,
                onClearCampaignTracker = onClearCampaignTracker,
                onExportTargetsCsv = onExportTargetsCsv,
                modifier = Modifier
                    .weight(0.46f)
                    .fillMaxHeight(),
            )
            VerticalDivider()
            Box(
                modifier = Modifier
                    .weight(0.54f)
                    .fillMaxHeight()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                val inspected = state.inspectedCustomer
                val whatIf = state.whatIfResult
                if (inspected != null && whatIf != null) {
                    CustomerDetailContent(
                        customer = inspected,
                        campaignStatus = state.campaignStatuses[inspected.id] ?: CampaignStatus.UNCONTACTED,
                        intervention = state.whatIfIntervention,
                        whatIfResult = whatIf,
                        currencySymbol = sym,
                        outreachDraft = state.outreachDraft,
                        isDraftingOutreach = state.isDraftingOutreach,
                        onSelectOutreachChannel = onSelectOutreachChannel,
                        onUpdateCampaignStatus = { st -> onUpdateCampaignStatus(inspected.id, st) },
                        onUpdateIntervention = onUpdateWhatIf,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    )
                } else {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            Icons.Rounded.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Select a Priority Account",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Inspect 30-day risk timeline, SHAP drivers, campaign status, and What-If offers side-by-side.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else {
        TargetsListColumn(
            state = state,
            currencySymbol = sym,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 10.dp,
                bottom = contentPadding.calculateBottomPadding() + 20.dp,
            ),
            onSearchQueryChange = onSearchQueryChange,
            onSelectQuadrant = onSelectQuadrant,
            onSelectContract = onSelectContract,
            onSelectCampaignStatusFilter = onSelectCampaignStatusFilter,
            onToggleTopSlice = onToggleTopSlice,
            onSelectSort = onSelectSort,
            onSelectCustomer = onSelectCustomer,
            onClearCampaignTracker = onClearCampaignTracker,
            onExportTargetsCsv = onExportTargetsCsv,
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(contentPadding),
        )
    }
}

@Composable
private fun TargetsListColumn(
    state: MainUiState,
    currencySymbol: String,
    contentPadding: PaddingValues,
    onSearchQueryChange: (String) -> Unit,
    onSelectQuadrant: (ChurnQuadrant?) -> Unit,
    onSelectContract: (String?) -> Unit,
    onSelectCampaignStatusFilter: (CampaignStatus?) -> Unit,
    onToggleTopSlice: () -> Unit,
    onSelectSort: (TargetSortOption) -> Unit,
    onSelectCustomer: (CustomerRecord) -> Unit,
    onClearCampaignTracker: () -> Unit,
    onExportTargetsCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snap = state.snapshot ?: return
    val displayed = state.filteredTargets

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Campaign Tracker Summary Card
        item {
            CampaignTrackerCard(
                summary = state.campaignSummary,
                currencySymbol = currencySymbol,
                onClear = onClearCampaignTracker,
            )
        }

        // Search Bar + Export CSV Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.weight(1f),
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
                    placeholder = { Text("Search ID, contract, payment…") },
                )
                Surface(
                    onClick = onExportTargetsCsv,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "Export Filtered CSV",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }

        // Quadrant & Top Slice Chips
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

        // Contract & Campaign Status Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Month-to-month" to "Month", "One year" to "One", "Two year" to "Two", "Annual" to "Annual").forEach { (label, key) ->
                    FilterChip(
                        selected = state.filterContract == key,
                        onClick = { onSelectContract(key) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
                CampaignStatus.entries.filter { it != CampaignStatus.UNCONTACTED }.forEach { st ->
                    val accent = st.accentColor()
                    FilterChip(
                        selected = state.filterCampaignStatus == st,
                        onClick = { onSelectCampaignStatusFilter(st) },
                        label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.16f),
                            selectedLabelColor = accent,
                        ),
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
                    text = "${Formatters.formatCount(displayed.size)} accounts",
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
            val status = state.campaignStatuses[customer.id] ?: CampaignStatus.UNCONTACTED
            val isSelected = state.inspectedCustomer?.id == customer.id
            CustomerTargetCard(
                customer = customer,
                campaignStatus = status,
                isSelected = isSelected,
                currencySymbol = currencySymbol,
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
private fun CampaignTrackerCard(
    summary: CampaignSummary,
    currencySymbol: String,
    onClear: () -> Unit,
) {
    val obsRate = summary.observedSaveRate
    val beatingLift = obsRate != null && obsRate >= summary.predictedLift
    val badgeColor = when {
        obsRate == null -> MaterialTheme.colorScheme.primary
        beatingLift -> ExecutiveColors.Emerald
        else -> ExecutiveColors.Amber
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Campaign,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Live Campaign Tracker",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (summary.totalTracked > 0) {
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Rounded.RestartAlt,
                            contentDescription = "Reset Campaign Tracker",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TrackerPill("Contacted", "${summary.contactedCount}", ExecutiveColors.IndigoBright)
                TrackerPill("Retained", "${summary.retainedCount}", ExecutiveColors.Emerald)
                TrackerPill("Lost", "${summary.lostCount}", ExecutiveColors.Crimson)
                TrackerPill(
                    "Observed Lift",
                    obsRate?.let { Formatters.formatPercent(it, 0) } ?: "—",
                    badgeColor,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (summary.totalTracked == 0) {
                    "Tap any customer to mark Contacted / Retained / Lost and measure real save rate vs. ${Formatters.roundPercentInt(summary.predictedLift)}% predicted lift."
                } else {
                    "Realized CLV Retained: ${Formatters.formatCurrency(summary.realizedSavedRevenue, currencySymbol, compact = true)} • Target Lift: ${Formatters.roundPercentInt(summary.predictedLift)}%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TrackerPill(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CustomerTargetCard(
    customer: CustomerRecord,
    campaignStatus: CampaignStatus,
    isSelected: Boolean,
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
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = customer.id,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (campaignStatus != CampaignStatus.UNCONTACTED) {
                            val stColor = campaignStatus.accentColor()
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = stColor.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = campaignStatus.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = stColor,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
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
private fun MetricMini(label: String, value: String, color: Color) {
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
