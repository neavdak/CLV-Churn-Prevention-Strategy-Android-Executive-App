package com.example.mbaanalysis.engine

import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.OutreachChannel
import com.example.mbaanalysis.model.OutreachDraft
import com.example.mbaanalysis.model.SavedRunSummary
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * On-device Executive AI Copilot & Retention Outreach Drafter.
 * Uses ML Kit GenAI Prompt API (Gemini Nano via AICore) when available on-device,
 * and seamlessly falls back to a deterministic cohort-grounded analytical engine
 * so every query and retention draft works offline on any Android device or emulator.
 */
class ExecutiveCopilotEngine {

    private var generativeModel: GenerativeModel? = null
    private var nanoAvailableCache: Boolean? = null

    suspend fun isGeminiNanoAvailable(): Boolean = withContext(Dispatchers.IO) {
        nanoAvailableCache?.let { return@withContext it }
        val available = runCatching {
            val client = generativeModel ?: Generation.getClient().also { generativeModel = it }
            client.checkStatus() == FeatureStatus.AVAILABLE
        }.getOrDefault(false)
        nanoAvailableCache = available
        available
    }

    suspend fun askDashboardQuestion(
        question: String,
        snapshot: AnalyticsSnapshot,
        savedRuns: List<SavedRunSummary>,
    ): Pair<String, String> = withContext(Dispatchers.Default) {
        val groundedContext = buildCohortContext(snapshot, savedRuns)

        if (isGeminiNanoAvailable()) {
            val nanoAnswer = runCatching {
                val prompt = buildString {
                    appendLine("You are an MBA Churn & CLV Executive Advisor. Answer concisely in 3-5 bullet points using ONLY the provided live metrics.")
                    appendLine(groundedContext)
                    appendLine("Question: $question")
                }
                val client = generativeModel ?: Generation.getClient().also { generativeModel = it }
                val response = client.generateContent(prompt)
                response.candidates.firstOrNull()?.text?.trim()
            }.getOrNull()

            if (!nanoAnswer.isNullOrBlank()) {
                return@withContext nanoAnswer to "Gemini Nano (On-Device)"
            }
        }

        val answer = answerDeterministically(question, snapshot, savedRuns)
        answer to "Cohort Intelligence Engine (Offline)"
    }

    suspend fun draftRetentionOutreach(
        customer: CustomerRecord,
        channel: OutreachChannel,
        discountRate: Double,
        currencySymbol: String,
        preferNano: Boolean = true,
    ): OutreachDraft = withContext(Dispatchers.Default) {
        val topDrivers = customer.topShapDrivers.take(3)
        val discountPct = Formatters.roundPercentInt(discountRate)
        val clvStr = Formatters.formatCurrency(customer.predictedClv12m, currencySymbol)
        val spendStr = Formatters.formatCurrency(customer.monthlySpend, currencySymbol)

        if (preferNano && isGeminiNanoAvailable()) {
            val nanoText = runCatching {
                val prompt = """
                    Write a concise, empathetic ${channel.label} retention message for customer ${customer.id}.
                    Facts: Contract=${customer.contractType}, Tenure=${customer.tenureMonths} months, Monthly Spend=$spendStr, 12M CLV=$clvStr, Churn Risk=${Formatters.formatPercent(customer.calibratedChurnProb)}.
                    Top churn drivers: ${topDrivers.joinToString { "${it.displayName} (${it.valueLabel})" }}.
                    Offer: $discountPct% loyalty credit + optional annual plan lock-in / free Online Security & Tech Support review.
                    Keep it crisp, actionable, and executive-ready.
                """.trimIndent()
                val client = generativeModel ?: Generation.getClient().also { generativeModel = it }
                client.generateContent(prompt).candidates.firstOrNull()?.text?.trim()
            }.getOrNull()

            if (!nanoText.isNullOrBlank()) {
                return@withContext OutreachDraft(
                    channel = channel,
                    subject = buildSubject(customer, channel, discountPct),
                    body = nanoText,
                    poweredByNano = true,
                )
            }
        }

        OutreachDraft(
            channel = channel,
            subject = buildSubject(customer, channel, discountPct),
            body = buildDeterministicOutreach(customer, channel, discountPct, spendStr, clvStr),
            poweredByNano = false,
        )
    }

