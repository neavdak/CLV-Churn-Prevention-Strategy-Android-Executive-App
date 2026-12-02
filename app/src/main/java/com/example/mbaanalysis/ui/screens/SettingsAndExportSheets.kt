package com.example.mbaanalysis.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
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
    savedRuns: List<SavedRunSummary>,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
    onDeleteRun: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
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
                text = "Appearance & Saved History",
                style = MaterialTheme.typography.headlineSmall,
            )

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

            // Saved Simulation Runs (Room DB)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Saved Simulation Runs (${savedRuns.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (savedRuns.isEmpty()) {
                    Text(
                        text = "No runs saved yet. Tap \"Save Scenario\" on the Executive Dashboard to persist a snapshot in Room.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
                    savedRuns.forEach { run ->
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
                                        text = "${run.datasetName} (${Formatters.formatCount(run.accountCount)})",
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
                title = "Executive PDF Brief",
                subtitle = "Formatted A4 report with KPIs, 4-quadrant table, campaign tracker & top 15 targets",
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
