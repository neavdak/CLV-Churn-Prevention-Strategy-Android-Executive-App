package com.example.mbaanalysis

import com.example.mbaanalysis.engine.ChurnClvEngine
import com.example.mbaanalysis.model.BusinessAssumptions
import com.example.mbaanalysis.model.CustomScenarioInput
import com.example.mbaanalysis.model.WhatIfIntervention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChurnClvEngineTest {

    @Test
    fun telcoCsvPipeline_scoresAll7043AccountsAndBeatsBaseline() {
        val csvFile = listOf(
            File("src/main/assets/telco_customer_churn.csv"),
            File("app/src/main/assets/telco_customer_churn.csv"),
        ).first { it.exists() }

        val cohort = csvFile.inputStream().use { ChurnClvEngine.loadTelcoCohort(it) }
        assertEquals(7043, cohort.records.size)

        val snapshot = ChurnClvEngine.buildSnapshot(cohort, BusinessAssumptions())
        assertEquals(7043, snapshot.totalAccounts)
        assertTrue("Expected ROC-AUC > 0.78, got ${snapshot.ablationHybrid.rocAuc}", snapshot.ablationHybrid.rocAuc > 0.78)
        assertTrue(
            "Hybrid ROC-AUC should exceed Baseline ResNet",
            snapshot.ablationHybrid.rocAuc >= snapshot.ablationBaseline.rocAuc,
        )
        assertEquals(10, snapshot.roiCurve.size)
        assertTrue(snapshot.currentTargetMetrics.netRevenueSaved > 0.0)
        assertTrue(snapshot.globalShapDrivers.isNotEmpty())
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
        assertTrue(snapshot.currentTargetMetrics.accounts == 250)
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