    fun close() {
        runCatching { generativeModel?.close() }
        generativeModel = null
        nanoAvailableCache = null
    }

    private fun buildSubject(customer: CustomerRecord, channel: OutreachChannel, discountPct: Int): String =
        when (channel) {
            OutreachChannel.EMAIL -> "Exclusive $discountPct% Loyalty Upgrade for Account ${customer.id}"
            OutreachChannel.SMS -> "VIP Retention Offer ($discountPct% Off)"
            OutreachChannel.CALL_SCRIPT -> "Retention Specialist Call Guide — ${customer.id}"
        }

    private fun buildDeterministicOutreach(
        c: CustomerRecord,
        channel: OutreachChannel,
        discountPct: Int,
        spendStr: String,
        clvStr: String,
    ): String {
        val topRiskDriver = c.topShapDrivers.firstOrNull { it.impact > 0 }?.displayName ?: "plan flexibility"
        val needsContract = c.contractType.contains("month", true)
        val needsSecurity = !c.hasOnlineSecurity || !c.hasTechSupport
        val needsAutoPay = c.paymentMethod.contains("electronic", true) || c.paymentMethod.contains("manual", true)

        val tailoredValue = buildList {
            if (needsContract) add("lock in a 1-year price guarantee with a $discountPct% loyalty credit")
            else add("apply a $discountPct% loyalty bill credit for the next 3 billing cycles")
            if (needsSecurity) add("complimentary Online Security & priority Tech Support for 6 months")
            if (needsAutoPay) add("hassle-free Auto-Pay setup with instant billing protection")
        }.joinToString(" + ")

        return when (channel) {
            OutreachChannel.EMAIL -> buildString {
                appendLine("Hi Valued Customer (${c.id}),")
                appendLine()
                appendLine("Thank you for being with us for ${c.tenureMonths} months on your ${c.internetOrPlanTier} plan ($spendStr/mo). Because you are in our ${c.quadrant.shortLabel} tier, we want to make sure you are getting maximum value without friction around $topRiskDriver.")
                appendLine()
                appendLine("We have pre-approved a tailored retention package for your account:")
                appendLine("• $tailoredValue")
                appendLine()
                appendLine("Reply to this email or tap 'Activate Offer' within 7 days and our concierge team will apply the savings immediately—no service interruption.")
                appendLine()
                append("Warm regards,\nExecutive Retention Team")
            }

            OutreachChannel.SMS ->
                "Hi ${c.id}! As a valued ${c.tenureMonths}-mo member, we've unlocked a $discountPct% loyalty credit" +
                    (if (needsSecurity) " + free Security & Tech Support" else "") +
                    " on your ${c.internetOrPlanTier} plan. Reply YES to activate today or call our VIP desk."

            OutreachChannel.CALL_SCRIPT -> buildString {
                appendLine("ACCOUNT BRIEF: ${c.id} | Risk ${Formatters.formatPercent(c.calibratedChurnProb)} | 12M CLV $clvStr | Quadrant: ${c.quadrant.shortLabel}")
                appendLine("TOP SHAP TRIGGER: $topRiskDriver (${c.topShapDrivers.firstOrNull()?.valueLabel ?: "-"})")
                appendLine()
                appendLine("1. OPENER: \"Hello, I'm calling from our Priority Retention Desk regarding your ${c.tenureMonths}-month ${c.internetOrPlanTier} account. We noticed your current ${c.contractType} setup isn't capturing our loyalty savings.\"")
                appendLine("2. VALUE OFFER: Propose $tailoredValue.")
                appendLine("3. OBJECTION HANDLER: Emphasize immediate bill reduction from $spendStr/mo and zero downtime.")
                append("4. CLOSE: Confirm enrollment and mark status as 'Contacted' or 'Retained' in the Campaign Tracker.")
            }
        }
    }

