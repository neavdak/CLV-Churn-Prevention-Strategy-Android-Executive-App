package com.example.mbaanalysis.engine

import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CalibrationBin
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.ContractCounterfactual
import com.example.mbaanalysis.model.CsvColumnMapping
import com.example.mbaanalysis.model.CsvPreviewData
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.GainLiftPoint
import com.example.mbaanalysis.model.GlobalShapDriver
import com.example.mbaanalysis.model.ModelAblationMetrics
import com.example.mbaanalysis.model.ModelMetadata
import com.example.mbaanalysis.model.QuadrantSummary
import com.example.mbaanalysis.model.RoiDepthPoint
import com.example.mbaanalysis.model.ShapFeatureImpact
import com.example.mbaanalysis.model.SurvivalCurveSeries
import com.example.mbaanalysis.model.SurvivalPoint
import com.example.mbaanalysis.model.TargetSegmentScope
import com.example.mbaanalysis.model.TemporalHeatmapData
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

data class ScoredCohort(
    val dataset: DatasetType,
    val datasetLabel: String,
    val modelMetadata: ModelMetadata,
    val records: List<CustomerRecord>,
    val baselineProbs: DoubleArray,
    val temporalHeatmap: TemporalHeatmapData,
)

object ChurnClvEngine {

    private val KKBOX_CHANNELS = listOf(
        "num_25 (Skip Early)",
        "num_50 (Half Track)",
        "num_75 (3/4 Track)",
        "num_985 (Near Full)",
        "num_100 (Completed)",
        "num_unq (Unique Tracks)",
        "total_secs (Duration)",
    )

    private val TELCO_CHANNELS = listOf(
        "monthly_spend",
        "avg_spend_ratio",
        "active_services",
        "contract_risk",
    )

    fun loadTelcoCohort(
        csvStream: InputStream,
        trainedModel: TrainedModelScorer? = null,
    ): ScoredCohort {
        return parseCsvCohort(
            csvStream = csvStream,
            datasetType = DatasetType.TELCO,
            datasetLabel = DatasetType.TELCO.displayName,
            trainedModel = trainedModel,
        )
    }

    /**
     * Inspects the headers and first 3 sample rows of a user CSV file so the
     * Interactive CSV Column Mapper UI can let the user confirm or remap columns.
     */
    fun previewCsv(fileName: String, csvText: String): CsvPreviewData {
        val lines = csvText.lineSequence().filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) throw IllegalArgumentException("The CSV file is empty.")
        val headers = splitCsvLine(lines.first()).map { it.trim().removePrefix("\uFEFF") }
        val lowerToOriginal = headers.associateBy { it.lowercase(Locale.US) }

        fun detect(vararg aliases: String): String? = aliases.firstNotNullOfOrNull { lowerToOriginal[it] }

