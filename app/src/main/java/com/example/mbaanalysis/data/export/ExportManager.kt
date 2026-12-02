package com.example.mbaanalysis.data.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.CustomerRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val authority = "${context.packageName}.fileprovider"

    private fun exportDir(): File = File(context.cacheDir, "exports").apply { mkdirs() }

    fun exportTargetListCsv(
        customers: List<CustomerRecord>,
        statuses: Map<String, CampaignStatus>,
        currencySymbol: String,
        datasetLabel: String,
    ): Uri {
        val safeName = datasetLabel.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val outFile = File(exportDir(), "retention_targets_${safeName.ifBlank { "export" }}.csv")
        outFile.bufferedWriter().use { writer ->
            writer.appendLine("customer_id,quadrant,campaign_status,calibrated_churn_prob,predicted_clv_12m,expected_revenue_at_risk,contract_type,payment_method,tenure_months,monthly_spend,top_shap_driver,currency")
            for (c in customers) {
                val status = statuses[c.id]?.label ?: CampaignStatus.UNCONTACTED.label
                val topDriver = c.topShapDrivers.firstOrNull()?.displayName ?: ""
                writer.appendLine(
                    listOf(
                        escapeCsv(c.id),
                        escapeCsv(c.quadrant.shortLabel),
                        escapeCsv(status),
                        String.format(Locale.US, "%.4f", c.calibratedChurnProb),
                        String.format(Locale.US, "%.2f", c.predictedClv12m),
                        String.format(Locale.US, "%.2f", c.expectedRevenueAtRisk),
                        escapeCsv(c.contractType),
                        escapeCsv(c.paymentMethod),
                        c.tenureMonths.toString(),
                        String.format(Locale.US, "%.2f", c.monthlySpend),
                        escapeCsv(topDriver),
                        escapeCsv(currencySymbol),
                    ).joinToString(",")
                )
            }
        }
        return FileProvider.getUriForFile(context, authority, outFile)
    }

    fun exportExecutivePdf(
        snapshot: AnalyticsSnapshot,
        campaignSummary: CampaignSummary,
    ): Uri {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 portrait
        val page = doc.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val sym = snapshot.assumptions.currencySymbol
        val t = snapshot.currentTargetMetrics
        val opt = snapshot.optimalTargetPoint
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        val headerBg = Paint().apply { color = Color.rgb(30, 27, 75) }
        val accentPaint = Paint().apply { color = Color.rgb(15, 118, 110) }
        val cardBg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val dividerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 1f
        }
        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            textSize = 10f
        }
        val sectionTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = 10f
        }
        val boldBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val greenBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(5, 150, 105)
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Banner
        canvas.drawRect(0f, 0f, 595f, 92f, headerBg)
        canvas.drawRect(0f, 88f, 595f, 92f, accentPaint)
        canvas.drawText("CLV & Churn Prevention — Executive Strategy Brief", 32f, 38f, whiteTitle)
        canvas.drawText("Dataset: ${snapshot.datasetLabel} (${Formatters.formatCount(snapshot.totalAccounts)} accounts) • Generated $dateStr", 32f, 58f, whiteSub)
        canvas.drawText("Model: ${snapshot.modelMetadata.sourceLabel}", 32f, 74f, whiteSub)

        var y = 116f

        // Hero ROI Card
        canvas.drawRoundRect(32f, y, 563f, y + 76f, 10f, 10f, cardBg)
        canvas.drawText("NET REVENUE SAVED (TOP ${Formatters.roundPercentInt(snapshot.assumptions.targetFraction)}% • ${snapshot.assumptions.targetSegmentScope.label})", 46f, y + 22f, boldBody)
        canvas.drawText(Formatters.formatCurrency(t.netRevenueSaved, sym), 46f, y + 46f, greenBold)
        canvas.drawText(
            "Target Accounts: ${Formatters.formatCount(t.accounts)}   |   Gross Saved: ${Formatters.formatCurrency(t.grossRevenueSaved, sym, true)}   |   Offer Cost: ${Formatters.formatCurrency(t.discountCost, sym, true)}   |   ROI: ${Formatters.formatDecimal(t.roiPercent, 0)}%",
            46f,
            y + 64f,
            bodyPaint,
        )
        y += 96f

        // Portfolio & Model Summary
        canvas.drawText("1. Portfolio Exposure & Model Performance", 32f, y, sectionTitle)
        y += 18f
        canvas.drawText("Total 12-Month CLV: ${Formatters.formatCurrency(snapshot.totalPortfolioClv12m, sym, true)}", 36f, y, bodyPaint)
        canvas.drawText("Total Revenue at Risk: ${Formatters.formatCurrency(snapshot.totalPortfolioRevenueAtRisk, sym, true)}", 290f, y, bodyPaint)
        y += 16f
        canvas.drawText("Optimal Depth: ${opt.targetPct.toInt()}% (Peak Net ${Formatters.formatCurrency(opt.netRevenueSaved, sym, true)})", 36f, y, bodyPaint)
        canvas.drawText("Hybrid ROC-AUC: ${Formatters.formatDecimal(snapshot.ablationHybrid.rocAuc, 4)}  |  PR-AUC: ${Formatters.formatDecimal(snapshot.ablationHybrid.prAuc, 4)}", 290f, y, bodyPaint)
        y += 16f
        if (campaignSummary.totalTracked > 0) {
            val obsText = campaignSummary.observedSaveRate?.let { Formatters.formatPercent(it) } ?: "N/A"
            canvas.drawText(
                "Campaign Tracker: ${campaignSummary.contactedCount} Contacted, ${campaignSummary.retainedCount} Retained, ${campaignSummary.lostCount} Lost • Observed Save Rate: $obsText (vs ${Formatters.roundPercentInt(campaignSummary.predictedLift)}% lift)",
                36f,
                y,
                boldBody,
            )
            y += 18f
        }
        canvas.drawLine(32f, y + 4f, 563f, y + 4f, dividerPaint)
        y += 22f

        // 4 Quadrants Table
        canvas.drawText("2. 2×2 Retention Prioritization Matrix Breakdown", 32f, y, sectionTitle)
        y += 18f
        canvas.drawText("Quadrant", 36f, y, boldBody)
        canvas.drawText("Accounts", 200f, y, boldBody)
        canvas.drawText("12M CLV", 280f, y, boldBody)
        canvas.drawText("Rev at Risk", 375f, y, boldBody)
        canvas.drawText("Avg Risk", 475f, y, boldBody)
        y += 14f
        for (q in snapshot.quadrantSummaries) {
            canvas.drawText(q.quadrant.shortLabel, 36f, y, bodyPaint)
            canvas.drawText(Formatters.formatCount(q.count), 200f, y, bodyPaint)
            canvas.drawText(Formatters.formatCurrency(q.totalClv12m, sym, true), 280f, y, bodyPaint)
            canvas.drawText(Formatters.formatCurrency(q.revenueAtRisk, sym, true), 375f, y, bodyPaint)
            canvas.drawText(Formatters.formatPercent(q.avgChurnProb), 475f, y, bodyPaint)
            y += 15f
        }
        canvas.drawLine(32f, y + 4f, 563f, y + 4f, dividerPaint)
        y += 22f

        // Top 15 Priority Targets
        canvas.drawText("3. Top 15 Priority Retention Targets", 32f, y, sectionTitle)
        y += 18f
        canvas.drawText("Customer ID", 36f, y, boldBody)
        canvas.drawText("Quadrant", 145f, y, boldBody)
        canvas.drawText("Churn %", 250f, y, boldBody)
        canvas.drawText("12M CLV", 320f, y, boldBody)
        canvas.drawText("Rev at Risk", 400f, y, boldBody)
        canvas.drawText("Top Driver", 480f, y, boldBody)
        y += 14f

        snapshot.customers.take(15).forEach { c ->
            if (y < 800f) {
                canvas.drawText(c.id.take(15), 36f, y, bodyPaint)
                canvas.drawText(c.quadrant.shortLabel.take(14), 145f, y, bodyPaint)
                canvas.drawText(Formatters.formatPercent(c.calibratedChurnProb), 250f, y, bodyPaint)
                canvas.drawText(Formatters.formatCurrency(c.predictedClv12m, sym), 320f, y, bodyPaint)
                canvas.drawText(Formatters.formatCurrency(c.expectedRevenueAtRisk, sym), 400f, y, bodyPaint)
                val driver = c.topShapDrivers.firstOrNull()?.displayName?.take(16) ?: "-"
                canvas.drawText(driver, 480f, y, bodyPaint)
                y += 16f
            }
        }

        doc.finishPage(page)

        val outFile = File(exportDir(), "clv_churn_executive_brief.pdf")
        FileOutputStream(outFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
        return FileProvider.getUriForFile(context, authority, outFile)
    }

    private fun escapeCsv(raw: String): String {
        return if (raw.contains(",") || raw.contains("\"") || raw.contains("\n")) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }
}