    private fun buildCohortContext(snapshot: AnalyticsSnapshot, savedRuns: List<SavedRunSummary>): String {
        val sym = snapshot.assumptions.currencySymbol
        val t = snapshot.currentTargetMetrics
        val opt = snapshot.optimalTargetPoint
        val vip = snapshot.quadrantSummaries.firstOrNull { it.quadrant.name == "HIGH_CLV_HIGH_RISK" }
        val top3 = snapshot.globalShapDrivers.take(3).joinToString { "${it.displayName} (${Formatters.formatDecimal(it.meanAbsShap, 2)})" }
        return """
            Dataset: ${snapshot.datasetLabel} (${snapshot.totalAccounts} accounts, actual churn ${Formatters.formatPercent(snapshot.actualChurnRate)})
            Portfolio 12M CLV: ${Formatters.formatCurrency(snapshot.totalPortfolioClv12m, sym, true)} | Revenue at Risk: ${Formatters.formatCurrency(snapshot.totalPortfolioRevenueAtRisk, sym, true)}
            VIP At-Risk Quadrant: ${vip?.count ?: 0} accounts, ${Formatters.formatCurrency(vip?.revenueAtRisk ?: 0.0, sym, true)} at risk
            Active Campaign (Top ${Formatters.roundPercentInt(snapshot.assumptions.targetFraction)}%): Net Saved ${Formatters.formatCurrency(t.netRevenueSaved, sym, true)}, ROI ${Formatters.formatDecimal(t.roiPercent, 0)}%, Cost ${Formatters.formatCurrency(t.discountCost, sym, true)}
            Optimal Depth: ${opt.targetPct.toInt()}% -> Peak Net Saved ${Formatters.formatCurrency(opt.netRevenueSaved, sym, true)}
            Model Quality: Hybrid ROC-AUC ${Formatters.formatDecimal(snapshot.ablationHybrid.rocAuc, 4)}, Lift@Top10% ${Formatters.formatDecimal(snapshot.liftAtTop10, 2)}x, ECE ${Formatters.formatDecimal(snapshot.expectedCalibrationError, 4)}
            Top Global SHAP Drivers: $top3
            Saved What-If Runs: ${savedRuns.size}
        """.trimIndent()
    }

