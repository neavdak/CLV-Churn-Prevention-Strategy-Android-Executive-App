package com.example.mbaanalysis

import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.ExecutiveCopilotEngine
import com.example.mbaanalysis.engine.TrainedModelScorer
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.ContractCounterfactual
import com.example.mbaanalysis.model.CsvColumnMapping
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.OutreachChannel
import com.example.mbaanalysis.model.TargetSegmentScope
import com.example.mbaanalysis.model.WhatIfIntervention
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class ChurnClvEngineTest {

    private fun loadAssetFile(name: String): File = listOf(
        File("src/main/assets/$name"),
        File("app/src/main/assets/$name"),
    ).first { it.exists() }

    @Test
    fun telcoCsvWithTrainedModel_scoresAll7043AccountsAndBeatsBaseline() {
        val model = loadAssetFile("telco_trained_model.json").inputStream().use {
            TrainedModelScorer.fromJsonStream(it)
        }
        assertTrue(model.metadata.isTrainedWeights)
        assertTrue(model.metadata.holdoutHybridRocAuc > 0.85)
        assertTrue(model.metadata.mlpHoldoutRocAuc > 0.85)

        val cohort = loadAssetFile("telco_customer_churn.csv").inputStream().use {
            ChurnClvEngine.loadTelcoCohort(it, model)
        }
        assertEquals(7043, cohort.records.size)

        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        assertEquals(7043, snapshot.totalAccounts)
        assertTrue("Expected ROC-AUC > 0.83, got ${snapshot.ablationHybrid.rocAuc}", snapshot.ablationHybrid.rocAuc > 0.83)
        assertTrue(
            "Trained Hybrid ROC-AUC (${snapshot.ablationHybrid.rocAuc}) should exceed Baseline (${snapshot.ablationBaseline.rocAuc})",
            snapshot.ablationHybrid.rocAuc > snapshot.ablationBaseline.rocAuc,
        )
        assertEquals(10, snapshot.roiCurve.size)
        assertTrue(snapshot.currentTargetMetrics.netRevenueSaved > 0.0)
        assertTrue(snapshot.globalShapDrivers.isNotEmpty())
    }

    @Test
    fun mlpTfliteArtifact_hasValidFlatBufferHeaderAndMatchesKotlinMlpFallback() {
        val tfliteFile = loadAssetFile("telco_mlp_churn.tflite")
        val bytes = tfliteFile.readBytes()
        assertTrue("TFLite file should be > 1000 bytes", bytes.size > 1000)
        val magic = String(bytes.copyOfRange(4, 8), Charsets.US_ASCII)
        assertEquals("TFL3", magic)

        val model = loadAssetFile("telco_trained_model.json").inputStream().use {
            TrainedModelScorer.fromJsonStream(it)
        }
        val mlp = model.mlpFallback
        assertNotNull("MLP fallback weights should parse from telco_trained_model.json", mlp)
        val computed = mlp!!.inferNormalized(mlp.referenceInput)
        assertEquals(mlp.referenceProb.toDouble(), computed, 1e-3)
    }

    @Test
    fun gainLiftCalibrationAndSurvival_computedAccuratelyOnTelcoCohort() {
        val model = loadAssetFile("telco_trained_model.json").inputStream().use {
            TrainedModelScorer.fromJsonStream(it)
        }
        val cohort = loadAssetFile("telco_customer_churn.csv").inputStream().use {
            ChurnClvEngine.loadTelcoCohort(it, model)
        }
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())

        assertEquals(11, snapshot.gainLiftCurve.size)
        assertTrue("Expected Lift@Top10% > 2.0, got ${snapshot.liftAtTop10}", snapshot.liftAtTop10 > 2.0)
        assertTrue(snapshot.calibrationBins.size >= 5)
        assertTrue("Expected ECE < 0.12, got ${snapshot.expectedCalibrationError}", snapshot.expectedCalibrationError < 0.12)
        assertEquals(3, snapshot.survivalCurves.size)
        val mtmEnd = snapshot.survivalCurves.first { it.label.contains("Month") }.points.last().survivalRate
        val twoYrEnd = snapshot.survivalCurves.first { it.label.contains("2-Year") }.points.last().survivalRate
        assertTrue("2-Year survival ($twoYrEnd) should exceed Month-to-Month survival ($mtmEnd)", twoYrEnd > mtmEnd)
    }

    @Test
    fun counterfactualSimulator_recalculatesShapAndLowersRisk() {
        val model = loadAssetFile("telco_trained_model.json").inputStream().use {
            TrainedModelScorer.fromJsonStream(it)
        }
        val cohort = loadAssetFile("telco_customer_churn.csv").inputStream().use {
            ChurnClvEngine.loadTelcoCohort(it, model)
        }
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        val mtmVip = snapshot.customers.first {
            it.contractType.contains("Month", true) && it.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK
        }

        val res = ChurnClvEngine.simulateWhatIf(
            customer = mtmVip,
            intervention = WhatIfIntervention(
                contractOverride = ContractCounterfactual.TWO_YEAR,
                enableAutoPay = true,
                addOnlineSecurity = true,
                addTechSupport = true,
                applyRetentionDiscount = true,
                discountRate = 0.15,
            ),
            clvMedianCutoff = snapshot.clvMedianCutoff,
            riskMedianCutoff = snapshot.churnProbMedianCutoff,
            trainedModel = model,
        )
        assertTrue(res.newChurnProb < res.baselineChurnProb)
        assertTrue(res.simulatedShapDrivers.isNotEmpty())
        assertTrue(res.simulatedShapDrivers.any { it.feature == "retention_offer" })
    }

    @Test
    fun interactiveCsvMapper_remapsArbitraryCrmColumnHeaders() {
        val crmCsv = """
            acct_no,months_paid,mrr_usd,billing_plan,pay_type,left_flag
            CRM-101,4,110.0,Month-to-month,Electronic check,1
            CRM-102,42,75.0,Two year,Bank transfer,0
        """.trimIndent()

        val preview = ChurnClvEngine.previewCsv("CRM_Export", crmCsv)
        assertEquals(2, preview.totalRowEstimate)
        assertEquals(6, preview.headers.size)

        val customMapping = CsvColumnMapping(
            idColumn = "acct_no",
            tenureColumn = "months_paid",
            monthlySpendColumn = "mrr_usd",
            contractColumn = "billing_plan",
            paymentColumn = "pay_type",
            churnColumn = "left_flag",
        )
        val cohort = ChurnClvEngine.loadCustomCsvCohort(
            datasetName = preview.fileName,
            csvStream = ByteArrayInputStream(crmCsv.toByteArray()),
            trainedModel = null,
            columnMapping = customMapping,
        )
        assertEquals(2, cohort.records.size)
        val r1 = cohort.records.first { it.id == "CRM-101" }
        assertEquals(4, r1.tenureMonths)
        assertEquals(110.0, r1.monthlySpend, 1e-4)
        assertTrue(r1.actualChurned)
    }

    @Test
    fun customCsvImport_supportsPrecomputedDgxPredictionsAndGenericSchema() {
        val dgxCsv = """
            customer_id,tenure_months,monthly_spend,contract,payment_method,calibrated_churn_prob,predicted_clv_12m,churn
            ACME-001,3,120.0,Month-to-month,Electronic check,0.82,1150.0,Yes
            ACME-002,36,80.0,Two year,Credit card (automatic),0.09,940.0,No
            ACME-003,8,95.0,Month-to-month,Electronic check,0.67,890.0,Yes
            ACME-004,24,45.0,One year,Bank transfer,0.18,520.0,No
        """.trimIndent()

        val cohort = ChurnClvEngine.loadCustomCsvCohort(
            datasetName = "ACME_DGX_Batch",
            csvStream = ByteArrayInputStream(dgxCsv.toByteArray()),
            trainedModel = null,
        )
        assertEquals(DatasetType.CUSTOM_CSV, cohort.dataset)
        assertEquals("ACME_DGX_Batch", cohort.datasetLabel)
        assertEquals(4, cohort.records.size)
        assertTrue(cohort.modelMetadata.isTrainedWeights)

        val acme1 = cohort.records.first { it.id == "ACME-001" }
        assertEquals(0.82, acme1.calibratedChurnProb, 1e-4)
        assertEquals(1150.0, acme1.predictedClv12m, 1e-4)
    }

    @Test
    fun segmentScopedWhatIf_targetsOnlyVipAtRiskWhenSelected() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 400, seed = 42)
        val allSnap = ChurnClvEngine.buildSnapshot(
            cohort,
            BusinessAssumptions(targetFraction = 0.50, targetSegmentScope = TargetSegmentScope.ALL_CUSTOMERS),
        )
        val vipOnlySnap = ChurnClvEngine.buildSnapshot(
            cohort,
            BusinessAssumptions(targetFraction = 0.50, targetSegmentScope = TargetSegmentScope.VIP_AT_RISK_ONLY),
        )
        val vipCount = allSnap.quadrantSummaries.first { it.quadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK }.count
        assertEquals(vipCount.coerceAtMost(200), vipOnlySnap.currentTargetMetrics.accounts)
        assertTrue(vipOnlySnap.currentTargetMetrics.accounts < allSnap.currentTargetMetrics.accounts)
        val vipClvPerAcct = vipOnlySnap.currentTargetMetrics.totalClv12m / vipOnlySnap.currentTargetMetrics.accounts
        val allClvPerAcct = allSnap.currentTargetMetrics.totalClv12m / allSnap.currentTargetMetrics.accounts
        assertTrue(
            "VIP-only avg CLV ($vipClvPerAcct) should exceed all-accounts avg CLV ($allClvPerAcct)",
            vipClvPerAcct > allClvPerAcct,
        )
    }

    @Test
    fun campaignTracker_computesObservedSaveRateAndRealizedClv() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 50, seed = 9)
        val snap = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        val c0 = snap.customers[0]
        val c1 = snap.customers[1]
        val c2 = snap.customers[2]
        val c3 = snap.customers[3]

        val statuses = mapOf(
            c0.id to CampaignStatus.RETAINED,
            c1.id to CampaignStatus.RETAINED,
            c2.id to CampaignStatus.LOST,
            c3.id to CampaignStatus.CONTACTED,
        )
        val summary = ChurnClvEngine.computeCampaignSummary(snap.customers, statuses, predictedLift = 0.40)
        assertEquals(1, summary.contactedCount)
        assertEquals(2, summary.retainedCount)
        assertEquals(1, summary.lostCount)
        assertNotNull(summary.observedSaveRate)
        assertEquals(2.0 / 3.0, summary.observedSaveRate!!, 1e-4)
        assertEquals(c0.predictedClv12m + c1.predictedClv12m, summary.realizedSavedRevenue, 1e-2)
    }

    @Test
    fun kkboxCohort_generates2500AccountsAnd7ChannelHeatmap() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 2500, seed = 42)
        assertEquals(2500, cohort.records.size)
        assertEquals(7, cohort.temporalHeatmap.channels.size)
        assertEquals(30, cohort.temporalHeatmap.dayLabels.size)

        val snapshot = ChurnClvEngine.buildSnapshot(
            cohort,
            BusinessAssumptions(currencySymbol = "₹"),
        )
        assertTrue(snapshot.totalPortfolioClv12m > 0.0)
        assertEquals(250, snapshot.currentTargetMetrics.accounts)
        assertTrue(snapshot.optimalTargetPoint.netRevenueSaved > 0.0)
    }

    @Test
    fun whatIfSimulation_reducesChurnRiskForMonthToMonthCustomer() {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 200, seed = 7)
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        val highRisk = snapshot.customers.first()

        val result = ChurnClvEngine.simulateWhatIf(
            customer = highRisk,
            intervention = WhatIfIntervention(
                upgradeToAnnualContract = true,
                enableAutoPay = true,
                addSecurityAndSupport = true,
                applyRetentionDiscount = true,
                discountRate = 0.15,
            ),
            clvMedianCutoff = snapshot.clvMedianCutoff,
            riskMedianCutoff = snapshot.churnProbMedianCutoff,
        )

        assertTrue(result.newChurnProb < result.baselineChurnProb)
        assertTrue(result.newRevenueAtRisk < result.baselineRevenueAtRisk)
    }

    @Test
    fun customScenarioScoring_reflectsContractRisk() {
        val assumptions = BusinessAssumptions()
        val highRisk = ChurnClvEngine.scoreCustomScenario(
            CustomScenarioInput(tenureMonths = 2, contractType = "Month-to-month", recentActivityDropPct = 60),
            assumptions,
            clvMedianCutoff = 500.0,
            riskMedianCutoff = 0.30,
        )
        val lowRisk = ChurnClvEngine.scoreCustomScenario(
            CustomScenarioInput(tenureMonths = 48, contractType = "Two year", paymentMethod = "Credit card (automatic)", hasOnlineSecurity = true, hasTechSupport = true, recentActivityDropPct = 0),
            assumptions,
            clvMedianCutoff = 500.0,
            riskMedianCutoff = 0.30,
        )
        assertTrue(highRisk.calibratedChurnProb > lowRisk.calibratedChurnProb)
    }

    @Test
    fun copilotAndOutreachDrafter_produceGroundedOfflineAnswersAndScripts() = runBlocking {
        val cohort = ChurnClvEngine.generateKkboxCohort(count = 120, seed = 42)
        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        val copilot = ExecutiveCopilotEngine()
        val (answer, engineTag) = copilot.askDashboardQuestion("What is the optimal ROI depth?", snapshot, emptyList())
        assertTrue(answer.contains("ROI", ignoreCase = true))
        assertTrue(engineTag.isNotBlank())

        val emailDraft = copilot.draftRetentionOutreach(
            customer = snapshot.customers.first(),
            channel = OutreachChannel.EMAIL,
            discountRate = 0.15,
            currencySymbol = "$",
            preferNano = false,
        )
        assertTrue(emailDraft.body.contains(snapshot.customers.first().id))
        assertTrue(emailDraft.subject.contains("15%"))
        copilot.close()
    }
}
