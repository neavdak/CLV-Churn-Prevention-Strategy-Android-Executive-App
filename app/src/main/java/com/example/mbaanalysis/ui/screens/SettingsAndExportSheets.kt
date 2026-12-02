package com.example.mbaanalysis.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.ApiSyncStatus
import com.example.mbaanalysis.model.LiteRtRuntimeStatus
import com.example.mbaanalysis.model.SavedRunSummary
import com.example.mbaanalysis.model.ThemeMode
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAndHistorySheet(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    alertsEnabled: Boolean,
    apiSyncStatus: ApiSyncStatus,
    liteRtStatus: LiteRtRuntimeStatus,
    savedRuns: List<SavedRunSummary>,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetAlertsEnabled: (Boolean) -> Unit,
    onSendTestAlert: () -> Unit,
    onTestBackendConnection: (String) -> Unit,
    onSyncBackendScores: (String) -> Unit,
    onReplayOnboarding: () -> Unit,
    onDeleteRun: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var apiUrlInput by rememberSaveable(apiSyncStatus.endpointUrl) { mutableStateOf(apiSyncStatus.endpointUrl) }
    var compareIdxA by rememberSaveable { mutableIntStateOf(0) }
    var compareIdxB by rememberSaveable { mutableIntStateOf(1) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Settings, Runs & Integrations",
                style = MaterialTheme.typography.headlineSmall,
            )

            // On-Device LiteRT Neural Runtime Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (liteRtStatus.isReady) ExecutiveColors.Emerald else ExecutiveColors.IndigoBright,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "On-Device LiteRT MLP Engine",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val latencyText = liteRtStatus.avgLatencyMs?.let { " • ${Formatters.formatDecimal(it, 2)} ms/infer" }.orEmpty()
                        Text(
                            text = "${liteRtStatus.acceleratorLabel}$latencyText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Theme Mode
            Column {
                Text("Theme Mode", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                }
            }

            // Dynamic Color (Material You)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Material You Dynamic Color", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Adapt app palette to your Android wallpaper",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = dynamicColor, onCheckedChange = onSetDynamicColor)
                }
            }

            HorizontalDivider()

            // Smart Retention Follow-Up Notifications (WorkManager)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart Retention Alerts (WorkManager)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Daily VIP At-Risk digest + Glance Home Widget sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = alertsEnabled, onCheckedChange = onSetAlertsEnabled)
                }
                OutlinedButton(
                    onClick = onSendTestAlert,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send Test Retention Digest Now")
                }
            }

            HorizontalDivider()

            // Live FastAPI / DGX Inference Backend Connector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("FastAPI / DGX Live ML Bridge", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = apiSyncStatus.statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (apiSyncStatus.isConnected) ExecutiveColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = apiUrlInput,
                    onValueChange = { apiUrlInput = it },
                    label = { Text("Inference Endpoint URL") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onTestBackendConnection(apiUrlInput) },
                        enabled = !apiSyncStatus.isChecking,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Test /health")
                    }
                    Button(
                        onClick = { onSyncBackendScores(apiUrlInput) },
                        enabled = !apiSyncStatus.isChecking,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Sync /score")
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onReplayOnboarding()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Replay Onboarding Walkthrough")
            }

            HorizontalDivider()

            // Side-by-Side Scenario Comparison (Saved Runs Diff)
            if (savedRuns.size >= 2) {
                val safeA = compareIdxA.coerceIn(0, savedRuns.lastIndex)
                val safeB = compareIdxB.coerceIn(0, savedRuns.lastIndex).let {
                    if (it == safeA) (safeA + 1) % savedRuns.size else it
                }
                val runA = savedRuns[safeA]
                val runB = savedRuns[safeB]
                val deltaNet = runA.netRevenueSaved - runB.netRevenueSaved

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, ExecutiveColors.IndigoBright.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = ExecutiveColors.IndigoBright, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Side-by-Side Scenario Comparison", style = MaterialTheme.typography.titleMedium)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Run A:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
                            savedRuns.forEachIndexed { idx, _ ->
                                FilterChip(
                                    selected = idx == safeA,
                                    onClick = { compareIdxA = idx },
                                    label = { Text("#${idx + 1}", style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Run B:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
                            savedRuns.forEachIndexed { idx, _ ->
                                FilterChip(
                                    selected = idx == safeB,
                                    onClick = { compareIdxB = idx },
                                    label = { Text("#${idx + 1}", style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }

                        CompareMetricRow("Target Depth", "${Formatters.roundPercentInt(runA.targetFraction)}%", "${Formatters.roundPercentInt(runB.targetFraction)}%")
                        CompareMetricRow("Offer Discount", "${Formatters.roundPercentInt(runA.discountRate)}%", "${Formatters.roundPercentInt(runB.discountRate)}%")
                        CompareMetricRow("Expected Lift", "${Formatters.roundPercentInt(runA.retentionLift)}%", "${Formatters.roundPercentInt(runB.retentionLift)}%")
                        CompareMetricRow(
                            "Net Saved",
                            Formatters.formatCurrency(runA.netRevenueSaved, runA.currencySymbol, true),
                            Formatters.formatCurrency(runB.netRevenueSaved, runB.currencySymbol, true),
                        )

                        val deltaColor = if (deltaNet >= 0) ExecutiveColors.Emerald else ExecutiveColors.Crimson
                        val winnerText = if (deltaNet >= 0) {
                            "Run #${safeA + 1} outperforms by +${Formatters.formatCurrency(deltaNet, runA.currencySymbol, true)}"
                        } else {
                            "Run #${safeB + 1} outperforms by +${Formatters.formatCurrency(-deltaNet, runB.currencySymbol, true)}"
                        }
                        Text(
                            text = winnerText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = deltaColor,
                        )
                    }
                }
            }

            // Saved Simulation Runs (Room DB)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Saved Simulation Runs (${savedRuns.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (savedRuns.isEmpty()) {
                    Text(
                        text = "No runs saved yet. Tap \"Save Scenario\" on the Executive Dashboard to persist a snapshot in Room and unlock Side-by-Side Comparison.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
                    savedRuns.forEachIndexed { idx, run ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${idx + 1} • ${run.datasetName} (${Formatters.formatCount(run.accountCount)})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Top ${Formatters.roundPercentInt(run.targetFraction)}% • Disc ${Formatters.roundPercentInt(run.discountRate)}% • Lift ${Formatters.roundPercentInt(run.retentionLift)}% • ${fmt.format(Date(run.timestampMillis))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "Net Saved: ${Formatters.formatCurrency(run.netRevenueSaved, run.currencySymbol)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ExecutiveColors.Emerald,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                IconButton(onClick = { onDeleteRun(run.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete run",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareMetricRow(label: String, valA: String, valB: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.2f))
        Text(valA, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(valB, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportOptionsSheet(
    targetCount: Int,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onShareTextBrief: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Export & Share Strategy",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "Send executive deliverables to leadership or CRM retention teams",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))

            ExportOptionRow(
                icon = Icons.Rounded.PictureAsPdf,
                accent = ExecutiveColors.Crimson,
                title = "Visual 2-Page PDF Board Report",
                subtitle = "A4 deck-ready report with embedded Prioritization Matrix, SHAP bars, ROI curve & top 15 targets",
                onClick = {
                    onDismiss()
                    onExportPdf()
                },
            )
            ExportOptionRow(
                icon = Icons.Rounded.TableChart,
                accent = ExecutiveColors.Emerald,
                title = "Priority Target List (CSV)",
                subtitle = "Export ${Formatters.formatCount(targetCount)} accounts with CLV, churn risk, quadrant, status & top driver",
                onClick = {
                    onDismiss()
                    onExportCsv()
                },
            )
            ExportOptionRow(
                icon = Icons.Rounded.Description,
                accent = ExecutiveColors.IndigoBright,
                title = "Plain Text Executive Summary",
                subtitle = "Quick copy/share brief for Slack, WhatsApp, or Email",
                onClick = {
                    onDismiss()
                    onShareTextBrief()
                },
            )
        }
    }
}

@Composable
private fun ExportOptionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(44.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.padding(10.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