    private fun answerDeterministically(
        question: String,
        snap: AnalyticsSnapshot,
        savedRuns: List<SavedRunSummary>,
    ): String {
        val q = question.lowercase(Locale.US)
        val sym = snap.assumptions.currencySymbol
        val t = snap.currentTargetMetrics
        val opt = snap.optimalTargetPoint
        val vip = snap.quadrantSummaries.firstOrNull { it.quadrant.name == "HIGH_CLV_HIGH_RISK" }

        return when {
            q.contains("fiber") || q.contains("why") || q.contains("driver") || q.contains("shap") || q.contains("churn") -> {
                val topDrivers = snap.globalShapDrivers.take(4)
                val fiberAccounts = snap.customers.filter { it.internetOrPlanTier.contains("fiber", true) }
                val fiberAvgRisk = if (fiberAccounts.isNotEmpty()) fiberAccounts.sumOf { it.calibratedChurnProb } / fiberAccounts.size else snap.actualChurnRate
                buildString {
                    appendLine("Top Churn Drivers in ${snap.datasetLabel}:")
                    topDrivers.forEachIndexed { i, d ->
                        val dir = if (d.meanSignedShap >= 0) "increases risk" else "protects retention"
                        appendLine("${i + 1}. ${d.displayName} — mean |SHAP| ${Formatters.formatDecimal(d.meanAbsShap, 3)} ($dir)")
                    }
                    if (fiberAccounts.isNotEmpty()) {
                        appendLine("• Fiber / Premium cohort (${Formatters.formatCount(fiberAccounts.size)} accounts) averages ${Formatters.formatPercent(fiberAvgRisk)} churn risk—especially when paired with Month-to-Month billing and no Online Security.")
                    }
                    append("Action: Prioritize contract upgrades (1-Year/2-Year) + Security/Support bundles over blanket discounts.")
                }
            }

            q.contains("roi") || q.contains("budget") || q.contains("optimal") || q.contains("depth") || q.contains("discount") -> {
                buildString {
                    appendLine("ROI & Targeting Depth Recommendation:")
                    appendLine("• Current setting (Top ${Formatters.roundPercentInt(snap.assumptions.targetFraction)}%, ${Formatters.roundPercentInt(snap.assumptions.retentionDiscountRate)}% discount, ${Formatters.roundPercentInt(snap.assumptions.expectedRetentionLift)}% lift) targets ${Formatters.formatCount(t.accounts)} accounts for ${Formatters.formatCurrency(t.netRevenueSaved, sym, true)} Net Saved (${Formatters.formatDecimal(t.roiPercent, 0)}% ROI).")
                    appendLine("• Peak profitability occurs at Top ${opt.targetPct.toInt()}% (${Formatters.formatCount(opt.accounts)} accounts), delivering ${Formatters.formatCurrency(opt.netRevenueSaved, sym, true)} Net Saved on ${Formatters.formatCurrency(opt.discountCost, sym, true)} budget.")
                    append("• Model Lift@Top10% is ${Formatters.formatDecimal(snap.liftAtTop10, 2)}× over random outreach, proving targeted spend dramatically outperforms blanket discounting.")
                }
            }

            q.contains("compare") || q.contains("run") || q.contains("history") -> {
                if (savedRuns.size < 2) {
                    "You currently have ${savedRuns.size} saved scenario(s). Tap 'Save Scenario' on the Executive tab with two different slider setups, then open Settings → Compare Runs to inspect the side-by-side ROI delta."
                } else {
                    val best = savedRuns.maxBy { it.netRevenueSaved }
                    val latest = savedRuns.first()
                    buildString {
                        appendLine("Saved Scenario Comparison (${savedRuns.size} runs stored in Room):")
                        appendLine("• Best Run: ${best.datasetName} (Top ${Formatters.roundPercentInt(best.targetFraction)}%, Disc ${Formatters.roundPercentInt(best.discountRate)}%, Lift ${Formatters.roundPercentInt(best.retentionLift)}%) → ${Formatters.formatCurrency(best.netRevenueSaved, best.currencySymbol)} Net Saved.")
                        appendLine("• Most Recent Run: ${latest.datasetName} (Top ${Formatters.roundPercentInt(latest.targetFraction)}%) → ${Formatters.formatCurrency(latest.netRevenueSaved, latest.currencySymbol)} Net Saved.")
                        val gap = best.netRevenueSaved - latest.netRevenueSaved
                        append("• Delta vs Best: ${if (gap <= 0.01) "Your latest run is the top performer!" else "${Formatters.formatCurrency(gap, best.currencySymbol)} below peak run."}")
                    }
                }
            }

            q.contains("vip") || q.contains("top") || q.contains("account") || q.contains("priority") -> {
                val top3 = snap.customers.take(3)
                buildString {
                    appendLine("VIP At-Risk Queue (${Formatters.formatCount(vip?.count ?: 0)} accounts • ${Formatters.formatCurrency(vip?.revenueAtRisk ?: 0.0, sym, true)} at risk):")
                    top3.forEachIndexed { i, c ->
                        appendLine("${i + 1}. ${c.id} — Risk ${Formatters.formatPercent(c.calibratedChurnProb)} | 12M CLV ${Formatters.formatCurrency(c.predictedClv12m, sym)} | At Risk ${Formatters.formatCurrency(c.expectedRevenueAtRisk, sym)}")
                    }
                    append("Tip: Tap any account in the Targets tab to run a per-customer counterfactual simulation and generate an instant Email/SMS/Call script.")
                }
            }

            else -> {
                buildString {
                    appendLine("Executive Brief for ${snap.datasetLabel} (${Formatters.formatCount(snap.totalAccounts)} accounts):")
                    appendLine("• Portfolio Exposure: ${Formatters.formatCurrency(snap.totalPortfolioRevenueAtRisk, sym, true)} at risk out of ${Formatters.formatCurrency(snap.totalPortfolioClv12m, sym, true)} 12M CLV.")
                    appendLine("• Top Priority Segment: ${Formatters.formatCount(vip?.count ?: 0)} VIP At-Risk accounts (${Formatters.formatCurrency(vip?.revenueAtRisk ?: 0.0, sym, true)} at risk).")
                    appendLine("• Best Strategy: Target Top ${opt.targetPct.toInt()}% for ${Formatters.formatCurrency(opt.netRevenueSaved, sym, true)} Peak Net Revenue Saved (Model ROC-AUC ${Formatters.formatDecimal(snap.ablationHybrid.rocAuc, 4)}, Lift@10% ${Formatters.formatDecimal(snap.liftAtTop10, 2)}×).")
                    append("Ask me about 'Fiber drivers', 'optimal ROI depth', 'VIP accounts', or 'compare saved runs' for deeper drills.")
                }
            }
        }
    }
}
