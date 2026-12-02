package com.example.mbaanalysis.model

enum class DatasetType(
    val displayName: String,
    val shortLabel: String,
    val subtitle: String,
    val defaultCurrency: String,
) {
    TELCO(
        displayName = "IBM Telco Churn",
        shortLabel = "Telco (7,043)",
        subtitle = "7,043 Real Accounts • LiteRT MLP + Trained L2 Ensemble",
        defaultCurrency = "$",
    ),
    KKBOX(
        displayName = "KKBox Behavioral Logs",
        shortLabel = "KKBox (2,500)",
        subtitle = "2,500 Synthetic Accounts • 30-Day Listening Sequences",
        defaultCurrency = "₹",
    ),
    CUSTOM_CSV(
        displayName = "Imported CSV Dataset",
        shortLabel = "My CSV",
        subtitle = "User-Uploaded CSV • On-Device Scored",
        defaultCurrency = "$",
    ),
}

enum class ChurnQuadrant(
    val label: String,
    val shortLabel: String,
    val actionHeadline: String,
    val strategyNote: String,
) {
    HIGH_CLV_HIGH_RISK(
        label = "High CLV / High Churn Risk",
        shortLabel = "VIP At-Risk",
        actionHeadline = "Immediate Retention Offer",
        strategyNote = "Priority 1: High 12M CLV with elevated churn probability. Deploy targeted discount + contract upgrade.",
    ),
    HIGH_CLV_LOW_RISK(
        label = "High CLV / Low Churn Risk",
        shortLabel = "Core Loyal",
        actionHeadline = "Loyalty & Cross-Sell",
        strategyNote = "Protect margin: Avoid unnecessary discounts. Focus on VIP perks and add-on upsells.",
    ),
    LOW_CLV_HIGH_RISK(
        label = "Low CLV / High Churn Risk",
        shortLabel = "Low-Value Risk",
        actionHeadline = "Automated Digital Nudge",
        strategyNote = "Cost-capped outreach: Manual discounts often yield negative ROI. Use low-cost in-app nudges.",
    ),
    LOW_CLV_LOW_RISK(
        label = "Low CLV / Low Churn Risk",
        shortLabel = "Stable Base",
        actionHeadline = "Standard Monitoring",
        strategyNote = "Low urgency: Maintain baseline experience and monitor for behavioral drop-offs.",
    ),
}

enum class TargetSortOption(val label: String) {
    REVENUE_AT_RISK("Revenue at Risk"),
    CHURN_PROB("Churn Risk %"),
    CLV_12M("12M CLV"),
}

