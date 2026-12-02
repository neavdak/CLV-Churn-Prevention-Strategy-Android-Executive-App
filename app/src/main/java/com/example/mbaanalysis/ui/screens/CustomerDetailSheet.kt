package com.example.mbaanalysis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import com.example.mbaanalysis.ui.components.CustomerTimelineChart
import com.example.mbaanalysis.ui.components.LocalShapForceList
import com.example.mbaanalysis.ui.components.QuadrantBadge
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailSheet(
    customer: CustomerRecord,
    campaignStatus: CampaignStatus,
    intervention: WhatIfIntervention,
    whatIfResult: WhatIfResult,
    currencySymbol: String,
    onUpdateCampaignStatus: (CampaignStatus) -> Unit,
    onUpdateIntervention: ((WhatIfIntervention) -> WhatIfIntervention) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        CustomerDetailContent(
            customer = customer,
            campaignStatus = campaignStatus,
            intervention = intervention,
            whatIfResult = whatIfResult,
            currencySymbol = currencySymbol,
            onUpdateCampaignStatus = onUpdateCampaignStatus,
            onUpdateIntervention = onUpdateIntervention,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        )
    }
}

/**
 * Reusable Customer 360 + Campaign Tracker + Interactive 30-Day Timeline + What-If Simulator pane.
 * Used inside ModalBottomSheet on phones and directly in the right-hand detail pane on tablets/foldables.
 */
@Composable
fun CustomerDetailContent(
    customer: CustomerRecord,
    campaignStatus: CampaignStatus,
    intervention: WhatIfIntervention,
    whatIfResult: WhatIfResult,
    currencySymbol: String,
    onUpdateCampaignStatus: (CampaignStatus) -> Unit,
    onUpdateIntervention: ((WhatIfIntervention) -> WhatIfIntervention) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = customer.id,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "${customer.demographicTag} • ${customer.internetOrPlanTier} • ${customer.tenureMonths} mo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            QuadrantBadge(quadrant = customer.quadrant, compact = false)
        }

        // Campaign Tracker Status Selector (persisted in Room)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "Retention Campaign Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CampaignStatus.entries.forEach { st ->
                        val active = campaignStatus == st
                        val accent = st.accentColor()
                        FilterChip(
                            selected = active,
                            onClick = { onUpdateCampaignStatus(st) },
                            label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.16f),
                                selectedLabelColor = accent,
                            ),
                        )
                    }
                }
            }
        }

        // Action Note
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = customer.quadrant.accentColor().copy(alpha = 0.09f),
            border = BorderStroke(1.dp, customer.quadrant.accentColor().copy(alpha = 0.25f)),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "Recommended Playbook: ${customer.quadrant.actionHeadline}",
                    style = MaterialTheme.typography.labelMedium,
                    color = customer.quadrant.accentColor(),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = customer.quadrant.strategyNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // RFM & BG/NBD 12M CLV Summary
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "BG/NBD + Gamma-Gamma 12-Month CLV",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    RfmCell("Freq (x)", "${customer.frequency.toInt()} tx")
                    RfmCell("Recency", "${customer.recencyDays.toInt()}d")
                    RfmCell("Pred 12M Tx", Formatters.formatDecimal(customer.predPurchases12m, 1))
                    RfmCell("12M CLV", Formatters.formatCurrency(customer.predictedClv12m, currencySymbol))
                }
            }
        }

        // Interactive 30-Day Customer Risk & Engagement Timeline
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "30-Day Engagement & Churn Risk Timeline",
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                CustomerTimelineChart(
                    engagement30d = customer.dailySequence30d,
                    finalChurnProb = customer.calibratedChurnProb,
                )
            }
        }

        // Local SHAP Drivers
        Column {
            Text(
                text = "Local SHAP Churn Drivers (Log-Odds Impact)",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            LocalShapForceList(drivers = customer.topShapDrivers)
        }

        HorizontalDivider()

        // Interactive What-If Retention Simulator
        Column {
            Text(
                text = "What-If Retention Offer Simulator",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Test intervention levers on this account before dispatching an offer",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            InterventionToggleRow(
                title = "Upgrade to Annual / 1-Year Contract",
                subtitle = "Lock in commitment (-1.18 churn logit, +14% CLV)",
                checked = intervention.upgradeToAnnualContract,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(upgradeToAnnualContract = c) } },
            )
            InterventionToggleRow(
                title = "Enroll in Auto-Pay / Auto-Renew",
                subtitle = "Eliminate electronic/manual payment friction (-0.45 logit)",
                checked = intervention.enableAutoPay,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(enableAutoPay = c) } },
            )
            InterventionToggleRow(
                title = "Bundle Online Security & Tech Support",
                subtitle = "Increase service stickiness & retention",
                checked = intervention.addSecurityAndSupport,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(addSecurityAndSupport = c) } },
            )
            InterventionToggleRow(
                title = "Apply ${Formatters.roundPercentInt(intervention.discountRate)}% Retention Discount",
                subtitle = "Offer cost: ${Formatters.formatCurrency(customer.predictedClv12m * intervention.discountRate, currencySymbol)}",
                checked = intervention.applyRetentionDiscount,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(applyRetentionDiscount = c) } },
            )

            Spacer(modifier = Modifier.height(10.dp))
            val netColor = if (whatIfResult.netValueProtected >= 0) ExecutiveColors.Emerald else ExecutiveColors.Crimson
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(netColor.copy(alpha = 0.12f))
                    .padding(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Simulated Churn Risk",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${Formatters.formatPercent(whatIfResult.baselineChurnProb)} → ${Formatters.formatPercent(whatIfResult.newChurnProb)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "New Quadrant: ${whatIfResult.newQuadrant.shortLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = whatIfResult.newQuadrant.accentColor(),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Net Value Protected",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = Formatters.formatCurrency(whatIfResult.netValueProtected, currencySymbol),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = netColor,
                        )
                        Text(
                            text = "Risk ${Formatters.formatCurrency(whatIfResult.baselineRevenueAtRisk, currencySymbol)} → ${Formatters.formatCurrency(whatIfResult.newRevenueAtRisk, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RfmCell(label: String, value: String) {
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
        )
    }
}

@Composable
private fun InterventionToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
