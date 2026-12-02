package com.example.mbaanalysis.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.mbaanalysis.data.export.ExportManager
import com.example.mbaanalysis.data.local.AnalysisRunEntity
import com.example.mbaanalysis.data.local.AnalyticsDao
import com.example.mbaanalysis.data.local.CampaignActionEntity
import com.example.mbaanalysis.data.local.ImportedDatasetEntity
import com.example.mbaanalysis.data.preferences.UserPreferencesRepository
import com.example.mbaanalysis.data.preferences.UserSettings
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.ScoredCohort
import com.example.mbaanalysis.engine.TrainedModelScorer
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.SavedRunSummary
import com.example.mbaanalysis.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnalyticsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AnalyticsDao,
    private val prefs: UserPreferencesRepository,
    private val exportManager: ExportManager,
) {
    private val cohortCache = ConcurrentHashMap<DatasetType, ScoredCohort>()

    private val trainedModel: TrainedModelScorer? by lazy {
        runCatching {
            context.assets.open("telco_trained_model.json").use { stream ->
                TrainedModelScorer.fromJsonStream(stream)
            }
        }.getOrNull()
    }

    val userSettings: Flow<UserSettings> = prefs.settingsFlow

    val savedRuns: Flow<List<SavedRunSummary>> = dao.observeSavedRuns().map { list ->
        list.map { e ->
            SavedRunSummary(
                id = e.id,
                datasetName = e.datasetName,
                accountCount = e.accountCount,
                targetFraction = e.targetFraction,
                discountRate = e.discountRate,
                retentionLift = e.retentionLift,
                netRevenueSaved = e.netRevenueSaved,
                currencySymbol = e.currencySymbol,
                timestampMillis = e.timestampMillis,
            )
        }
    }

    fun observeCampaignStatuses(datasetKey: String): Flow<Map<String, CampaignStatus>> {
        return dao.observeCampaignActions(datasetKey).map { rows ->
            rows.associate { row ->
                row.customerId to (CampaignStatus.entries.firstOrNull { it.name == row.status } ?: CampaignStatus.UNCONTACTED)
            }
        }
    }

    suspend fun getCohort(dataset: DatasetType): ScoredCohort {
        cohortCache[dataset]?.let { return it }
        return withContext(Dispatchers.IO) {
            val loaded = when (dataset) {
                DatasetType.TELCO -> {
                    context.assets.open("telco_customer_churn.csv").use { stream ->
                        ChurnClvEngine.loadTelcoCohort(stream, trainedModel)
                    }
                }
                DatasetType.KKBOX -> {
                    ChurnClvEngine.generateKkboxCohort(count = 2500, seed = 42)
                }
                DatasetType.CUSTOM_CSV -> {
                    val saved = dao.getLatestImportedDataset()
                        ?: throw IllegalStateException("No custom CSV uploaded yet. Tap Import CSV to load your file.")
                    ByteArrayInputStream(saved.csvContent.toByteArray(Charsets.UTF_8)).use { stream ->
                        ChurnClvEngine.loadCustomCsvCohort(saved.name, stream, trainedModel)
                    }
                }
            }
            cohortCache[dataset] = loaded
            loaded
        }
    }

    suspend fun hasImportedCustomCsv(): Boolean = withContext(Dispatchers.IO) {
        cohortCache.containsKey(DatasetType.CUSTOM_CSV) || dao.getLatestImportedDataset() != null
    }

    suspend fun getImportedDatasetName(): String? = withContext(Dispatchers.IO) {
        cohortCache[DatasetType.CUSTOM_CSV]?.datasetLabel ?: dao.getLatestImportedDataset()?.name
    }

    suspend fun importCsvFromUri(uri: Uri): ScoredCohort = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "Imported CSV"
        val csvText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Could not open selected CSV file.")
        val cohort = ByteArrayInputStream(csvText.toByteArray(Charsets.UTF_8)).use { stream ->
            ChurnClvEngine.loadCustomCsvCohort(displayName, stream, trainedModel)
        }
        // Persist in Room if reasonably sized (<= 2.5 MB)
        if (csvText.length <= 2_500_000) {
            dao.saveImportedDataset(
                ImportedDatasetEntity(
                    id = 1,
                    name = displayName,
                    csvContent = csvText,
                    rowCount = cohort.records.size,
                )
            )
        }
        cohortCache[DatasetType.CUSTOM_CSV] = cohort
        cohort
    }

    suspend fun updateCampaignStatus(datasetKey: String, customerId: String, status: CampaignStatus) {
        dao.upsertCampaignAction(
            CampaignActionEntity(
                datasetKey = datasetKey,
                customerId = customerId,
                status = status.name,
            )
        )
    }

    suspend fun clearCampaignStatuses(datasetKey: String) {
        dao.clearCampaignActions(datasetKey)
    }

    suspend fun saveAnalysisRun(snapshot: AnalyticsSnapshot) {
        dao.insertRun(
            AnalysisRunEntity(
                datasetName = snapshot.datasetLabel,
                accountCount = snapshot.totalAccounts,
                targetFraction = snapshot.assumptions.targetFraction,
                discountRate = snapshot.assumptions.retentionDiscountRate,
                retentionLift = snapshot.assumptions.expectedRetentionLift,
                netRevenueSaved = snapshot.currentTargetMetrics.netRevenueSaved,
                currencySymbol = snapshot.assumptions.currencySymbol,
            )
        )
    }

    suspend fun deleteSavedRun(id: Long) {
        dao.deleteRun(id)
    }

    suspend fun exportTargetListCsv(
        customers: List<CustomerRecord>,
        statuses: Map<String, CampaignStatus>,
        currencySymbol: String,
        datasetLabel: String,
    ): Uri = withContext(Dispatchers.IO) {
        exportManager.exportTargetListCsv(customers, statuses, currencySymbol, datasetLabel)
    }

    suspend fun exportExecutivePdf(
        snapshot: AnalyticsSnapshot,
        campaignSummary: CampaignSummary,
    ): Uri = withContext(Dispatchers.IO) {
        exportManager.exportExecutivePdf(snapshot, campaignSummary)
    }

    suspend fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)
    suspend fun setDynamicColor(enabled: Boolean) = prefs.setDynamicColor(enabled)
    suspend fun setOnboardingCompleted(completed: Boolean) = prefs.setOnboardingCompleted(completed)
    suspend fun persistAssumptions(targetFraction: Double, discountRate: Double, retentionLift: Double) =
        prefs.saveAssumptions(targetFraction, discountRate, retentionLift)

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')
    }
}