enum class CampaignStatus(val label: String) {
    UNCONTACTED("Uncontacted"),
    CONTACTED("Contacted"),
    RETAINED("Retained"),
    LOST("Lost"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class TargetSegmentScope(val label: String) {
    ALL_CUSTOMERS("All Accounts"),
    VIP_AT_RISK_ONLY("VIP At-Risk Only"),
    HIGH_RISK_ONLY("All High-Risk"),
}

enum class ContractCounterfactual(val label: String, val contractValue: String?) {
    KEEP_CURRENT("Keep Current", null),
    ONE_YEAR("1-Year Plan", "One year"),
    TWO_YEAR("2-Year Plan", "Two year"),
}

enum class OutreachChannel(val label: String) {
    EMAIL("Email"),
    SMS("SMS"),
    CALL_SCRIPT("Call Script"),
}

data class BusinessAssumptions(
    val targetFraction: Double = 0.10,
    val retentionDiscountRate: Double = 0.15,
    val expectedRetentionLift: Double = 0.40,
    val currencySymbol: String = "$",
    val currencyMultiplier: Double = 1.0,
    val targetSegmentScope: TargetSegmentScope = TargetSegmentScope.ALL_CUSTOMERS,
)

data class ModelMetadata(
    val modelVersion: String,
    val trainedOnRows: Int,
    val validatedOnRows: Int,
    val holdoutHybridRocAuc: Double,
    val holdoutBaselineRocAuc: Double,
    val isTrainedWeights: Boolean,
    val sourceLabel: String,
    val mlpHoldoutRocAuc: Double = 0.0,
)

data class LiteRtRuntimeStatus(
    val isReady: Boolean = false,
    val isInitializing: Boolean = false,
    val acceleratorLabel: String = "Initializing…",
    val avgLatencyMs: Double? = null,
    val verifiedSampleProb: Double? = null,
    val errorNote: String? = null,
)

data class CampaignSummary(
    val contactedCount: Int = 0,
    val retainedCount: Int = 0,
    val lostCount: Int = 0,
    val observedSaveRate: Double? = null,
    val predictedLift: Double = 0.40,
    val realizedSavedRevenue: Double = 0.0,
) {
    val totalTracked: Int get() = contactedCount + retainedCount + lostCount
    val resolvedCount: Int get() = retainedCount + lostCount
}

data class SavedRunSummary(
    val id: Long,
    val datasetName: String,
    val accountCount: Int,
    val targetFraction: Double,
    val discountRate: Double,
    val retentionLift: Double,
    val netRevenueSaved: Double,
    val currencySymbol: String,
    val timestampMillis: Long,
)

data class ShapFeatureImpact(
    val feature: String,
    val displayName: String,
    val impact: Double,
    val valueLabel: String,
)

data class GlobalShapDriver(
    val feature: String,
    val displayName: String,
    val meanAbsShap: Double,
    val meanSignedShap: Double,
)

data class CustomerRecord(
    val id: String,
    val dataset: DatasetType,
    val tenureMonths: Int,
    val monthlySpend: Double,
    val totalSpend: Double,
    val contractType: String,
    val paymentMethod: String,
    val internetOrPlanTier: String,
    val activeServicesCount: Int,
    val hasOnlineSecurity: Boolean,
    val hasTechSupport: Boolean,
    val autoRenewOrPaperless: Boolean,
    val demographicTag: String,
    val actualChurned: Boolean,
    // RFM + BG/NBD + Gamma-Gamma CLV
    val frequency: Double,
    val recencyDays: Double,
    val tDays: Double,
    val monetaryValue: Double,
    val predPurchases12m: Double,
    val predictedClv12m: Double,
    // Hybrid Sequence + Tabular Churn Scoring
    val rawChurnProb: Double,
    val calibratedChurnProb: Double,
    val expectedRevenueAtRisk: Double,
    val quadrant: ChurnQuadrant,
    // Explainability
    val topShapDrivers: List<ShapFeatureImpact>,
    val dailySequence30d: List<Float>,
)

data class RoiDepthPoint(
    val targetPct: Double,
    val accounts: Int,
    val totalClv12m: Double,
    val expectedRevenueAtRisk: Double,
    val discountCost: Double,
    val grossRevenueSaved: Double,
    val netRevenueSaved: Double,
) {
    val roiPercent: Double
        get() = if (discountCost > 0.0) (netRevenueSaved / discountCost) * 100.0 else 0.0
}

data class QuadrantSummary(
    val quadrant: ChurnQuadrant,
    val count: Int,
    val totalClv12m: Double,
    val revenueAtRisk: Double,
    val avgChurnProb: Double,
)

data class ModelAblationMetrics(
    val modelName: String,
    val architectureSummary: String,
    val rocAuc: Double,
    val prAuc: Double,
    val precisionAtTop10: Double,
    val f1AtHalf: Double,
    val logLoss: Double,
    val brierScore: Double,
    val rocPoints: List<Pair<Float, Float>>,
    val prPoints: List<Pair<Float, Float>>,
)

data class GainLiftPoint(
    val populationPct: Float,
    val capturedChurnPct: Float,
    val lift: Float,
)

data class CalibrationBin(
    val meanPredictedProb: Float,
    val actualChurnRate: Float,
    val count: Int,
)

data class SurvivalPoint(
    val tenureMonth: Int,
    val survivalRate: Float,
)

data class SurvivalCurveSeries(
    val label: String,
    val accountCount: Int,
    val points: List<SurvivalPoint>,
)

data class TemporalHeatmapData(
    val channels: List<String>,
    val dayLabels: List<String>,
    val matrix: List<List<Float>>,
)

data class WhatIfIntervention(
    val contractOverride: ContractCounterfactual = ContractCounterfactual.KEEP_CURRENT,
    val upgradeToAnnualContract: Boolean = false,
    val enableAutoPay: Boolean = false,
    val addSecurityAndSupport: Boolean = false,
    val addOnlineSecurity: Boolean = false,
    val addTechSupport: Boolean = false,
    val applyRetentionDiscount: Boolean = false,
    val discountRate: Double = 0.15,
)

data class WhatIfResult(
    val baselineChurnProb: Double,
    val newChurnProb: Double,
    val baselineRevenueAtRisk: Double,
    val newRevenueAtRisk: Double,
    val newClv12m: Double = 0.0,
    val offerDiscountCost: Double,
    val netValueProtected: Double,
    val newQuadrant: ChurnQuadrant,
    val simulatedShapDrivers: List<ShapFeatureImpact> = emptyList(),
)

data class CustomScenarioInput(
    val tenureMonths: Int = 6,
    val monthlySpend: Double = 85.0,
    val contractType: String = "Month-to-month",
    val paymentMethod: String = "Electronic check",
    val fiberOrPremiumTier: Boolean = true,
    val hasOnlineSecurity: Boolean = false,
    val hasTechSupport: Boolean = false,
    val activeServicesCount: Int = 3,
    val recentActivityDropPct: Int = 35,
)

data class CsvColumnMapping(
    val idColumn: String? = null,
    val tenureColumn: String? = null,
    val monthlySpendColumn: String? = null,
    val contractColumn: String? = null,
    val paymentColumn: String? = null,
    val churnColumn: String? = null,
    val precomputedProbColumn: String? = null,
    val precomputedClvColumn: String? = null,
)

data class CsvPreviewData(
    val fileName: String,
    val rawCsvText: String,
    val headers: List<String>,
    val sampleRows: List<List<String>>,
    val totalRowEstimate: Int,
    val autoMapping: CsvColumnMapping,
)

data class CopilotMessage(
    val isUser: Boolean,
    val text: String,
    val engineTag: String = "",
)

data class OutreachDraft(
    val channel: OutreachChannel,
    val subject: String,
    val body: String,
    val poweredByNano: Boolean = false,
)

data class ApiSyncStatus(
    val endpointUrl: String = "http://10.0.2.2:8000",
    val isConnected: Boolean = false,
    val isChecking: Boolean = false,
    val statusMessage: String = "Offline (On-Device Scoring Active)",
    val lastSyncedCount: Int = 0,
)

data class AnalyticsSnapshot(
    val dataset: DatasetType,
    val datasetLabel: String,
    val modelMetadata: ModelMetadata,
    val assumptions: BusinessAssumptions,
    val customers: List<CustomerRecord>,
    val matrixSample: List<CustomerRecord>,
    val clvMedianCutoff: Double,
    val churnProbMedianCutoff: Double,
    val totalAccounts: Int,
    val actualChurnRate: Double,
    val totalPortfolioClv12m: Double,
    val totalPortfolioRevenueAtRisk: Double,
    val currentTargetMetrics: RoiDepthPoint,
    val baselineTargetMetrics: RoiDepthPoint,
    val optimalTargetPoint: RoiDepthPoint,
    val roiCurve: List<RoiDepthPoint>,
    val quadrantSummaries: List<QuadrantSummary>,
    val globalShapDrivers: List<GlobalShapDriver>,
    val temporalHeatmap: TemporalHeatmapData,
    val ablationBaseline: ModelAblationMetrics,
    val ablationHybrid: ModelAblationMetrics,
    val gainLiftCurve: List<GainLiftPoint> = emptyList(),
    val liftAtTop10: Double = 1.0,
    val calibrationBins: List<CalibrationBin> = emptyList(),
    val expectedCalibrationError: Double = 0.0,
    val survivalCurves: List<SurvivalCurveSeries> = emptyList(),
)