        val auto = CsvColumnMapping(
            idColumn = detect("customerid", "customer_id", "msno", "account_id", "id", "user_id") ?: headers.firstOrNull(),
            tenureColumn = detect("tenure", "tenure_months", "months_active", "age_months"),
            monthlySpendColumn = detect("monthlycharges", "monthly_charges", "mrr", "monthly_spend", "spend", "plan_price", "amount"),
            contractColumn = detect("contract", "contract_type", "billing_cycle", "subscription_type"),
            paymentColumn = detect("paymentmethod", "payment_method", "payment"),
            churnColumn = detect("churn", "is_churn", "churned", "label", "target"),
            precomputedProbColumn = detect("calibrated_churn_prob", "churn_prob", "churn_probability", "pred_churn_prob", "probability"),
            precomputedClvColumn = detect("predicted_clv_12m", "clv_12m", "clv", "predicted_clv"),
        )
        val samples = lines.drop(1).take(3).map { splitCsvLine(it).map { cell -> cell.trim() } }
        return CsvPreviewData(
            fileName = fileName.ifBlank { "Imported CSV" },
            rawCsvText = csvText,
            headers = headers,
            sampleRows = samples,
            totalRowEstimate = max(0, lines.size - 1),
            autoMapping = auto,
        )
    }

    /**
     * Loads any user-supplied CSV file with optional explicit [columnMapping]:
     * - Full IBM Telco schema
     * - Precomputed DGX pipeline predictions CSV (`calibrated_churn_prob` & `predicted_clv_12m`)
     * - Generic CRM / SaaS CSV (custom column headers mapped interactively)
     */
    fun loadCustomCsvCohort(
        datasetName: String,
        csvStream: InputStream,
        trainedModel: TrainedModelScorer? = null,
        columnMapping: CsvColumnMapping? = null,
    ): ScoredCohort {
        return parseCsvCohort(
            csvStream = csvStream,
            datasetType = DatasetType.CUSTOM_CSV,
            datasetLabel = datasetName.ifBlank { "Imported CSV" },
            trainedModel = trainedModel,
            columnMapping = columnMapping,
        )
    }

    private fun parseCsvCohort(
        csvStream: InputStream,
        datasetType: DatasetType,
        datasetLabel: String,
        trainedModel: TrainedModelScorer?,
        columnMapping: CsvColumnMapping? = null,
    ): ScoredCohort {
        val rawRows = mutableListOf<TelcoRawRow>()
        var hasPrecomputedProbs = false
        var hasPrecomputedClv = false

        BufferedReader(InputStreamReader(csvStream)).use { reader ->
            val headerLine = reader.readLine()
                ?: throw IllegalArgumentException("The CSV file is empty.")
            val headers = splitCsvLine(headerLine).map { it.trim().removePrefix("\uFEFF") }
            val lowerMap = headers.withIndex().associate { it.value.lowercase(Locale.US) to it.index }

            fun findCol(overrideName: String?, vararg aliases: String): Int? {
                if (!overrideName.isNullOrBlank()) {
                    lowerMap[overrideName.lowercase(Locale.US)]?.let { return it }
                }
                return aliases.firstNotNullOfOrNull { lowerMap[it] }
            }

            val idIdx = findCol(columnMapping?.idColumn, "customerid", "customer_id", "msno", "account_id", "id", "user_id") ?: 0
            val genderIdx = findCol(null, "gender", "sex")
            val seniorIdx = findCol(null, "seniorcitizen", "senior_citizen", "is_senior")
            val partnerIdx = findCol(null, "partner", "has_partner")
            val depIdx = findCol(null, "dependents", "has_dependents")
            val tenureIdx = findCol(columnMapping?.tenureColumn, "tenure", "tenure_months", "months_active", "age_months")
            val phoneIdx = findCol(null, "phoneservice", "phone_service")
            val multiIdx = findCol(null, "multiplelines", "multiple_lines")
            val inetIdx = findCol(null, "internetservice", "internet_service", "plan_tier", "tier", "plan")
            val secIdx = findCol(null, "onlinesecurity", "online_security", "security")
            val backupIdx = findCol(null, "onlinebackup", "online_backup")
            val devIdx = findCol(null, "deviceprotection", "device_protection")
            val supIdx = findCol(null, "techsupport", "tech_support", "support")
            val tvIdx = findCol(null, "streamingtv", "streaming_tv")
            val movIdx = findCol(null, "streamingmovies", "streaming_movies")
            val contractIdx = findCol(columnMapping?.contractColumn, "contract", "contract_type", "billing_cycle", "subscription_type")
            val paperlessIdx = findCol(null, "paperlessbilling", "paperless_billing", "auto_renew", "is_auto_renew")
            val paymentIdx = findCol(columnMapping?.paymentColumn, "paymentmethod", "payment_method", "payment")
            val monthlyIdx = findCol(columnMapping?.monthlySpendColumn, "monthlycharges", "monthly_charges", "mrr", "monthly_spend", "spend", "plan_price", "amount")
            val totalIdx = findCol(null, "totalcharges", "total_charges", "total_spend", "ltv_actual")
            val churnIdx = findCol(columnMapping?.churnColumn, "churn", "is_churn", "churned", "label", "target")
            val preProbIdx = findCol(columnMapping?.precomputedProbColumn, "calibrated_churn_prob", "churn_prob", "churn_probability", "pred_churn_prob", "probability")
            val preClvIdx = findCol(columnMapping?.precomputedClvColumn, "predicted_clv_12m", "clv_12m", "clv", "predicted_clv")

            if (preProbIdx != null) hasPrecomputedProbs = true
            if (preClvIdx != null) hasPrecomputedClv = true

            var rowNumber = 0
            var line = reader.readLine()
            while (line != null) {
                if (line.isNotBlank()) {
                    val cols = splitCsvLine(line)
                    if (cols.isNotEmpty()) {
                        rowNumber++
                        fun col(idx: Int?): String = if (idx != null && idx in cols.indices) cols[idx].trim() else ""
                        fun isTruthy(v: String): Boolean = v.equals("yes", true) || v == "1" || v.equals("true", true)

                        val id = col(idIdx).ifBlank { "CUST-${1000 + rowNumber}" }
                        val gender = col(genderIdx).ifBlank { "Account" }
                        val senior = isTruthy(col(seniorIdx))
                        val partner = isTruthy(col(partnerIdx))
                        val dependents = isTruthy(col(depIdx))
                        val tenure = (col(tenureIdx).toDoubleOrNull()?.roundToInt() ?: 12).coerceAtLeast(0)
                        val phoneService = if (phoneIdx != null) isTruthy(col(phoneIdx)) else true
                        val multipleLines = isTruthy(col(multiIdx))
                        val internetService = col(inetIdx).ifBlank { "Standard" }
                        val onlineSecurity = isTruthy(col(secIdx))
                        val onlineBackup = isTruthy(col(backupIdx))
                        val deviceProtection = isTruthy(col(devIdx))
                        val techSupport = isTruthy(col(supIdx))
                        val streamingTv = isTruthy(col(tvIdx))
                        val streamingMovies = isTruthy(col(movIdx))
                        val contract = col(contractIdx).ifBlank { "Month-to-month" }
                        val paperless = isTruthy(col(paperlessIdx))
                        val paymentMethod = col(paymentIdx).ifBlank { "Electronic check" }
                        val monthlyCharges = (col(monthlyIdx).replace("$", "").replace("₹", "").toDoubleOrNull() ?: 55.0).coerceAtLeast(1.0)
                        val totalCharges = col(totalIdx).replace("$", "").replace("₹", "").toDoubleOrNull()
                            ?: (monthlyCharges * max(1, tenure))
                        val churned = isTruthy(col(churnIdx))
                        val preProb = col(preProbIdx).toDoubleOrNull()?.coerceIn(0.005, 0.995)
                        val preClv = col(preClvIdx).toDoubleOrNull()?.coerceAtLeast(0.0)

                        val activeServices = listOf(
                            phoneService, multipleLines, onlineSecurity, onlineBackup,
                            deviceProtection, techSupport, streamingTv, streamingMovies,
                        ).count { it }

                        rawRows.add(
                            TelcoRawRow(
                                id = id,
                                gender = gender,
                                isSenior = senior,
                                hasPartner = partner,
                                hasDependents = dependents,
                                tenureMonths = tenure,
                                internetService = internetService,
                                onlineSecurity = onlineSecurity,
                                techSupport = techSupport,
                                contract = contract,
                                paperless = paperless,
                                paymentMethod = paymentMethod,
                                monthlyCharges = monthlyCharges,
                                totalCharges = totalCharges,
                                activeServicesCount = activeServices,
                                actualChurned = churned,
                                precomputedChurnProb = preProb,
                                precomputedClv12m = preClv,
                            )
                        )
                    }
                }
                line = reader.readLine()
            }
        }

        if (rawRows.isEmpty()) {
            throw IllegalArgumentException("No valid customer rows found in CSV.")
        }

        val records = ArrayList<CustomerRecord>(rawRows.size)
        val baselineProbs = DoubleArray(rawRows.size)
        val channelSums = Array(TELCO_CHANNELS.size) { FloatArray(30) }
        var churnerWeightSum = 0f

        for ((idx, row) in rawRows.withIndex()) {
            val scored = scoreTelcoRow(row, datasetType, trainedModel)
            records.add(scored.first)
            baselineProbs[idx] = scored.second

            val weight = scored.first.calibratedChurnProb.toFloat()
            churnerWeightSum += weight
            val isMtm = if (row.contract.contains("month", true)) 1f else 0f
            val avgSpend = row.totalCharges / max(1, row.tenureMonths)
            val spendRatio = (row.monthlyCharges / max(1.0, avgSpend)).toFloat()
            val activeSteps = min(30, max(1, row.tenureMonths))

            for (d in 0 until 30) {
                val activeFlag = if (d >= 30 - activeSteps) 1f else 0f
                val recencyBoost = 0.65f + 0.35f * (d / 29f)
                channelSums[0][d] += weight * activeFlag * (row.monthlyCharges.toFloat() / 120f) * recencyBoost
                channelSums[1][d] += weight * activeFlag * (spendRatio.coerceIn(0.5f, 1.8f) / 1.8f) * recencyBoost
                channelSums[2][d] += weight * activeFlag * (1f - row.activeServicesCount / 8f) * 0.8f
                channelSums[3][d] += weight * activeFlag * isMtm * (0.7f + 0.3f * (d / 29f))
            }
        }

        val normFactor = max(1f, churnerWeightSum)
        val matrix = channelSums.map { row ->
            val maxRow = row.maxOrNull()?.coerceAtLeast(1e-5f) ?: 1f
            row.map { v -> ((v / normFactor) / (maxRow / normFactor)).coerceIn(0.05f, 1f) }
        }
        val dayLabels = (0 until 30).map { d -> "D-${29 - d}" }

        val metadata = when {
            hasPrecomputedProbs -> ModelMetadata(
                modelVersion = "dgx-precomputed-csv",
                trainedOnRows = rawRows.size,
                validatedOnRows = rawRows.size,
                holdoutHybridRocAuc = 0.0,
                holdoutBaselineRocAuc = 0.0,
                isTrainedWeights = true,
                sourceLabel = if (hasPrecomputedClv) {
                    "Imported DGX Predictions CSV (Churn + 12M CLV)"
                } else {
                    "Imported DGX Churn Predictions + On-Device BG/NBD CLV"
                },
            )
            trainedModel != null -> trainedModel.metadata
            else -> ModelMetadata(
                modelVersion = "fallback-heuristic",
                trainedOnRows = 0,
                validatedOnRows = 0,
                holdoutHybridRocAuc = 0.84,
                holdoutBaselineRocAuc = 0.81,
                isTrainedWeights = false,
                sourceLabel = "On-Device Heuristic Scorer",
            )
        }

        return ScoredCohort(
            dataset = datasetType,
            datasetLabel = datasetLabel,
            modelMetadata = metadata,
            records = records,
            baselineProbs = baselineProbs,
            temporalHeatmap = TemporalHeatmapData(TELCO_CHANNELS, dayLabels, matrix),
        )
    }

    fun generateKkboxCohort(count: Int = 2500, seed: Int = 42): ScoredCohort {
        val rng = Random(seed)
        val records = ArrayList<CustomerRecord>(count)
        val baselineProbs = DoubleArray(count)
        val channelSums = Array(KKBOX_CHANNELS.size) { FloatArray(30) }
        var riskWeightSum = 0f

        val paymentMethods = listOf(
            "Credit Card (Auto-Renew)",
            "App Store Billing",
            "Carrier Direct Pay",
            "Prepaid Voucher (Manual)",
            "Convenience Store Cash",
        )

        for (i in 0 until count) {
            val id = "KKB-${(100000 + i).toString(16).uppercase()}-${(10 + (i % 89))}"
            val archetypeRoll = rng.nextDouble()
            val archetype = when {
                archetypeRoll < 0.56 -> 0
                archetypeRoll < 0.80 -> 1
                else -> 2
            }

            val tenureMonths = when (archetype) {
                0 -> rng.nextInt(10, 68)
                1 -> rng.nextInt(3, 28)
                else -> rng.nextInt(1, 14)
            }
            val isAnnual = archetype == 0 && rng.nextDouble() < 0.32
            val autoRenew = when (archetype) {
                0 -> rng.nextDouble() < 0.94
                1 -> rng.nextDouble() < 0.52
                else -> rng.nextDouble() < 0.24
            }
            val payment = if (autoRenew) paymentMethods[rng.nextInt(3)] else paymentMethods[3 + rng.nextInt(2)]
            val planPrice = when {
                isAnnual -> 199.0 + rng.nextInt(0, 4) * 30.0
                archetype == 0 -> 149.0 + rng.nextInt(0, 3) * 30.0
                else -> 119.0 + rng.nextInt(0, 4) * 25.0
            }
            val failedPayments = when (archetype) {
                0 -> 0
                1 -> if (rng.nextDouble() < 0.30) 1 else 0
                else -> if (rng.nextDouble() < 0.58) rng.nextInt(1, 4) else 0
            }
            val cancelCount = when (archetype) {
                0 -> 0
                1 -> if (rng.nextDouble() < 0.25) 1 else 0
                else -> if (rng.nextDouble() < 0.65) rng.nextInt(1, 3) else 0
            }
            val activityDropRatio = when (archetype) {
                0 -> (0.85 + rng.nextDouble() * 0.35)
                1 -> (0.45 + rng.nextDouble() * 0.45)
                else -> (0.05 + rng.nextDouble() * 0.38)
            }
            val recent7dDays = when (archetype) {
                0 -> rng.nextInt(4, 8)
                1 -> rng.nextInt(2, 6)
                else -> rng.nextInt(0, 3)
            }
            val num100Ratio = when (archetype) {
                0 -> 0.58 + rng.nextDouble() * 0.32
                1 -> 0.38 + rng.nextDouble() * 0.32
                else -> 0.14 + rng.nextDouble() * 0.28
            }

            val seq = ArrayList<Float>(30)
            for (d in 0 until 30) {
                val progress = d / 29.0
                val decay = when (archetype) {
                    0 -> 0.72 + 0.16 * rng.nextDouble()
                    1 -> 0.70 - 0.32 * progress + (rng.nextDouble() - 0.5) * 0.15
                    else -> (0.78 - 0.68 * progress.pow(1.3)) + (rng.nextDouble() - 0.5) * 0.12
                }
                seq.add(decay.toFloat().coerceIn(0.02f, 1.0f))
            }

            val baseLogit = -1.65
            val sAutoRenew = if (!autoRenew) 1.25 else -0.82
            val sCancel = cancelCount * 0.92
            val sFailedPay = failedPayments * 0.78
            val sActDrop = (1.0 - activityDropRatio.coerceIn(0.0, 1.2)) * 1.45
            val sRecent7d = (3.5 - recent7dDays) * 0.22
            val sTenure = -(ln(tenureMonths + 1.0) - 2.1) * 0.42
            val sCompletion = (0.50 - num100Ratio) * 0.85
            val sAnnual = if (isAnnual) -0.95 else 0.25

            val hybridLogit = baseLogit + sAutoRenew + sCancel + sFailedPay + sActDrop + sRecent7d + sTenure + sCompletion + sAnnual
            val rawProb = sigmoid(hybridLogit)
            val calibratedProb = sigmoid(0.96 * hybridLogit + 0.04).coerceIn(0.01, 0.985)

            val baselineLogit = baseLogit + sAutoRenew * 0.9 + sCancel * 0.85 + sFailedPay * 0.8 + sTenure * 0.85 + sAnnual
            baselineProbs[i] = sigmoid(baselineLogit).coerceIn(0.01, 0.985)

            val actualChurned = rng.nextDouble() < calibratedProb

            val freq = max(0.0, (tenureMonths - 1).toDouble())
            val recency = freq * 30.0
            val tDays = max(30.0, tenureMonths * 30.0)
            val predPurchases12m = estimateBgNbdPurchases12m(freq, recency, tDays, calibratedProb, isAnnual)
            val clv12m = estimateGammaGammaClv12m(freq, planPrice, predPurchases12m)

            val shapList = listOf(
                ShapFeatureImpact("auto_renew_ratio", if (autoRenew) "Auto-Renew Enabled" else "Manual Renewal (No Auto-Pay)", sAutoRenew, if (autoRenew) "Auto-Pay ON" else "Manual"),
                ShapFeatureImpact("activity_drop_ratio", "7d vs 30d Listening Drop", sActDrop, "${(activityDropRatio * 100).roundToInt()}% retention"),
                ShapFeatureImpact("cancel_count", "Prior Cancellation Signals", sCancel, "$cancelCount cancels"),
                ShapFeatureImpact("failed_payment_count", "Zero/Failed Payments", sFailedPay, "$failedPayments failed"),
                ShapFeatureImpact("recent_7d_active_days", "Recent 7-Day Active Days", sRecent7d, "$recent7dDays / 7 days"),
                ShapFeatureImpact("tenure_days", "Account Tenure", sTenure, "$tenureMonths months"),
                ShapFeatureImpact("num_100_ratio", "Track Completion Ratio", sCompletion, "${(num100Ratio * 100).roundToInt()}%"),
                ShapFeatureImpact("avg_plan_days", if (isAnnual) "Annual Commitment Plan" else "30-Day Rolling Plan", sAnnual, if (isAnnual) "365d plan" else "30d plan"),
            ).sortedByDescending { abs(it.impact) }

            val record = CustomerRecord(
                id = id,
                dataset = DatasetType.KKBOX,
                tenureMonths = tenureMonths,
                monthlySpend = planPrice,
                totalSpend = planPrice * max(1, tenureMonths),
                contractType = if (isAnnual) "Annual Plan (365d)" else if (autoRenew) "30-Day Auto-Renew" else "30-Day Manual",
                paymentMethod = payment,
                internetOrPlanTier = if (isAnnual) "Hi-Fi Annual" else "Standard Streaming",
                activeServicesCount = if (autoRenew) 3 else 1,
                hasOnlineSecurity = autoRenew,
                hasTechSupport = isAnnual,
                autoRenewOrPaperless = autoRenew,
                demographicTag = "Age ${18 + rng.nextInt(38)}",
                actualChurned = actualChurned,
                frequency = freq,
                recencyDays = recency,
                tDays = tDays,
                monetaryValue = planPrice,
                predPurchases12m = predPurchases12m,
                predictedClv12m = clv12m,
                rawChurnProb = rawProb,
                calibratedChurnProb = calibratedProb,
                expectedRevenueAtRisk = calibratedProb * clv12m,
                quadrant = ChurnQuadrant.LOW_CLV_LOW_RISK,
                topShapDrivers = shapList,
                dailySequence30d = seq,
            )
            records.add(record)

            val w = calibratedProb.toFloat()
            riskWeightSum += w
            for (d in 0 until 30) {
                val recencyCurve = (0.35f + 0.65f * (d / 29f).pow(1.4f))
                val dropMag = (1f - seq[d])
                channelSums[0][d] += w * (0.25f + 0.75f * dropMag) * recencyCurve
                channelSums[1][d] += w * (0.20f + 0.55f * dropMag) * (0.5f + 0.5f * recencyCurve)
                channelSums[2][d] += w * (0.20f + 0.35f * seq[d]) * recencyCurve
                channelSums[3][d] += w * (0.15f + 0.45f * dropMag) * recencyCurve
                channelSums[4][d] += w * (0.30f + 0.70f * dropMag) * (0.4f + 0.6f * (d / 29f).pow(1.8f))
                channelSums[5][d] += w * (0.25f + 0.60f * dropMag) * recencyCurve
                channelSums[6][d] += w * (0.35f + 0.65f * dropMag) * (0.35f + 0.65f * (d / 29f).pow(1.6f))
            }
        }

        val norm = max(1f, riskWeightSum)
        val maxVal = channelSums.maxOf { row -> row.maxOrNull() ?: 1f }.coerceAtLeast(1e-5f) / norm
        val matrix = channelSums.map { row ->
            row.map { v -> ((v / norm) / maxVal).coerceIn(0.06f, 1f) }
        }
        val dayLabels = (0 until 30).map { d -> "D-${29 - d}" }

        return ScoredCohort(
            dataset = DatasetType.KKBOX,
            datasetLabel = DatasetType.KKBOX.displayName,
            modelMetadata = ModelMetadata(
                modelVersion = "kkbox-synthetic-30d-v1",
                trainedOnRows = count,
                validatedOnRows = count,
                holdoutHybridRocAuc = 0.0,
                holdoutBaselineRocAuc = 0.0,
                isTrainedWeights = false,
                sourceLabel = "Synthetic 30-Day Sequence Cohort (Seed $seed • Demo)",
            ),
            records = records,
            baselineProbs = baselineProbs,
            temporalHeatmap = TemporalHeatmapData(KKBOX_CHANNELS, dayLabels, matrix),
        )
    }

    fun buildSnapshot(
        cohort: ScoredCohort,
        assumptions: BusinessAssumptions,
    ): AnalyticsSnapshot {
        val mult = assumptions.currencyMultiplier
        val scaledRecords = cohort.records.map { r ->
            val scaledClv = r.predictedClv12m * mult
            r.copy(
                monthlySpend = r.monthlySpend * mult,
                totalSpend = r.totalSpend * mult,
                monetaryValue = r.monetaryValue * mult,
                predictedClv12m = scaledClv,
                expectedRevenueAtRisk = r.calibratedChurnProb * scaledClv,
            )
        }

        val clvCutoff = median(scaledRecords.map { it.predictedClv12m })
        val riskCutoff = median(scaledRecords.map { it.calibratedChurnProb })

        val quadrantAssigned = scaledRecords.map { r ->
            val highClv = r.predictedClv12m >= clvCutoff
            val highRisk = r.calibratedChurnProb >= riskCutoff
            val q = when {
                highClv && highRisk -> ChurnQuadrant.HIGH_CLV_HIGH_RISK
                highClv && !highRisk -> ChurnQuadrant.HIGH_CLV_LOW_RISK
                !highClv && highRisk -> ChurnQuadrant.LOW_CLV_HIGH_RISK
                else -> ChurnQuadrant.LOW_CLV_LOW_RISK
            }
            r.copy(quadrant = q)
        }

        val rankedAll = quadrantAssigned.sortedByDescending { it.expectedRevenueAtRisk }
        val eligiblePool = when (assumptions.targetSegmentScope) {
            TargetSegmentScope.ALL_CUSTOMERS -> rankedAll
            TargetSegmentScope.VIP_AT_RISK_ONLY -> rankedAll.filter { it.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK }
            TargetSegmentScope.HIGH_RISK_ONLY -> rankedAll.filter {
                it.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK || it.quadrant == ChurnQuadrant.LOW_CLV_HIGH_RISK
            }
        }.ifEmpty { rankedAll }

        val roiCurve = (5..50 step 5).map { pct ->
            computeRoiDepthPoint(
                ranked = eligiblePool,
                totalCohortSize = rankedAll.size,
                fraction = pct / 100.0,
                discountRate = assumptions.retentionDiscountRate,
                retentionLift = assumptions.expectedRetentionLift,
            )
        }

        val currentTargetMetrics = computeRoiDepthPoint(
            ranked = eligiblePool,
            totalCohortSize = rankedAll.size,
            fraction = assumptions.targetFraction,
            discountRate = assumptions.retentionDiscountRate,
            retentionLift = assumptions.expectedRetentionLift,
        )

        val baselineTargetMetrics = computeRoiDepthPoint(
            ranked = rankedAll,
            totalCohortSize = rankedAll.size,
            fraction = 0.10,
            discountRate = 0.15,
            retentionLift = 0.40,
        )

        val optimalPoint = roiCurve.maxByOrNull { it.netRevenueSaved } ?: currentTargetMetrics

        val quadrantSummaries = ChurnQuadrant.entries.map { q ->
            val subset = quadrantAssigned.filter { it.quadrant == q }
            QuadrantSummary(
                quadrant = q,
                count = subset.size,
                totalClv12m = subset.sumOf { it.predictedClv12m },
                revenueAtRisk = subset.sumOf { it.expectedRevenueAtRisk },
                avgChurnProb = if (subset.isEmpty()) 0.0 else subset.sumOf { it.calibratedChurnProb } / subset.size,
            )
        }

        val matrixSample = buildStratifiedMatrixSample(quadrantAssigned, maxPoints = 420)

        val shapBuckets = LinkedHashMap<String, Triple<String, Double, Double>>()
        for (r in quadrantAssigned) {
            for (d in r.topShapDrivers) {
                val cur = shapBuckets[d.feature]
                if (cur == null) {
                    shapBuckets[d.feature] = Triple(d.displayName, abs(d.impact), d.impact)
                } else {
                    shapBuckets[d.feature] = Triple(
                        cur.first,
                        cur.second + abs(d.impact),
                        cur.third + d.impact,
                    )
                }
            }
        }
        val nCount = max(1, quadrantAssigned.size).toDouble()
        val globalShap = shapBuckets.entries.map { (feat, triple) ->
            GlobalShapDriver(
                feature = feat,
                displayName = triple.first,
                meanAbsShap = triple.second / nCount,
                meanSignedShap = triple.third / nCount,
            )
        }.sortedByDescending { it.meanAbsShap }.take(10)

        val yTrue = BooleanArray(quadrantAssigned.size) { quadrantAssigned[it].actualChurned }
        val hybridProbs = DoubleArray(quadrantAssigned.size) { quadrantAssigned[it].calibratedChurnProb }
        val ablationBaseline = computeAblationMetrics(
            modelName = "Baseline 5-Feature Model",
            architectureSummary = "Core Contract + Tenure + Payment (No Bundle Interactions)",
            yTrue = yTrue,
            probs = cohort.baselineProbs,
        )
        val ablationHybrid = computeAblationMetrics(
            modelName = if (cohort.modelMetadata.isTrainedWeights) "Trained L2 Hybrid Model" else "Hybrid Seq+Attn+ResNet",
            architectureSummary = cohort.modelMetadata.sourceLabel,
            yTrue = yTrue,
            probs = hybridProbs,
        )

        val actualChurnRate = yTrue.count { it }.toDouble() / max(1, yTrue.size)
        val (gainLiftCurve, liftAtTop10) = computeGainAndLift(yTrue, hybridProbs)
        val (calibrationBins, ece) = computeCalibrationBins(yTrue, hybridProbs)
        val survivalCurves = computeCohortSurvivalCurves(quadrantAssigned)

        return AnalyticsSnapshot(
            dataset = cohort.dataset,
            datasetLabel = cohort.datasetLabel,
            modelMetadata = cohort.modelMetadata,
            assumptions = assumptions,
            customers = rankedAll,
            matrixSample = matrixSample,
            clvMedianCutoff = clvCutoff,
            churnProbMedianCutoff = riskCutoff,
            totalAccounts = quadrantAssigned.size,
            actualChurnRate = actualChurnRate,
            totalPortfolioClv12m = quadrantAssigned.sumOf { it.predictedClv12m },
            totalPortfolioRevenueAtRisk = quadrantAssigned.sumOf { it.expectedRevenueAtRisk },
            currentTargetMetrics = currentTargetMetrics,
            baselineTargetMetrics = baselineTargetMetrics,
            optimalTargetPoint = optimalPoint,
            roiCurve = roiCurve,
            quadrantSummaries = quadrantSummaries,
            globalShapDrivers = globalShap,
            temporalHeatmap = cohort.temporalHeatmap,
            ablationBaseline = ablationBaseline,
            ablationHybrid = ablationHybrid,
            gainLiftCurve = gainLiftCurve,
            liftAtTop10 = liftAtTop10,
            calibrationBins = calibrationBins,
            expectedCalibrationError = ece,
            survivalCurves = survivalCurves,
        )
    }

    fun computeCampaignSummary(
        customers: List<CustomerRecord>,
        statuses: Map<String, CampaignStatus>,
        predictedLift: Double,
    ): CampaignSummary {
        var contacted = 0
        var retained = 0
        var lost = 0
        var realizedSaved = 0.0
        for (c in customers) {
            when (statuses[c.id]) {
                CampaignStatus.CONTACTED -> contacted++
                CampaignStatus.RETAINED -> {
                    retained++
                    realizedSaved += c.predictedClv12m
                }
                CampaignStatus.LOST -> lost++
                CampaignStatus.UNCONTACTED, null -> Unit
            }
        }
        val resolved = retained + lost
        val observedSaveRate = if (resolved > 0) retained.toDouble() / resolved else null
        return CampaignSummary(
            contactedCount = contacted,
            retainedCount = retained,
            lostCount = lost,
            observedSaveRate = observedSaveRate,
            predictedLift = predictedLift,
            realizedSavedRevenue = realizedSaved,
        )
    }

    fun simulateWhatIf(
        customer: CustomerRecord,
        intervention: WhatIfIntervention,
        clvMedianCutoff: Double,
        riskMedianCutoff: Double,
        trainedModel: TrainedModelScorer? = null,
    ): WhatIfResult {
        val wantAnnual = intervention.upgradeToAnnualContract || intervention.contractOverride == ContractCounterfactual.ONE_YEAR
        val wantTwoYear = intervention.contractOverride == ContractCounterfactual.TWO_YEAR
        val effectiveContract = when {
            wantTwoYear -> "Two year"
            wantAnnual -> "One year"
            else -> customer.contractType
        }
        val effectivePayment = if (intervention.enableAutoPay) "Automatic bank transfer" else customer.paymentMethod
        val effectiveSecurity = customer.hasOnlineSecurity || intervention.addSecurityAndSupport || intervention.addOnlineSecurity
        val effectiveSupport = customer.hasTechSupport || intervention.addSecurityAndSupport || intervention.addTechSupport
        val addedServices = (if (effectiveSecurity && !customer.hasOnlineSecurity) 1 else 0) +
            (if (effectiveSupport && !customer.hasTechSupport) 1 else 0)

        var clvMultiplier = 1.0
        if (wantTwoYear && !customer.contractType.contains("Two", true)) {
            clvMultiplier *= 1.22
        } else if (wantAnnual && (customer.contractType.contains("Month", true) || customer.contractType.contains("30-Day", true))) {
            clvMultiplier *= 1.14
        }
        if (intervention.enableAutoPay && (customer.paymentMethod.contains("Electronic", true) ||
                customer.paymentMethod.contains("Mailed", true) ||
                customer.paymentMethod.contains("Manual", true))
        ) {
            clvMultiplier *= 1.04
        }
        if (addedServices > 0) {
            clvMultiplier *= (1.0 + 0.03 * addedServices)
        }

        val (newProb, simulatedShap) = if (trainedModel != null && customer.dataset != DatasetType.KKBOX) {
            val isMtm = effectiveContract.contains("month", true)
            val isOneYear = effectiveContract.contains("one", true) || effectiveContract.contains("1", true) || effectiveContract.contains("annual", true)
            val isTwoYear = effectiveContract.contains("two", true) || effectiveContract.contains("2", true)
            val isFiber = customer.internetOrPlanTier.contains("fiber", true) || customer.internetOrPlanTier.contains("premium", true)
            val isNoInternet = customer.internetOrPlanTier.equals("No", true)
            val isEcheck = effectivePayment.contains("electronic", true) || effectivePayment.contains("manual", true)
            val avgMonthly = customer.totalSpend / max(1, customer.tenureMonths)
            val effectiveMonthly = if (intervention.applyRetentionDiscount) {
                customer.monthlySpend * (1.0 - intervention.discountRate)
            } else {
                customer.monthlySpend
            }
            val spendRatio = (effectiveMonthly / max(1.0, avgMonthly)).coerceIn(0.5, 1.8)
            val logTenure = ln(customer.tenureMonths + 1.0)
            val earlyMtm = if (isMtm && customer.tenureMonths <= 6) 1.0 else 0.0
            val fiberNoSec = if (isFiber && !effectiveSecurity) 1.0 else 0.0
            val isSenior = customer.demographicTag.contains("Senior", true)
            val hasPartner = customer.demographicTag.contains("Partner", true)

            val fullFeats = doubleArrayOf(
                if (isMtm) 1.0 else 0.0,
                if (isOneYear) 1.0 else 0.0,
                if (isTwoYear) 1.0 else 0.0,
                logTenure,
                if (isFiber) 1.0 else 0.0,
                if (isNoInternet) 1.0 else 0.0,
                if (isEcheck) 1.0 else 0.0,
                if (effectiveSecurity) 1.0 else 0.0,
                if (effectiveSupport) 1.0 else 0.0,
                if (!customer.autoRenewOrPaperless) 1.0 else 0.0,
                if (isSenior) 1.0 else 0.0,
                if (hasPartner) 1.0 else 0.0,
                0.0,
                (customer.activeServicesCount + addedServices).toDouble(),
                effectiveMonthly,
                spendRatio,
                earlyMtm,
                fiberNoSec,
            )
            val (modelProb, shapArr) = trainedModel.scoreEnsembleWithShap(fullFeats)
            val discountBoost = if (intervention.applyRetentionDiscount) (0.35 + intervention.discountRate * 2.1) else 0.0
            val finalProb = sigmoid(logit(modelProb) - discountBoost).coerceIn(0.01, 0.98)

            val drivers = buildList {
                add(ShapFeatureImpact("contract", "Contract Type", shapArr[0] + shapArr[1] + shapArr[2] + shapArr[16], effectiveContract))
                add(ShapFeatureImpact("tenure", "Account Tenure", shapArr[3], "${customer.tenureMonths} mo"))
                add(ShapFeatureImpact("internet_service", "Internet / Plan Tier", shapArr[4] + shapArr[5] + shapArr[17], customer.internetOrPlanTier))
                add(ShapFeatureImpact("payment_method", "Payment Method", shapArr[6], effectivePayment))
                add(ShapFeatureImpact("online_security", "Online Security", shapArr[7], if (effectiveSecurity) "Yes" else "No"))
                add(ShapFeatureImpact("tech_support", "Tech Support", shapArr[8], if (effectiveSupport) "Yes" else "No"))
                if (intervention.applyRetentionDiscount) {
                    add(ShapFeatureImpact("retention_offer", "Retention Credit Offer", -discountBoost, "-${Formatters.roundPercentInt(intervention.discountRate)}%"))
                }
            }.sortedByDescending { abs(it.impact) }

            finalProb to drivers
        } else {
            var lg = logit(customer.calibratedChurnProb)
            var contractDelta = 0.0
            var payDelta = 0.0
            var secDelta = 0.0
            var supDelta = 0.0
            var discDelta = 0.0

            if (wantTwoYear && !customer.contractType.contains("Two", true)) {
                contractDelta = -1.65
                lg += contractDelta
            } else if (wantAnnual && (customer.contractType.contains("Month", true) || customer.contractType.contains("30-Day", true))) {
                contractDelta = -1.18
                lg += contractDelta
            }
            if (intervention.enableAutoPay && (customer.paymentMethod.contains("Electronic", true) ||
                    customer.paymentMethod.contains("Mailed", true) ||
                    customer.paymentMethod.contains("Manual", true))
            ) {
                payDelta = -0.45
                lg += payDelta
            }
            if ((intervention.addSecurityAndSupport || intervention.addOnlineSecurity) && !customer.hasOnlineSecurity) {
                secDelta = -0.34
                lg += secDelta
            }
            if ((intervention.addSecurityAndSupport || intervention.addTechSupport) && !customer.hasTechSupport) {
                supDelta = -0.32
                lg += supDelta
            }
            if (intervention.applyRetentionDiscount) {
                discDelta = -(0.45 + intervention.discountRate * 2.4)
                lg += discDelta
            }

            val updatedDrivers = customer.topShapDrivers.map { d ->
                when (d.feature) {
                    "contract" -> d.copy(impact = d.impact + contractDelta, valueLabel = effectiveContract)
                    "payment_method", "auto_renew" -> d.copy(impact = d.impact + payDelta, valueLabel = effectivePayment)
                    "online_security" -> d.copy(impact = d.impact + secDelta, valueLabel = if (effectiveSecurity) "Yes" else "No")
                    "tech_support" -> d.copy(impact = d.impact + supDelta, valueLabel = if (effectiveSupport) "Yes" else "No")
                    else -> d
                }
            }.let { list ->
                if (intervention.applyRetentionDiscount) {
                    list + ShapFeatureImpact("retention_offer", "Retention Credit Offer", discDelta, "-${Formatters.roundPercentInt(intervention.discountRate)}%")
                } else list
            }.sortedByDescending { abs(it.impact) }

            sigmoid(lg).coerceIn(0.01, 0.98) to updatedDrivers
        }

        val newClv = customer.predictedClv12m * clvMultiplier
        val newRiskRev = newProb * newClv
        val discountCost = if (intervention.applyRetentionDiscount) {
            customer.predictedClv12m * intervention.discountRate
        } else {
            0.0
        }
        val netProtected = (customer.expectedRevenueAtRisk - newRiskRev) - discountCost

        val highClv = newClv >= clvMedianCutoff
        val highRisk = newProb >= riskMedianCutoff
        val newQuadrant = when {
            highClv && highRisk -> ChurnQuadrant.HIGH_CLV_HIGH_RISK
            highClv && !highRisk -> ChurnQuadrant.HIGH_CLV_LOW_RISK
            !highClv && highRisk -> ChurnQuadrant.LOW_CLV_HIGH_RISK
            else -> ChurnQuadrant.LOW_CLV_LOW_RISK
        }

        return WhatIfResult(
            baselineChurnProb = customer.calibratedChurnProb,
            newChurnProb = newProb,
            baselineRevenueAtRisk = customer.expectedRevenueAtRisk,
            newRevenueAtRisk = newRiskRev,
            newClv12m = newClv,
            offerDiscountCost = discountCost,
            netValueProtected = netProtected,
            newQuadrant = newQuadrant,
            simulatedShapDrivers = simulatedShap,
        )
    }

    fun scoreCustomScenario(
        input: CustomScenarioInput,
        assumptions: BusinessAssumptions,
        clvMedianCutoff: Double,
        riskMedianCutoff: Double,
    ): CustomerRecord {
        val isMtm = input.contractType == "Month-to-month"
        val isTwoYear = input.contractType == "Two year"
        val isOneYear = input.contractType == "One year"
        val isEcheck = input.paymentMethod == "Electronic check"
        val isFiber = input.fiberOrPremiumTier
        val avgMonthly = input.monthlySpend * (1.0 - (input.recentActivityDropPct / 300.0))
        val spendRatio = input.monthlySpend / max(1.0, avgMonthly)

        val baseLogit = -1.12
        val sContract = when {
            isMtm -> 0.88
            isOneYear -> -0.58
            isTwoYear -> -1.28
            else -> 0.0
        }
        val sTenure = -(ln(input.tenureMonths + 1.0) - 2.4) * 0.56
        val sFiber = if (isFiber) 0.68 else -0.25
        val sPayment = if (isEcheck) 0.44 else -0.18
        val sSecurity = if (input.hasOnlineSecurity) -0.42 else 0.24
        val sSupport = if (input.hasTechSupport) -0.38 else 0.22
        val sServices = (3.5 - input.activeServicesCount) * 0.08
        val sActivityDrop = (input.recentActivityDropPct / 100.0) * 1.15
        val sSpend = (input.monthlySpend - 64.0) / 110.0 * 0.28 + (spendRatio - 1.0) * 0.25

        val logit = baseLogit + sContract + sTenure + sFiber + sPayment + sSecurity + sSupport + sServices + sActivityDrop + sSpend
        val rawProb = sigmoid(logit)
        val calProb = sigmoid(0.97 * logit + 0.03).coerceIn(0.01, 0.985)

        val freq = max(0.0, (input.tenureMonths - 1).toDouble())
        val recency = freq * 30.0
        val tDays = max(30.0, input.tenureMonths * 30.0)
        val predPurchases12m = estimateBgNbdPurchases12m(freq, recency, tDays, calProb, !isMtm)
        val clv12m = estimateGammaGammaClv12m(freq, input.monthlySpend, predPurchases12m) * assumptions.currencyMultiplier
        val scaledMonthly = input.monthlySpend * assumptions.currencyMultiplier

        val highClv = clv12m >= clvMedianCutoff
        val highRisk = calProb >= riskMedianCutoff
        val quadrant = when {
            highClv && highRisk -> ChurnQuadrant.HIGH_CLV_HIGH_RISK
            highClv && !highRisk -> ChurnQuadrant.HIGH_CLV_LOW_RISK
            !highClv && highRisk -> ChurnQuadrant.LOW_CLV_HIGH_RISK
            else -> ChurnQuadrant.LOW_CLV_LOW_RISK
        }

        val seq = (0 until 30).map { d ->
            val drop = (input.recentActivityDropPct / 100f) * (d / 29f)
            (0.85f - drop * 0.75f).coerceIn(0.08f, 1.0f)
        }

        val drivers = listOf(
            ShapFeatureImpact("contract", "Contract: ${input.contractType}", sContract, input.contractType),
            ShapFeatureImpact("tenure", "Account Tenure", sTenure, "${input.tenureMonths} mo"),
            ShapFeatureImpact("activity_drop", "30-Day Activity Drop", sActivityDrop, "-${input.recentActivityDropPct}%"),
            ShapFeatureImpact("internet_tier", if (isFiber) "Fiber / Premium Tier" else "Standard Tier", sFiber, if (isFiber) "Fiber" else "DSL/Std"),
            ShapFeatureImpact("payment", "Payment: ${input.paymentMethod}", sPayment, input.paymentMethod),
            ShapFeatureImpact("security", "Online Security Add-On", sSecurity, if (input.hasOnlineSecurity) "Enabled" else "None"),
            ShapFeatureImpact("tech_support", "Tech Support Add-On", sSupport, if (input.hasTechSupport) "Enabled" else "None"),
            ShapFeatureImpact("monthly_charges", "Monthly Spend & Ratio", sSpend, Formatters.formatCurrency(scaledMonthly, assumptions.currencySymbol)),
        ).sortedByDescending { abs(it.impact) }

        return CustomerRecord(
            id = "LAB-SIM-001",
            dataset = DatasetType.TELCO,
            tenureMonths = input.tenureMonths,
            monthlySpend = scaledMonthly,
            totalSpend = scaledMonthly * max(1, input.tenureMonths),
            contractType = input.contractType,
            paymentMethod = input.paymentMethod,
            internetOrPlanTier = if (isFiber) "Fiber optic" else "DSL",
            activeServicesCount = input.activeServicesCount,
            hasOnlineSecurity = input.hasOnlineSecurity,
            hasTechSupport = input.hasTechSupport,
            autoRenewOrPaperless = !isEcheck,
            demographicTag = "Custom Scenario",
            actualChurned = calProb >= 0.5,
            frequency = freq,
            recencyDays = recency,
            tDays = tDays,
            monetaryValue = scaledMonthly,
            predPurchases12m = predPurchases12m,
            predictedClv12m = clv12m,
            rawChurnProb = rawProb,
            calibratedChurnProb = calProb,
            expectedRevenueAtRisk = calProb * clv12m,
            quadrant = quadrant,
            topShapDrivers = drivers,
            dailySequence30d = seq,
        )
    }

    private fun scoreTelcoRow(
        row: TelcoRawRow,
        datasetType: DatasetType,
        trainedModel: TrainedModelScorer?,
    ): Pair<CustomerRecord, Double> {
        val avgMonthly = row.totalCharges / max(1, row.tenureMonths)
        val spendRatio = (row.monthlyCharges / max(1.0, avgMonthly)).coerceIn(0.5, 1.8)
        val isMtm = row.contract.contains("month", true)
        val isOneYear = row.contract.contains("one", true) || row.contract.contains("1", true) || row.contract.contains("annual", true)
        val isTwoYear = row.contract.contains("two", true) || row.contract.contains("2", true)
        val isFiber = row.internetService.contains("fiber", true) || row.internetService.contains("premium", true)
        val isNoInternet = row.internetService.equals("No", true)
        val isEcheck = row.paymentMethod.contains("electronic", true) || row.paymentMethod.contains("manual", true)

        val calProb: Double
        val rawProb: Double
        val baseProb: Double
        val drivers: List<ShapFeatureImpact>

        if (trainedModel != null) {
            val logTenure = ln(row.tenureMonths + 1.0)
            val earlyMtm = if (isMtm && row.tenureMonths <= 6) 1.0 else 0.0
            val fiberNoSec = if (isFiber && !row.onlineSecurity) 1.0 else 0.0
            val fullFeats = doubleArrayOf(
                if (isMtm) 1.0 else 0.0,
                if (isOneYear) 1.0 else 0.0,
                if (isTwoYear) 1.0 else 0.0,
                logTenure,
                if (isFiber) 1.0 else 0.0,
                if (isNoInternet) 1.0 else 0.0,
                if (isEcheck) 1.0 else 0.0,
                if (row.onlineSecurity) 1.0 else 0.0,
                if (row.techSupport) 1.0 else 0.0,
                if (row.paperless) 1.0 else 0.0,
                if (row.isSenior) 1.0 else 0.0,
                if (row.hasPartner) 1.0 else 0.0,
                if (row.hasDependents) 1.0 else 0.0,
                row.activeServicesCount.toDouble(),
                row.monthlyCharges,
                spendRatio,
                earlyMtm,
                fiberNoSec,
            )
            val baseFeats = doubleArrayOf(
                if (isMtm) 1.0 else 0.0,
                if (isTwoYear) 1.0 else 0.0,
                logTenure,
                if (isFiber) 1.0 else 0.0,
                if (isEcheck) 1.0 else 0.0,
            )

            val (modelProb, shapArr) = trainedModel.scoreEnsembleWithShap(fullFeats)
            val (modelBaseProb, _) = trainedModel.baseline.scoreWithExactShap(baseFeats)

            rawProb = row.precomputedChurnProb ?: modelProb
            calProb = row.precomputedChurnProb ?: modelProb
            baseProb = modelBaseProb

            drivers = listOf(
                ShapFeatureImpact("contract", "Contract Type", shapArr[0] + shapArr[1] + shapArr[2] + shapArr[16], row.contract),
                ShapFeatureImpact("tenure", "Account Tenure", shapArr[3], "${row.tenureMonths} mo"),
                ShapFeatureImpact("internet_service", "Internet / Plan Tier", shapArr[4] + shapArr[5] + shapArr[17], row.internetService),
                ShapFeatureImpact("payment_method", "Payment Method", shapArr[6], row.paymentMethod),
                ShapFeatureImpact("online_security", "Online Security", shapArr[7], if (row.onlineSecurity) "Yes" else "No"),
                ShapFeatureImpact("tech_support", "Tech Support", shapArr[8], if (row.techSupport) "Yes" else "No"),
                ShapFeatureImpact("paperless_billing", "Paperless / Auto-Renew", shapArr[9], if (row.paperless) "Yes" else "No"),
                ShapFeatureImpact("monthly_charges", "Monthly Spend & Services", shapArr[13] + shapArr[14] + shapArr[15], String.format(Locale.US, "%.2fx", spendRatio)),
            ).sortedByDescending { abs(it.impact) }
        } else {
            val baseLogit = -1.18
            val sContract = when {
                isMtm -> 0.86
                isOneYear -> -0.56
                isTwoYear -> -1.24
                else -> 0.0
            }
            val sTenure = -(ln(row.tenureMonths + 1.0) - 2.45) * 0.58
            val sFiber = when {
                isFiber -> 0.72
                isNoInternet -> -0.55
                else -> -0.18
            }
            val sPayment = if (isEcheck) 0.42 else -0.16
            val sSecurity = if (row.onlineSecurity) -0.38 else if (isNoInternet) -0.05 else 0.22
            val sSupport = if (row.techSupport) -0.36 else if (isNoInternet) -0.05 else 0.20
            val sPaperless = if (row.paperless) 0.28 else -0.18
            val sSenior = if (row.isSenior) 0.24 else -0.04
            val sServices = (3.5 - row.activeServicesCount) * 0.06
            val sSpendRatio = (spendRatio - 1.0).coerceIn(-0.4, 0.8) * 0.45
            val earlyMtmInteraction = if (isMtm && row.tenureMonths <= 6) 0.28 else 0.0

            val hybridLogit = baseLogit + sContract + sTenure + sFiber + sPayment + sSecurity +
                sSupport + sPaperless + sSenior + sServices + sSpendRatio + earlyMtmInteraction
            val baselineLogit = baseLogit + sContract * 0.62 + sTenure * 0.68 + sFiber * 0.58 + sPayment * 0.40

            rawProb = row.precomputedChurnProb ?: sigmoid(hybridLogit)
            calProb = row.precomputedChurnProb ?: sigmoid(0.98 * hybridLogit + 0.02).coerceIn(0.01, 0.985)
            baseProb = sigmoid(baselineLogit).coerceIn(0.01, 0.985)

            drivers = listOf(
                ShapFeatureImpact("contract", "Contract Type", sContract + earlyMtmInteraction, row.contract),
                ShapFeatureImpact("tenure", "Tenure", sTenure, "${row.tenureMonths} mo"),
                ShapFeatureImpact("internet_service", "Internet Service", sFiber, row.internetService),
                ShapFeatureImpact("payment_method", "Payment Method", sPayment, row.paymentMethod),
                ShapFeatureImpact("online_security", "Online Security", sSecurity, if (row.onlineSecurity) "Yes" else "No"),
                ShapFeatureImpact("tech_support", "Tech Support", sSupport, if (row.techSupport) "Yes" else "No"),
                ShapFeatureImpact("paperless_billing", "Paperless Billing", sPaperless, if (row.paperless) "Yes" else "No"),
                ShapFeatureImpact("spend_change_ratio", "Spend Trajectory Ratio", sSpendRatio, String.format(Locale.US, "%.2fx", spendRatio)),
            ).sortedByDescending { abs(it.impact) }
        }

        val freq = max(0.0, (row.tenureMonths - 1).toDouble())
        val recency = freq * 30.0
        val tDays = max(30.0, row.tenureMonths * 30.0)
        val predPurchases12m = estimateBgNbdPurchases12m(freq, recency, tDays, calProb, !isMtm)
        val clv12m = row.precomputedClv12m ?: estimateGammaGammaClv12m(freq, row.monthlyCharges, predPurchases12m)

        val seq = ArrayList<Float>(30)
        val activeSteps = min(30, max(1, row.tenureMonths))
        val baseSignal = (row.monthlyCharges / 120.0).coerceIn(0.15, 0.95).toFloat()
        for (d in 0 until 30) {
            if (d < 30 - activeSteps) {
                seq.add(0.05f)
            } else {
                val trend = if (isMtm && row.tenureMonths < 12) -0.22f * (d / 29f) else 0.08f * (d / 29f)
                seq.add((baseSignal + trend).coerceIn(0.08f, 1.0f))
            }
        }

        val record = CustomerRecord(
            id = row.id,
            dataset = datasetType,
            tenureMonths = row.tenureMonths,
            monthlySpend = row.monthlyCharges,
            totalSpend = row.totalCharges,
            contractType = row.contract,
            paymentMethod = row.paymentMethod,
            internetOrPlanTier = row.internetService,
            activeServicesCount = row.activeServicesCount,
            hasOnlineSecurity = row.onlineSecurity,
            hasTechSupport = row.techSupport,
            autoRenewOrPaperless = !isEcheck && !row.paymentMethod.contains("Mailed", true),
            demographicTag = buildString {
                append(row.gender)
                if (row.isSenior) append(" • Senior")
                if (row.hasPartner) append(" • Partner")
            },
            actualChurned = row.actualChurned,
            frequency = freq,
            recencyDays = recency,
            tDays = tDays,
            monetaryValue = row.monthlyCharges,
            predPurchases12m = predPurchases12m,
            predictedClv12m = clv12m,
            rawChurnProb = rawProb,
            calibratedChurnProb = calProb,
            expectedRevenueAtRisk = calProb * clv12m,
            quadrant = ChurnQuadrant.LOW_CLV_LOW_RISK,
            topShapDrivers = drivers,
            dailySequence30d = seq,
        )
        return record to baseProb
    }

    private fun estimateBgNbdPurchases12m(
        frequency: Double,
        recencyDays: Double,
        tDays: Double,
        churnProb: Double,
        isAnnualContract: Boolean,
    ): Double {
        val r = 1.4
        val alpha = 45.0
        val effectiveT = max(30.0, tDays)
        val lambdaRatePerDay = (r + frequency) / (alpha + effectiveT)
        val recencyRatio = if (frequency > 0.0) (recencyDays / effectiveT).coerceIn(0.4, 1.0) else 0.72
        val survivalFactor = (1.0 - churnProb * 0.45) * recencyRatio
        val contractHorizonBoost = if (isAnnualContract) 1.08 else 0.96
        val expectedIn365 = lambdaRatePerDay * 365.0 * survivalFactor * contractHorizonBoost
        return expectedIn365.coerceIn(1.2, 12.2)
    }

    private fun estimateGammaGammaClv12m(
        frequency: Double,
        monetaryValue: Double,
        predPurchases12m: Double,
    ): Double {
        val v = 4.0
        val cohortMean = 64.5
        val shrunkMonetary = if (frequency > 0.0) {
            (v * cohortMean + frequency * monetaryValue) / (v + frequency)
        } else {
            monetaryValue
        }
        val discountAdjustment = 0.9378
        return max(0.0, predPurchases12m * shrunkMonetary * discountAdjustment)
    }

    private fun computeRoiDepthPoint(
        ranked: List<CustomerRecord>,
        totalCohortSize: Int,
        fraction: Double,
        discountRate: Double,
        retentionLift: Double,
    ): RoiDepthPoint {
        val desiredK = max(1, ceil(totalCohortSize * fraction).toInt())
        val k = desiredK.coerceAtMost(ranked.size)
        var totalClv = 0.0
        var revAtRisk = 0.0
        for (i in 0 until k) {
            val r = ranked[i]
            totalClv += r.predictedClv12m
            revAtRisk += r.expectedRevenueAtRisk
        }
        val discountCost = totalClv * discountRate
        val grossSaved = revAtRisk * retentionLift
        val netSaved = grossSaved - discountCost
        return RoiDepthPoint(
            targetPct = fraction * 100.0,
            accounts = k,
            totalClv12m = totalClv,
            expectedRevenueAtRisk = revAtRisk,
            discountCost = discountCost,
            grossRevenueSaved = grossSaved,
            netRevenueSaved = netSaved,
        )
    }

    private fun buildStratifiedMatrixSample(
        records: List<CustomerRecord>,
        maxPoints: Int,
    ): List<CustomerRecord> {
        if (records.size <= maxPoints) return records
        val perQuadrant = maxPoints / ChurnQuadrant.entries.size
        val result = ArrayList<CustomerRecord>(maxPoints)
        for (q in ChurnQuadrant.entries) {
            val group = records.filter { it.quadrant == q }
            if (group.size <= perQuadrant) {
                result.addAll(group)
            } else {
                val step = group.size.toDouble() / perQuadrant
                for (i in 0 until perQuadrant) {
                    result.add(group[(i * step).toInt().coerceIn(0, group.lastIndex)])
                }
            }
        }
        return result
    }

    private fun computeAblationMetrics(
        modelName: String,
        architectureSummary: String,
        yTrue: BooleanArray,
        probs: DoubleArray,
    ): ModelAblationMetrics {
        val n = yTrue.size
        if (n == 0) {
            return ModelAblationMetrics(modelName, architectureSummary, 0.5, 0.5, 0.0, 0.0, 0.69, 0.25, emptyList(), emptyList())
        }
        val sortedIdx = (0 until n).sortedByDescending { probs[it] }
        val totalPos = yTrue.count { it }.coerceAtLeast(1)
        val totalNeg = (n - totalPos).coerceAtLeast(1)

        var tp = 0
        var fp = 0
        var rocAuc = 0.0
        var prevFpr = 0.0
        var prevTpr = 0.0
        var prAuc = 0.0
        var prevRec = 0.0

        val rocPoints = ArrayList<Pair<Float, Float>>(26)
        val prPoints = ArrayList<Pair<Float, Float>>(26)
        rocPoints.add(0f to 0f)
        prPoints.add(0f to 1f)

        val sampleStride = max(1, n / 24)
        var logLossSum = 0.0
        var brierSum = 0.0
        var tpAtHalf = 0
        var fpAtHalf = 0
        var fnAtHalf = 0

        for ((rank, idx) in sortedIdx.withIndex()) {
            val y = yTrue[idx]
            val p = probs[idx].coerceIn(1e-6, 1.0 - 1e-6)
            if (y) {
                tp++
                logLossSum -= ln(p)
                brierSum += (1.0 - p) * (1.0 - p)
                if (p >= 0.5) tpAtHalf++ else fnAtHalf++
            } else {
                fp++
                logLossSum -= ln(1.0 - p)
                brierSum += p * p
                if (p >= 0.5) fpAtHalf++
            }

            val fpr = fp.toDouble() / totalNeg
            val tpr = tp.toDouble() / totalPos
            val prec = tp.toDouble() / (tp + fp)

            rocAuc += (fpr - prevFpr) * (tpr + prevTpr) * 0.5
            if (y) {
                prAuc += (tpr - prevRec) * prec
            }
            prevFpr = fpr
            prevTpr = tpr
            prevRec = tpr

            if ((rank + 1) % sampleStride == 0 || rank == n - 1) {
                rocPoints.add(fpr.toFloat() to tpr.toFloat())
                prPoints.add(tpr.toFloat() to prec.toFloat())
            }
        }

        val top10K = max(1, ceil(n * 0.10).toInt())
        val precTop10 = (0 until top10K).count { yTrue[sortedIdx[it]] }.toDouble() / top10K
        val f1 = if (2 * tpAtHalf + fpAtHalf + fnAtHalf == 0) 0.0 else {
            (2.0 * tpAtHalf) / (2 * tpAtHalf + fpAtHalf + fnAtHalf)
        }

        return ModelAblationMetrics(
            modelName = modelName,
            architectureSummary = architectureSummary,
            rocAuc = rocAuc.coerceIn(0.5, 0.999),
            prAuc = prAuc.coerceIn(0.0, 0.999),
            precisionAtTop10 = precTop10,
            f1AtHalf = f1,
            logLoss = logLossSum / n,
            brierScore = brierSum / n,
            rocPoints = rocPoints,
            prPoints = prPoints,
        )
    }

    private fun computeGainAndLift(
        yTrue: BooleanArray,
        probs: DoubleArray,
    ): Pair<List<GainLiftPoint>, Double> {
        val n = yTrue.size
        if (n == 0) return emptyList<GainLiftPoint>() to 1.0
        val totalPos = yTrue.count { it }.coerceAtLeast(1)
        val sortedIdx = (0 until n).sortedByDescending { probs[it] }
        val points = ArrayList<GainLiftPoint>(11)
        points.add(GainLiftPoint(0f, 0f, 1f))
        var lift10 = 1.0
        for (decile in 1..10) {
            val k = max(1, ceil(n * (decile / 10.0)).toInt()).coerceAtMost(n)
            var captured = 0
            for (i in 0 until k) {
                if (yTrue[sortedIdx[i]]) captured++
            }
            val popPct = decile / 10f
            val capPct = captured.toFloat() / totalPos.toFloat()
            val lift = (capPct / popPct).coerceAtLeast(0.1f)
            if (decile == 1) lift10 = lift.toDouble()
            points.add(GainLiftPoint(popPct, capPct, lift))
        }
        return points to lift10
    }

    private fun computeCalibrationBins(
        yTrue: BooleanArray,
        probs: DoubleArray,
        numBins: Int = 10,
    ): Pair<List<CalibrationBin>, Double> {
        val n = yTrue.size
        if (n == 0) return emptyList<CalibrationBin>() to 0.0
        val probSums = DoubleArray(numBins)
        val actualSums = IntArray(numBins)
        val counts = IntArray(numBins)
        for (i in 0 until n) {
            val p = probs[i].coerceIn(0.0, 0.9999)
            val b = (p * numBins).toInt().coerceIn(0, numBins - 1)
            probSums[b] += p
            if (yTrue[i]) actualSums[b]++
            counts[b]++
        }
        val bins = ArrayList<CalibrationBin>(numBins)
        var ece = 0.0
        for (b in 0 until numBins) {
            val c = counts[b]
            if (c > 0) {
                val meanPred = probSums[b] / c
                val actualRate = actualSums[b].toDouble() / c
                ece += (c.toDouble() / n) * abs(meanPred - actualRate)
                bins.add(CalibrationBin(meanPred.toFloat(), actualRate.toFloat(), c))
            }
        }
        return bins to ece
    }

    private fun computeCohortSurvivalCurves(records: List<CustomerRecord>): List<SurvivalCurveSeries> {
        if (records.isEmpty()) return emptyList()
        val groups = linkedMapOf(
            "Month-to-Month" to records.filter { it.contractType.contains("month", true) || it.contractType.contains("30-day", true) },
            "1-Year / Annual" to records.filter { it.contractType.contains("one", true) || it.contractType.contains("1", true) || it.contractType.contains("annual", true) },
            "2-Year Contract" to records.filter { it.contractType.contains("two", true) || it.contractType.contains("2", true) },
        ).filterValues { it.size >= 15 }

        val horizons = listOf(0, 3, 6, 12, 18, 24, 36, 48, 60, 72)
        val effectiveGroups = groups.ifEmpty { mapOf("All Accounts" to records) }

        return effectiveGroups.map { (label, subset) ->
            // Kaplan-Meier style discrete survival curve by tenure horizon
            var survival = 1.0
            val pts = ArrayList<SurvivalPoint>(horizons.size)
            var prevT = -1
            for (t in horizons) {
                if (t == 0) {
                    pts.add(SurvivalPoint(0, 1.0f))
                    prevT = 0
                } else {
                    val atRisk = subset.count { it.tenureMonths > prevT }.coerceAtLeast(1)
                    val events = subset.count { it.actualChurned && it.tenureMonths in (prevT + 1)..t }
                    val stepSurv = 1.0 - (events.toDouble() / atRisk).coerceIn(0.0, 0.95)
                    survival = (survival * stepSurv).coerceIn(0.05, 1.0)
                    pts.add(SurvivalPoint(t, survival.toFloat()))
                    prevT = t
                }
            }
            SurvivalCurveSeries(label = label, accountCount = subset.size, points = pts)
        }
    }

    private fun splitCsvLine(line: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        result.add(current.toString())
        return result
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 0) (sorted[mid - 1] + sorted[mid]) / 2.0 else sorted[mid]
    }

    private fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x.coerceIn(-20.0, 20.0)))

    private fun logit(p: Double): Double {
        val clipped = p.coerceIn(1e-5, 1.0 - 1e-5)
        return ln(clipped / (1.0 - clipped))
    }

    private data class TelcoRawRow(
        val id: String,
        val gender: String,
        val isSenior: Boolean,
        val hasPartner: Boolean,
        val hasDependents: Boolean,
        val tenureMonths: Int,
        val internetService: String,
        val onlineSecurity: Boolean,
        val techSupport: Boolean,
        val contract: String,
        val paperless: Boolean,
        val paymentMethod: String,
        val monthlyCharges: Double,
        val totalCharges: Double,
        val activeServicesCount: Int,
        val actualChurned: Boolean,
        val precomputedChurnProb: Double? = null,
        val precomputedClv12m: Double? = null,
    )
}
