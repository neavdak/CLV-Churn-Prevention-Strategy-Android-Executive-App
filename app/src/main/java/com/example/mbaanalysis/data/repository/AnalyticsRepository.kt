package com.example.mbaanalysis.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.mbaanalysis.data.export.ExportManager
import com.example.mbaanalysis.data.local.AnalysisRunEntity
import com.example.mbaanalysis.data.local.AnalyticsDao
import com.example.mbaanalysis.data.local.CampaignActionEntity
import com.example.mbaanalysis.data.local.ImportedDatasetEntity
import com.example.mbaanalysis.data.preferences.CachedExecutiveKpis
import com.example.mbaanalysis.data.preferences.UserPreferencesRepository
import com.example.mbaanalysis.data.preferences.UserSettings
import com.example.mbaanalysis.data.remote.BackendScoringClient
import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.engine.LiteRtChurnScorer
import com.example.mbaanalysis.engine.LiteRtInitReport
import com.example.mbaanalysis.engine.ScoredCohort
import com.example.mbaanalysis.engine.TrainedModelScorer
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CsvColumnMapping
import com.example.mbaanalysis.model.CsvPreviewData
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.SavedRunSummary
import com.example.mbaanalysis.model.ThemeMode
import com.example.mbaanalysis.widget.ExecutiveKpiWidget
import com.example.mbaanalysis.worker.RetentionAlertScheduler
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
    private val backendClient: BackendScoringClient,
) {
    private val cohortCache = ConcurrentHashMap<DatasetType, ScoredCohort>()

    val trainedModel: TrainedModelScorer? by lazy {
        runCatching {
            context.assets.open("telco_trained_model.json").use { stream ->
                TrainedModelScorer.fromJsonStream(stream)
            }
        }.getOrNull()
    }

    private val liteRtScorer by lazy { LiteRtChurnScorer(context) }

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

    suspend fun initializeLiteRt(): LiteRtInitReport {
        val refInput = trainedModel?.mlpFallback?.referenceInput
        return liteRtScorer.initialize(refInput)
    }

    fun releaseLiteRt() {
        liteRtScorer.release()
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

    suspend fun previewCsvFromUri(uri: Uri): CsvPreviewData = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "Imported CSV"
        val csvText = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Could not open selected CSV file.")
        ChurnClvEngine.previewCsv(displayName, csvText)
    }

    suspend fun importCsvWithMapping(
        preview: CsvPreviewData,
        mapping: CsvColumnMapping,
    ): ScoredCohort = withContext(Dispatchers.IO) {
        val cohort = ByteArrayInputStream(preview.rawCsvText.toByteArray(Charsets.UTF_8)).use { stream ->
            ChurnClvEngine.loadCustomCsvCohort(preview.fileName, stream, trainedModel, mapping)
        }
        if (preview.rawCsvText.length <= 2_500_000) {
            dao.saveImportedDataset(
                ImportedDatasetEntity(
                    id = 1,
                    name = preview.fileName,
                    csvContent = preview.rawCsvText,
                    rowCount = cohort.records.size,
                )
            )
        }
        cohortCache[DatasetType.CUSTOM_CSV] = cohort
        cohort
    }

    suspend fun checkBackendHealth(baseUrl: String): Result<String> {
        prefs.setBackendApiUrl(baseUrl)
        return backendClient.checkHealth(baseUrl)
    }

    suspend fun syncCohortWithBackend(
        baseUrl: String,
        cohort: ScoredCohort,
    ): Result<Pair<ScoredCohort, Int>> {
        prefs.setBackendApiUrl(baseUrl)
        val res = backendClient.fetchRemoteScores(baseUrl, cohort.records)
        return res.map { overlay ->
            if (overlay.overrides.isEmpty()) {
                cohort to 0
            } else {
                val updatedRecords = cohort.records.map { c ->
                    val ov = overlay.overrides[c.id]
                    if (ov != null) {
                        val prob = ov.first
                        val clv = ov.second ?: c.predictedClv12m
                        c.copy(
                            rawChurnProb = prob,
                            calibratedChurnProb = prob,
                            predictedClv12m = clv,
                            expectedRevenueAtRisk = prob * clv,
                        )
                    } else c
                }
                val updatedCohort = cohort.copy(
                    records = updatedRecords,
                    modelMetadata = cohort.modelMetadata.copy(
                        sourceLabel = "Synced via ${overlay.modelName} (${overlay.overrides.size} remote scores)",
                    ),
                )
                cohortCache[cohort.dataset] = updatedCohort
                updatedCohort to overlay.overrides.size
            }
        }
    }

    suspend fun syncWidgetAndKpiCache(
        snapshot: AnalyticsSnapshot,
        campaignSummary: CampaignSummary,
        statuses: Map<String, CampaignStatus>,
    ) {
        val sym = snapshot.assumptions.currencySymbol
        val vipSummary = snapshot.quadrantSummaries.firstOrNull { it.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK }
        val topUncontactedVip = snapshot.customers.firstOrNull { c ->
            c.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK &&
                (statuses[c.id] ?: CampaignStatus.UNCONTACTED) == CampaignStatus.UNCONTACTED
        } ?: snapshot.customers.firstOrNull()

        val saveRateLabel = campaignSummary.observedSaveRate?.let { Formatters.formatPercent(it) }
            ?: "Pred ${Formatters.roundPercentInt(snapshot.assumptions.expectedRetentionLift)}%"

        val draft = CachedExecutiveKpis(
            datasetLabel = snapshot.datasetLabel,
            revenueAtRiskFormatted = Formatters.formatCurrency(snapshot.totalPortfolioRevenueAtRisk, sym, compact = true),
            netSavedFormatted = Formatters.formatCurrency(snapshot.currentTargetMetrics.netRevenueSaved, sym, compact = true),
            vipAtRiskCount = vipSummary?.count ?: 0,
            saveRateLabel = saveRateLabel,
            topVipCustomerId = topUncontactedVip?.id.orEmpty(),
            topVipRiskFormatted = topUncontactedVip?.let { Formatters.formatPercent(it.calibratedChurnProb) }.orEmpty(),
            topVipAtRiskFormatted = topUncontactedVip?.let { Formatters.formatCurrency(it.expectedRevenueAtRisk, sym) }.orEmpty(),
        )
        val rev = prefs.saveCachedKpis(draft)
        runCatching { ExecutiveKpiWidget.pushUpdate(context, draft.copy(revision = rev)) }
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
    suspend fun setAlertsEnabled(enabled: Boolean) {
        prefs.setAlertsEnabled(enabled)
        if (enabled) {
            RetentionAlertScheduler.scheduleDailyDigest(context)
        } else {
            RetentionAlertScheduler.cancelDailyDigest(context)
        }
    }

    fun triggerImmediateAlertDigest() {
        RetentionAlertScheduler.triggerImmediateDigest(context)
    }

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
