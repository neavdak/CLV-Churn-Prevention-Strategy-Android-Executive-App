package com.example.mbaanalysis.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.ContractCounterfactual
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.OutreachChannel
import com.example.mbaanalysis.model.OutreachDraft
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import com.example.mbaanalysis.ui.components.CustomerTimelineChart
import com.example.mbaanalysis.ui.components.LocalShapForceList
import com.example.mbaanalysis.ui.components.QuadrantBadge
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailSheet(
    customer: CustomerRecord,
    campaignStatus: CampaignStatus,
    intervention: WhatIfIntervention,
    whatIfResult: WhatIfResult,
    currencySymbol: String,
    outreachDraft: OutreachDraft? = null,
    isDraftingOutreach: Boolean = false,
    onSelectOutreachChannel: (OutreachChannel) -> Unit = {},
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
            outreachDraft = outreachDraft,
            isDraftingOutreach = isDraftingOutreach,
            onSelectOutreachChannel = onSelectOutreachChannel,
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
 * Reusable Customer 360 + Campaign Tracker + Interactive 30-Day Timeline +
 * Live Counterfactual SHAP Simulator + One-Tap Retention Outreach Drafter.
 */
@Composable
fun CustomerDetailContent(
    customer: CustomerRecord,
    campaignStatus: CampaignStatus,
    intervention: WhatIfIntervention,
    whatIfResult: WhatIfResult,
    currencySymbol: String,
    outreachDraft: OutreachDraft? = null,
    isDraftingOutreach: Boolean = false,
    onSelectOutreachChannel: (OutreachChannel) -> Unit = {},
    onUpdateCampaignStatus: (CampaignStatus) -> Unit,
    onUpdateIntervention: ((WhatIfIntervention) -> WhatIfIntervention) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activeCounterfactual = intervention.contractOverride != ContractCounterfactual.KEEP_CURRENT ||
        intervention.upgradeToAnnualContract ||
        intervention.enableAutoPay ||
        intervention.addOnlineSecurity ||
        intervention.addTechSupport ||
        intervention.addSecurityAndSupport ||
        intervention.applyRetentionDiscount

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

        // Local SHAP Drivers (Live Counterfactual-Aware!)
        Column {
            Text(
                text = if (activeCounterfactual && whatIfResult.simulatedShapDrivers.isNotEmpty()) {
                    "Live Counterfactual SHAP Drivers (Recalculated)"
                } else {
                    "Local SHAP Churn Drivers (Log-Odds Impact)"
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (activeCounterfactual) ExecutiveColors.Teal else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(8.dp))
            val displayDrivers = if (activeCounterfactual && whatIfResult.simulatedShapDrivers.isNotEmpty()) {
                whatIfResult.simulatedShapDrivers
            } else {
                customer.topShapDrivers
            }
            LocalShapForceList(drivers = displayDrivers)
        }

        HorizontalDivider()

        // Interactive Counterfactual Retention Simulator
        Column {
            Text(
                text = "Counterfactual Simulator — What Saves This Account?",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Re-scores this customer live with trained weights and recalculates SHAP drivers above",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(10.dp))

            // Contract Upgrade Selector Chips
            Text("Contract Term Override", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ContractCounterfactual.entries.forEach { option ->
                    FilterChip(
                        selected = intervention.contractOverride == option,
                        onClick = {
                            onUpdateIntervention {
                                it.copy(
                                    contractOverride = option,
                                    upgradeToAnnualContract = option == ContractCounterfactual.ONE_YEAR,
                                )
                            }
                        },
                        label = { Text(option.label, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            InterventionToggleRow(
                title = "Enroll in Auto-Pay / Bank Transfer",
                subtitle = "Eliminate electronic/manual billing friction",
                checked = intervention.enableAutoPay,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(enableAutoPay = c) } },
            )
            InterventionToggleRow(
                title = "Add Online Security Bundle",
                subtitle = if (customer.hasOnlineSecurity) "Already active on account" else "Reduces Fiber churn exposure",
                checked = intervention.addOnlineSecurity || intervention.addSecurityAndSupport,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(addOnlineSecurity = c, addSecurityAndSupport = false) } },
            )
            InterventionToggleRow(
                title = "Add Priority Tech Support",
                subtitle = if (customer.hasTechSupport) "Already active on account" else "Boosts retention & service stickiness",
                checked = intervention.addTechSupport || intervention.addSecurityAndSupport,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(addTechSupport = c, addSecurityAndSupport = false) } },
            )
            InterventionToggleRow(
                title = "Apply ${Formatters.roundPercentInt(intervention.discountRate)}% Loyalty Bill Credit",
                subtitle = "Offer cost: ${Formatters.formatCurrency(customer.predictedClv12m * intervention.discountRate, currencySymbol)}",
                checked = intervention.applyRetentionDiscount,
                onCheckedChange = { c -> onUpdateIntervention { it.copy(applyRetentionDiscount = c) } },
            )

            if (intervention.applyRetentionDiscount) {
                Slider(
                    value = (intervention.discountRate * 100.0).toFloat(),
                    onValueChange = { v ->
                        val snapped = ((v / 5f).roundToInt() * 5).coerceIn(5, 30) / 100.0
                        onUpdateIntervention { it.copy(discountRate = snapped) }
                    },
                    valueRange = 5f..30f,
                )
            }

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

        HorizontalDivider()

        // One-Tap Personalized Retention Outreach Drafter (SHAP + Gemini Nano / Offline)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ExecutiveColors.IndigoBright,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retention Outreach Drafter",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    if (outreachDraft != null) {
                        Text(
                            text = if (outreachDraft.poweredByNano) "Gemini Nano" else "SHAP Template",
                            style = MaterialTheme.typography.labelSmall,
                            color = ExecutiveColors.IndigoBright,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutreachChannel.entries.forEach { ch ->
                        FilterChip(
                            selected = outreachDraft?.channel == ch,
                            onClick = { onSelectOutreachChannel(ch) },
                            label = { Text(ch.label, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                if (isDraftingOutreach) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Drafting personalized retention script…", style = MaterialTheme.typography.labelSmall)
                    }
                } else if (outreachDraft != null) {
                    Text(
                        text = outreachDraft.subject,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = outreachDraft.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(
                                    ClipData.newPlainText(outreachDraft.subject, "${outreachDraft.subject}\n\n${outreachDraft.body}")
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy")
                        }
                        OutlinedButton(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, outreachDraft.subject)
                                    putExtra(Intent.EXTRA_TEXT, outreachDraft.body)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Send Retention Offer"))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                } else {
                    Text(
                        text = "Tap Email, SMS, or Call Script to generate a tailored outreach draft referencing this account's top SHAP risk triggers.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
