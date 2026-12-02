package com.example.mbaanalysis.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.CsvColumnMapping
import com.example.mbaanalysis.model.CsvPreviewData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvColumnMapperSheet(
    preview: CsvPreviewData,
    onConfirmImport: (CsvColumnMapping) -> Unit,
    onDismiss: () -> Unit,
) {
    var mapping by remember(preview) { mutableStateOf(preview.autoMapping) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Interactive CSV Column Mapper",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = "${preview.fileName} • ${Formatters.formatCount(preview.totalRowEstimate)} rows • ${preview.headers.size} columns detected",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )

            // Sample Preview Table
            if (preview.sampleRows.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(10.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = preview.headers.take(6).joinToString("  |  "),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        preview.sampleRows.forEach { row ->
                            Text(
                                text = row.take(6).joinToString("  |  "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            HorizontalDivider()

            ColumnMapperSelector(
                fieldLabel = "Customer ID",
                selected = mapping.idColumn,
                headers = preview.headers,
                allowNone = false,
                onSelect = { mapping = mapping.copy(idColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Tenure (Months)",
                selected = mapping.tenureColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(tenureColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Monthly Spend / MRR",
                selected = mapping.monthlySpendColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(monthlySpendColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Contract / Plan Cycle",
                selected = mapping.contractColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(contractColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Payment Method",
                selected = mapping.paymentColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(paymentColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Actual Churn Label (Optional)",
                selected = mapping.churnColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(churnColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Precomputed Churn Prob (DGX CSV)",
                selected = mapping.precomputedProbColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(precomputedProbColumn = it) },
            )
            ColumnMapperSelector(
                fieldLabel = "Precomputed 12M CLV (DGX CSV)",
                selected = mapping.precomputedClvColumn,
                headers = preview.headers,
                allowNone = true,
                onSelect = { mapping = mapping.copy(precomputedClvColumn = it) },
            )

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirmImport(mapping) },
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Score Dataset")
                }
            }
        }
    }
}

@Composable
private fun ColumnMapperSelector(
    fieldLabel: String,
    selected: String?,
    headers: List<String>,
    allowNone: Boolean,
    onSelect: (String?) -> Unit,
) {
    Column {
        Text(
            text = "$fieldLabel → ${selected ?: "Auto / Default"}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (allowNone) {
                FilterChip(
                    selected = selected == null,
                    onClick = { onSelect(null) },
                    label = { Text("None / Default", style = MaterialTheme.typography.labelSmall) },
                )
            }
            headers.forEach { header ->
                FilterChip(
                    selected = selected == header,
                    onClick = { onSelect(header) },
                    label = { Text(header, style = MaterialTheme.typography.labelSmall) },
                )
            }
        }
    }
}
