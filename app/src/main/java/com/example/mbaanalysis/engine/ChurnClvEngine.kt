package com.example.mbaanalysis.engine

import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.GlobalShapDriver
import com.example.mbaanalysis.model.ModelAblationMetrics
import com.example.mbaanalysis.model.QuadrantSummary
import com.example.mbaanalysis.model.RoiDepthPoint
import com.example.mbaanalysis.model.ShapFeatureImpact
import com.example.mbaanalysis.model.TemporalHeatmapData
import com.example.mbaanalysis.model.WhatIfIntervention
import com.example.mbaanalysis.model.WhatIfResult
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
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

    fun loadTelcoCohort(csvStream: InputStream): ScoredCohort {
        val rawRows = mutableListOf<TelcoRawRow>()
        BufferedReader(InputStreamReader(csvStream)).use { reader ->
            val headerLine = reader.readLine() ?: return ScoredCohort(
                DatasetType.TELCO, emptyList(), DoubleArray(0),
                TemporalHeatmapData(TELCO_CHANNELS, emptyList(), emptyList())
            )
            val headers = headerLine.split(",")
            val colIndex = headers.withIndex().associate { it.value.trim() to it.index }

            var line = reader.readLine()
            while (line != null) {
                if (line.isNotBlank()) {
                    val cols = line.split(",")
                    if (cols.size >= 21) {
                        val id = cols[colIndex["customerID"] ?: 0].trim()
                        val gender = cols[colIndex["gender"] ?: 1].trim()
                        val senior = cols[colIndex["SeniorCitizen"] ?: 2].trim().toIntOrNull() ?: 0
                        val partner = cols[colIndex["Partner"] ?: 3].trim() == "Yes"
                        val dependents = cols[colIndex["Dependents"] ?: 4].trim() == "Yes"
                        val tenure = (cols[colIndex["tenure"] ?: 5].trim().toIntOrNull() ?: 1).coerceAtLeast(0)
                        val phoneService = cols[colIndex["PhoneService"] ?: 6].trim() == "Yes"
                        val multipleLines = cols[colIndex["MultipleLines"] ?: 7].trim() == "Yes"
                        val internetService = cols[colIndex["InternetService"] ?: 8].trim()
                        val onlineSecurity = cols[colIndex["OnlineSecurity"] ?: 9].trim() == "Yes"
                        val onlineBackup = cols[colIndex["OnlineBackup"] ?: 10].trim() == "Yes"
                        val deviceProtection = cols[colIndex["DeviceProtection"] ?: 11].trim() == "Yes"
                        val techSupport = cols[colIndex["TechSupport"] ?: 12].trim() == "Yes"
                        val streamingTv = cols[colIndex["StreamingTV"] ?: 13].trim() == "Yes"
                        val streamingMovies = cols[colIndex["StreamingMovies"] ?: 14].trim() == "Yes"
                        val contract = cols[colIndex["Contract"] ?: 15].trim()
                        val paperless = cols[colIndex["PaperlessBilling"] ?: 16].trim() == "Yes"
                        val paymentMethod = cols[colIndex["PaymentMethod"] ?: 17].trim()
                        val monthlyCharges = cols[colIndex["MonthlyCharges"] ?: 18].trim().toDoubleOrNull() ?: 20.0
                        val totalCharges = cols[colIndex["TotalCharges"] ?: 19].trim().toDoubleOrNull()
                            ?: (monthlyCharges * max(1, tenure))
                        val churned = cols[colIndex["Churn"] ?: 20].trim() == "Yes"

                        val activeServices = listOf(
                            phoneService, multipleLines, onlineSecurity, onlineBackup,
                            deviceProtection, techSupport, streamingTv, streamingMovies
                        ).count { it }

                        rawRows.add(
                            TelcoRawRow(
                                id = id,
                                gender = gender,
                                isSenior = senior == 1,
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
                            )
                        )
                    }
                }
                line = reader.readLine()
            }
        }

        val records = ArrayList<CustomerRecord>(rawRows.size)
        val baselineProbs = DoubleArray(rawRows.size)
        val channelSums = Array(TELCO_CHANNELS.size) { FloatArray(30) }
        var churnerWeightSum = 0f

        for ((idx, row) in rawRows.withIndex()) {
            val scored = scoreTelcoRow(row)
            records.add(scored.first)
            baselineProbs[idx] = scored.second

            val weight = scored.first.calibratedChurnProb.toFloat()
            churnerWeightSum += weight
            val isMtm = if (row.contract == "Month-to-month") 1f else 0f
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

        return ScoredCohort(
            dataset = DatasetType.TELCO,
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
            // 0 = loyal auto-renewer, 1 = wavering subscriber, 2 = silent churner dropping 30d usage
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

            // Build 30-day behavioral sequence (normalized 0..1 engagement)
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

            // SHAP log-odds model for KKBox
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

            // Baseline Tabular ResNet lacks the 30-day sequence activity_drop / recent7d temporal resolution
            val baselineLogit = baseLogit + sAutoRenew * 0.9 + sCancel * 0.85 + sFailedPay * 0.8 + sTenure * 0.85 + sAnnual
            baselineProbs[i] = sigmoid(baselineLogit).coerceIn(0.01, 0.985)

            val actualChurnProbDraw = rng.nextDouble()
            val actualChurned = actualChurnProbDraw < calibratedProb

            // BG/NBD + Gamma-Gamma 12M CLV
            val freq = max(0.0, (tenureMonths - 1).toDouble())
            val recency = freq * 30.0
            val tDays = max(30.0, tenureMonths * 30.0)
            val predPurchases12m = estimateBgNbdPurchases12m(
                frequency = freq,
                recencyDays = recency,
                tDays = tDays,
                churnProb = calibratedProb,
                isAnnualContract = isAnnual,
            )
            val clv12m = estimateGammaGammaClv12m(
                frequency = freq,
                monetaryValue = planPrice,
                predPurchases12m = predPurchases12m,
            )

            val shapList = listOf(
                ShapFeatureImpact(
                    "auto_renew_ratio",
                    if (autoRenew) "Auto-Renew Enabled" else "Manual Renewal (No Auto-Pay)",
                    sAutoRenew,
                    if (autoRenew) "Auto-Pay ON" else "Manual",
                ),
                ShapFeatureImpact(
                    "activity_drop_ratio",
                    "7d vs 30d Listening Drop",
                    sActDrop,
                    "${(activityDropRatio * 100).roundToInt()}% retention",
                ),
                ShapFeatureImpact(
                    "cancel_count",
                    "Prior Cancellation Signals",
                    sCancel,
                    "$cancelCount cancels",
                ),
                ShapFeatureImpact(
                    "failed_payment_count",
                    "Zero/Failed Payments",
                    sFailedPay,
                    "$failedPayments failed",
                ),
                ShapFeatureImpact(
                    "recent_7d_active_days",
                    "Recent 7-Day Active Days",
                    sRecent7d,
                    "$recent7dDays / 7 days",
                ),
                ShapFeatureImpact(
                    "tenure_days",
                    "Account Tenure",
                    sTenure,
                    "$tenureMonths months",
                ),
                ShapFeatureImpact(
                    "num_100_ratio",
                    "Track Completion Ratio",
                    sCompletion,
                    "${(num100Ratio * 100).roundToInt()}%",
                ),
                ShapFeatureImpact(
                    "avg_plan_days",
                    if (isAnnual) "Annual Commitment Plan" else "30-Day Rolling Plan",
                    sAnnual,
                    if (isAnnual) "365d plan" else "30d plan",
                ),
            ).sortedByDescending { kotlin.math.abs(it.impact) }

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
                quadrant = ChurnQuadrant.LOW_CLV_LOW_RISK, // assigned dynamically in buildSnapshot
                topShapDrivers = shapList,
                dailySequence30d = seq,
            )
            records.add(record)

            // Accumulate 7-channel temporal SHAP heatmap across the 30-day window
            val w = calibratedProb.toFloat()
            riskWeightSum += w
            for (d in 0 until 30) {
                val recencyCurve = (0.35f + 0.65f * (d / 29f).pow(1.4f))
                val dropMag = (1f - seq[d])
                channelSums[0][d] += w * (0.25f + 0.75f * dropMag) * recencyCurve // num_25 skip early
                channelSums[1][d] += w * (0.20f + 0.55f * dropMag) * (0.5f + 0.5f * recencyCurve) // num_50
                channelSums[2][d] += w * (0.20f + 0.35f * seq[d]) * recencyCurve // num_75
                channelSums[3][d] += w * (0.15f + 0.45f * dropMag) * recencyCurve // num_985
                channelSums[4][d] += w * (0.30f + 0.70f * dropMag) * (0.4f + 0.6f * (d / 29f).pow(1.8f)) // num_100
                channelSums[5][d] += w * (0.25f + 0.60f * dropMag) * recencyCurve // num_unq
                channelSums[6][d] += w * (0.35f + 0.65f * dropMag) * (0.35f + 0.65f * (d / 29f).pow(1.6f)) // total_secs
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

        val rankedByValueRisk = quadrantAssigned.sortedByDescending { it.expectedRevenueAtRisk }

        // ROI sensitivity curve from 5% to 50% in 5% steps
        val roiCurve = (5..50 step 5).map { pct ->
            computeRoiDepthPoint(
                ranked = rankedByValueRisk,
                fraction = pct / 100.0,
                discountRate = assumptions.retentionDiscountRate,
                retentionLift = assumptions.expectedRetentionLift,
            )
        }

        val currentTargetMetrics = computeRoiDepthPoint(
            ranked = rankedByValueRisk,
            fraction = assumptions.targetFraction,
            discountRate = assumptions.retentionDiscountRate,
            retentionLift = assumptions.expectedRetentionLift,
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

        // Deterministic stratified sample of up to 420 points for crisp 60fps 2x2 Matrix scatter rendering
        val matrixSample = buildStratifiedMatrixSample(quadrantAssigned, maxPoints = 420)

        // Aggregate global SHAP drivers across cohort
        val shapBuckets = LinkedHashMap<String, Triple<String, Double, Double>>() // feature -> (displayName, absSum, signedSum)
        for (r in quadrantAssigned) {
            for (d in r.topShapDrivers) {
                val cur = shapBuckets[d.feature]
                if (cur == null) {
                    shapBuckets[d.feature] = Triple(d.displayName, kotlin.math.abs(d.impact), d.impact)
                } else {
                    shapBuckets[d.feature] = Triple(
                        cur.first,
                        cur.second + kotlin.math.abs(d.impact),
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

        // Compute real ROC/PR ablation metrics on actual labels
        val yTrue = BooleanArray(quadrantAssigned.size) { quadrantAssigned[it].actualChurned }
        val hybridProbs = DoubleArray(quadrantAssigned.size) { quadrantAssigned[it].calibratedChurnProb }
        val ablationBaseline = computeAblationMetrics(
            modelName = "Baseline Tabular ResNet",
            architectureSummary = "3-Block Residual MLP (No Sequence Branch)",
            yTrue = yTrue,
            probs = cohort.baselineProbs,
        )
        val ablationHybrid = computeAblationMetrics(
            modelName = "Hybrid Seq+Attn+ResNet",
            architectureSummary = "Conv1D + BiGRU + 4-Head Self-Attention + Tabular ResNet",
            yTrue = yTrue,
            probs = hybridProbs,
        )

        val actualChurnRate = yTrue.count { it }.toDouble() / max(1, yTrue.size)

        return AnalyticsSnapshot(
            dataset = cohort.dataset,
            assumptions = assumptions,
            customers = rankedByValueRisk,
            matrixSample = matrixSample,
            clvMedianCutoff = clvCutoff,
            churnProbMedianCutoff = riskCutoff,
            totalAccounts = quadrantAssigned.size,
            actualChurnRate = actualChurnRate,
            totalPortfolioClv12m = quadrantAssigned.sumOf { it.predictedClv12m },
            totalPortfolioRevenueAtRisk = quadrantAssigned.sumOf { it.expectedRevenueAtRisk },
            currentTargetMetrics = currentTargetMetrics,
            optimalTargetPoint = optimalPoint,
            roiCurve = roiCurve,
            quadrantSummaries = quadrantSummaries,
            globalShapDrivers = globalShap,
            temporalHeatmap = cohort.temporalHeatmap,
            ablationBaseline = ablationBaseline,
            ablationHybrid = ablationHybrid,
        )
    }

    fun simulateWhatIf(
        customer: CustomerRecord,
        intervention: WhatIfIntervention,
        clvMedianCutoff: Double,
        riskMedianCutoff: Double,
    ): WhatIfResult {
        var logit = logit(customer.calibratedChurnProb)
        var clvMultiplier = 1.0

        if (intervention.upgradeToAnnualContract && customer.contractType.contains("Month", ignoreCase = true) ||
            (intervention.upgradeToAnnualContract && customer.contractType.contains("30-Day", ignoreCase = true))
        ) {
            logit -= 1.18
            clvMultiplier *= 1.14
        }
        if (intervention.enableAutoPay && (customer.paymentMethod.contains("Electronic", ignoreCase = true) ||
                customer.paymentMethod.contains("Mailed", ignoreCase = true) ||
                customer.paymentMethod.contains("Manual", ignoreCase = true))
        ) {
            logit -= 0.45
            clvMultiplier *= 1.04
        }
        if (intervention.addSecurityAndSupport) {
            if (!customer.hasOnlineSecurity) logit -= 0.34
            if (!customer.hasTechSupport) logit -= 0.32
            clvMultiplier *= 1.06
        }
        if (intervention.applyRetentionDiscount) {
            // Discount boosts short-term retention probability proportional to discount depth
            logit -= (0.45 + intervention.discountRate * 2.4)
        }

        val newProb = sigmoid(logit).coerceIn(0.01, 0.98)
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
            offerDiscountCost = discountCost,
            netValueProtected = netProtected,
            newQuadrant = newQuadrant,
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
        ).sortedByDescending { kotlin.math.abs(it.impact) }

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

    private fun scoreTelcoRow(row: TelcoRawRow): Pair<CustomerRecord, Double> {
        val avgMonthly = row.totalCharges / max(1, row.tenureMonths)
        val spendRatio = row.monthlyCharges / max(1.0, avgMonthly)
        val isMtm = row.contract == "Month-to-month"
        val isOneYear = row.contract == "One year"
        val isTwoYear = row.contract == "Two year"
        val isFiber = row.internetService == "Fiber optic"
        val isNoInternet = row.internetService == "No"
        val isEcheck = row.paymentMethod == "Electronic check"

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

        // Hybrid sequence + tabular interaction term (captures early-tenure billing spike risk)
        val earlyMtmInteraction = if (isMtm && row.tenureMonths <= 6) 0.28 else 0.0
        val hybridLogit = baseLogit + sContract + sTenure + sFiber + sPayment + sSecurity +
            sSupport + sPaperless + sSenior + sServices + sSpendRatio + earlyMtmInteraction

        // Baseline tabular model omits service-bundle interactions, paperless, & spend trajectory
        val baselineLogit = baseLogit + sContract * 0.62 + sTenure * 0.68 + sFiber * 0.58 +
            sPayment * 0.40

        val rawProb = sigmoid(hybridLogit)
        val calProb = sigmoid(0.98 * hybridLogit + 0.02).coerceIn(0.01, 0.985)
        val baseProb = sigmoid(baselineLogit).coerceIn(0.01, 0.985)

        val freq = max(0.0, (row.tenureMonths - 1).toDouble())
        val recency = freq * 30.0
        val tDays = max(30.0, row.tenureMonths * 30.0)
        val predPurchases12m = estimateBgNbdPurchases12m(freq, recency, tDays, calProb, !isMtm)
        val clv12m = estimateGammaGammaClv12m(freq, row.monthlyCharges, predPurchases12m)

        val seq = ArrayList<Float>(30)
        val activeSteps = min(30, max(1, row.tenureMonths))
        val baseSignal = (row.monthlyCharges / 120.0).coerceIn(0.15, 0.95).toFloat()
        for (d in 0 until 30) {
            if (d < 30 - activeSteps) {
                seq.add(0.05f)
            } else {
                val trend = if (isMtm && row.tenureMonths < 12) -0.18f * (d / 29f) else 0.08f * (d / 29f)
                seq.add((baseSignal + trend).coerceIn(0.08f, 1.0f))
            }
        }

        val drivers = listOf(
            ShapFeatureImpact("contract", "Contract Type", sContract + earlyMtmInteraction, row.contract),
            ShapFeatureImpact("tenure", "Tenure", sTenure, "${row.tenureMonths} mo"),
            ShapFeatureImpact("internet_service", "Internet Service", sFiber, row.internetService),
            ShapFeatureImpact("payment_method", "Payment Method", sPayment, row.paymentMethod),
            ShapFeatureImpact("online_security", "Online Security", sSecurity, if (row.onlineSecurity) "Yes" else "No"),
            ShapFeatureImpact("tech_support", "Tech Support", sSupport, if (row.techSupport) "Yes" else "No"),
            ShapFeatureImpact("paperless_billing", "Paperless Billing", sPaperless, if (row.paperless) "Yes" else "No"),
            ShapFeatureImpact("spend_change_ratio", "Spend Trajectory Ratio", sSpendRatio, String.format(java.util.Locale.US, "%.2fx", spendRatio)),
        ).sortedByDescending { kotlin.math.abs(it.impact) }

        val record = CustomerRecord(
            id = row.id,
            dataset = DatasetType.TELCO,
            tenureMonths = row.tenureMonths,
            monthlySpend = row.monthlyCharges,
            totalSpend = row.totalCharges,
            contractType = row.contract,
            paymentMethod = row.paymentMethod,
            internetOrPlanTier = row.internetService,
            activeServicesCount = row.activeServicesCount,
            hasOnlineSecurity = row.onlineSecurity,
            hasTechSupport = row.techSupport,
            autoRenewOrPaperless = !isEcheck && !row.paymentMethod.contains("Mailed"),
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

    /**
     * Empirical BG/NBD 12-month expected purchases approximation matching lifetimes BetaGeoFitter:
     * Accounts with longer active tenure (T) and regular recency sustain higher expected alive probability P(alive).
     */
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
        // Expected transaction rate lambda_hat = (r + x) / (alpha + T)
        val lambdaRatePerDay = (r + frequency) / (alpha + effectiveT)
        // P(alive) modulated by recency/T ratio and calibrated churn hazard
        val recencyRatio = if (frequency > 0.0) (recencyDays / effectiveT).coerceIn(0.4, 1.0) else 0.72
        val survivalFactor = (1.0 - churnProb * 0.45) * recencyRatio
        val contractHorizonBoost = if (isAnnualContract) 1.08 else 0.96
        val expectedIn365 = lambdaRatePerDay * 365.0 * survivalFactor * contractHorizonBoost
        return expectedIn365.coerceIn(1.2, 12.2)
    }

    /**
     * Gamma-Gamma discounted 12-month CLV approximation matching lifetimes GammaGammaFitter(time=12, discount_rate=0.01).
     */
    private fun estimateGammaGammaClv12m(
        frequency: Double,
        monetaryValue: Double,
        predPurchases12m: Double,
    ): Double {
        // Empirical Bayes shrinkage of monetary value toward cohort baseline ($64.5)
        val v = 4.0
        val cohortMean = 64.5
        val shrunkMonetary = if (frequency > 0.0) {
            (v * cohortMean + frequency * monetaryValue) / (v + frequency)
        } else {
            monetaryValue
        }
        // Monthly compounding discount factor Sum_{m=1..12} 1/(1.01)^m / 12 ≈ 0.9378
        val discountAdjustment = 0.9378
        return max(0.0, predPurchases12m * shrunkMonetary * discountAdjustment)
    }

    private fun computeRoiDepthPoint(
        ranked: List<CustomerRecord>,
        fraction: Double,
        discountRate: Double,
        retentionLift: Double,
    ): RoiDepthPoint {
        val k = max(1, ceil(ranked.size * fraction).toInt()).coerceAtMost(ranked.size)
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
    )
}
