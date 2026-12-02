package com.example.mbaanalysis

import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.engine.TrainedModelScorer
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.DatasetType
import com.example.mbaanalysis.model.TargetSegmentScope
import com.example.mbaanalysis.model.WhatIfIntervention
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
        val vipCount = allSnap.quadrantSummaries.first { it.quadrant == com.example.mbaanalysis.model.ChurnQuadrant.HIGH_CLV_HIGH_RISK }.count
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
}
