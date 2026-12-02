package com.example.mbaanalysis.data.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.AnalyticsSnapshot
import com.example.mbaanalysis.model.CampaignStatus
import com.example.mbaanalysis.model.CampaignSummary
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max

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

    /**
     * Generates a 2-page visual A4 Boardroom Executive PDF Report with embedded vector charts:
     * - Page 1: Executive KPI Banner, Portfolio & Model Summary, 2x2 Prioritization Matrix scatter, Top SHAP Drivers bar chart.
     * - Page 2: ROI Sensitivity Curve with Peak Depth, 4-Quadrant Table, Campaign Tracker telemetry, and Top 15 Priority Targets.
     */
    fun exportExecutivePdf(
        snapshot: AnalyticsSnapshot,
        campaignSummary: CampaignSummary,
    ): Uri {
        val doc = PdfDocument()
        val sym = snapshot.assumptions.currencySymbol
        val t = snapshot.currentTargetMetrics
        val opt = snapshot.optimalTargetPoint
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        val headerBg = Paint().apply { color = Color.rgb(30, 27, 75) }
        val accentPaint = Paint().apply { color = Color.rgb(15, 118, 110) }
        val cardBg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val cardBorder = Paint().apply {
            color = Color.rgb(226, 232, 240)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val dividerPaint = Paint().apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 1f
        }
        val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 17f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            textSize = 9.5f
        }
        val sectionTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 12.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = 9.5f
        }
        val smallMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 8.2f
        }
        val boldBody = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val greenBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(5, 150, 105)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // ==================== PAGE 1: VISUAL EXECUTIVE BRIEF ====================
        val page1 = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c1 = page1.canvas

        c1.drawRect(0f, 0f, 595f, 88f, headerBg)
        c1.drawRect(0f, 84f, 595f, 88f, accentPaint)
        c1.drawText("CLV & Churn Prevention — Visual Board Report", 32f, 35f, whiteTitle)
        c1.drawText("Dataset: ${snapshot.datasetLabel} (${Formatters.formatCount(snapshot.totalAccounts)} accounts) • Generated $dateStr", 32f, 54f, whiteSub)
        c1.drawText("Model: ${snapshot.modelMetadata.sourceLabel}", 32f, 70f, whiteSub)

        var y = 108f

        // Hero ROI Card
        val heroRect = RectF(32f, y, 563f, y + 76f)
        c1.drawRoundRect(heroRect, 10f, 10f, cardBg)
        c1.drawRoundRect(heroRect, 10f, 10f, cardBorder)
        c1.drawText("NET REVENUE SAVED (TOP ${Formatters.roundPercentInt(snapshot.assumptions.targetFraction)}% • ${snapshot.assumptions.targetSegmentScope.label})", 46f, y + 20f, boldBody)
        c1.drawText(Formatters.formatCurrency(t.netRevenueSaved, sym), 46f, y + 46f, greenBold)
        c1.drawText(
            "Target: ${Formatters.formatCount(t.accounts)} accts   |   Gross Saved: ${Formatters.formatCurrency(t.grossRevenueSaved, sym, true)}   |   Cost: ${Formatters.formatCurrency(t.discountCost, sym, true)}   |   ROI: ${Formatters.formatDecimal(t.roiPercent, 0)}%",
            46f,
            y + 64f,
            bodyPaint,
        )
        y += 94f

        // KPI Row
        c1.drawText("1. Portfolio Exposure & Model Quality", 32f, y, sectionTitle)
        y += 16f
        c1.drawText("Total 12M CLV: ${Formatters.formatCurrency(snapshot.totalPortfolioClv12m, sym, true)}", 36f, y, bodyPaint)
        c1.drawText("Revenue at Risk: ${Formatters.formatCurrency(snapshot.totalPortfolioRevenueAtRisk, sym, true)}", 220f, y, bodyPaint)
        c1.drawText("Lift@Top10%: ${Formatters.formatDecimal(snapshot.liftAtTop10, 2)}x", 420f, y, boldBody)
        y += 15f
        c1.drawText("Hybrid ROC-AUC: ${Formatters.formatDecimal(snapshot.ablationHybrid.rocAuc, 4)}", 36f, y, bodyPaint)
        c1.drawText("PR-AUC: ${Formatters.formatDecimal(snapshot.ablationHybrid.prAuc, 4)}", 220f, y, bodyPaint)
        c1.drawText("Calibration ECE: ${Formatters.formatDecimal(snapshot.expectedCalibrationError, 4)}", 420f, y, bodyPaint)
        y += 22f

        // Embedded Vector Chart 1: 2x2 Prioritization Matrix Scatter
        c1.drawText("2. 2×2 Prioritization Matrix (Churn Risk vs. 12M CLV)", 32f, y, sectionTitle)
        y += 10f
        drawMatrixChartOnPdf(c1, RectF(32f, y, 563f, y + 215f), snapshot, smallMuted, boldBody)
        y += 235f

        // Embedded Vector Chart 2: Global SHAP Feature Attribution Bar Chart
        c1.drawText("3. Top Global Churn Drivers (Mean |SHAP| Attribution)", 32f, y, sectionTitle)
        y += 10f
        drawShapBarChartOnPdf(c1, RectF(32f, y, 563f, y + 215f), snapshot, bodyPaint, smallMuted)

        c1.drawText("Page 1 of 2 • Generated on-device by CLV & Churn Strategy v3.0", 32f, 825f, smallMuted)
        doc.finishPage(page1)

        // ==================== PAGE 2: ROI CURVE + PRIORITY QUEUE ====================
        val page2 = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 2).create())
        val c2 = page2.canvas

        c2.drawRect(0f, 0f, 595f, 52f, headerBg)
        c2.drawText("CLV & Churn Prevention — ROI Curve & Execution Queue", 32f, 32f, whiteTitle)

        var y2 = 74f
        c2.drawText("4. ROI Sensitivity Curve (Net Revenue Saved vs. Targeting Depth)", 32f, y2, sectionTitle)
        y2 += 10f
        drawRoiCurveOnPdf(c2, RectF(32f, y2, 563f, y2 + 180f), snapshot, smallMuted, boldBody)
        y2 += 196f

        c2.drawText("Peak Strategy: Top ${opt.targetPct.toInt()}% (${Formatters.formatCount(opt.accounts)} accts) → ${Formatters.formatCurrency(opt.netRevenueSaved, sym, true)} Net Saved", 36f, y2, boldBody)
        y2 += 16f
        if (campaignSummary.totalTracked > 0) {
            val obsText = campaignSummary.observedSaveRate?.let { Formatters.formatPercent(it) } ?: "Pending"
            c2.drawText(
                "Campaign Tracker: ${campaignSummary.contactedCount} Contacted, ${campaignSummary.retainedCount} Retained, ${campaignSummary.lostCount} Lost • Observed Save Rate: $obsText (vs ${Formatters.roundPercentInt(campaignSummary.predictedLift)}% lift)",
                36f,
                y2,
                bodyPaint,
            )
            y2 += 16f
        }
        c2.drawLine(32f, y2 + 2f, 563f, y2 + 2f, dividerPaint)
        y2 += 18f

        // 4-Quadrant Table
        c2.drawText("5. Strategic Quadrant Breakdown", 32f, y2, sectionTitle)
        y2 += 16f
        c2.drawText("Quadrant", 36f, y2, boldBody)
        c2.drawText("Accounts", 200f, y2, boldBody)
        c2.drawText("12M CLV", 280f, y2, boldBody)
        c2.drawText("Rev at Risk", 375f, y2, boldBody)
        c2.drawText("Avg Risk", 475f, y2, boldBody)
        y2 += 13f
        for (q in snapshot.quadrantSummaries) {
            c2.drawText(q.quadrant.shortLabel, 36f, y2, bodyPaint)
            c2.drawText(Formatters.formatCount(q.count), 200f, y2, bodyPaint)
            c2.drawText(Formatters.formatCurrency(q.totalClv12m, sym, true), 280f, y2, bodyPaint)
            c2.drawText(Formatters.formatCurrency(q.revenueAtRisk, sym, true), 375f, y2, bodyPaint)
            c2.drawText(Formatters.formatPercent(q.avgChurnProb), 475f, y2, bodyPaint)
            y2 += 14f
        }
        c2.drawLine(32f, y2 + 4f, 563f, y2 + 4f, dividerPaint)
        y2 += 20f

        // Top 15 Priority Retention Targets
        c2.drawText("6. Top 15 Priority Retention Targets", 32f, y2, sectionTitle)
        y2 += 16f
        c2.drawText("Customer ID", 36f, y2, boldBody)
        c2.drawText("Quadrant", 145f, y2, boldBody)
        c2.drawText("Churn %", 250f, y2, boldBody)
        c2.drawText("12M CLV", 320f, y2, boldBody)
        c2.drawText("Rev at Risk", 400f, y2, boldBody)
        c2.drawText("Top Driver", 480f, y2, boldBody)
        y2 += 13f

        snapshot.customers.take(15).forEach { c ->
            if (y2 < 805f) {
                c2.drawText(c.id.take(15), 36f, y2, bodyPaint)
                c2.drawText(c.quadrant.shortLabel.take(14), 145f, y2, bodyPaint)
                c2.drawText(Formatters.formatPercent(c.calibratedChurnProb), 250f, y2, bodyPaint)
                c2.drawText(Formatters.formatCurrency(c.predictedClv12m, sym), 320f, y2, bodyPaint)
                c2.drawText(Formatters.formatCurrency(c.expectedRevenueAtRisk, sym), 400f, y2, bodyPaint)
                val driver = c.topShapDrivers.firstOrNull()?.displayName?.take(16) ?: "-"
                c2.drawText(driver, 480f, y2, bodyPaint)
                y2 += 15f
            }
        }

        c2.drawText("Page 2 of 2 • Generated on-device by CLV & Churn Strategy v3.0", 32f, 825f, smallMuted)
        doc.finishPage(page2)

        val outFile = File(exportDir(), "clv_churn_executive_board_report.pdf")
        FileOutputStream(outFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
        return FileProvider.getUriForFile(context, authority, outFile)
    }

    private fun drawMatrixChartOnPdf(
        canvas: Canvas,
        box: RectF,
        snapshot: AnalyticsSnapshot,
        labelPaint: Paint,
        boldPaint: Paint,
    ) {
        val bg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val border = Paint().apply {
            color = Color.rgb(203, 213, 225)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(box, 8f, 8f, bg)
        canvas.drawRoundRect(box, 8f, 8f, border)

        val plot = RectF(box.left + 44f, box.top + 16f, box.right - 16f, box.bottom - 24f)
        val maxClv = (snapshot.matrixSample.maxOfOrNull { it.predictedClv12m } ?: 1000.0).coerceAtLeast(1.0)
        val cutX = plot.left + snapshot.churnProbMedianCutoff.toFloat().coerceIn(0.05f, 0.95f) * plot.width()
        val cutY = plot.bottom - (snapshot.clvMedianCutoff / maxClv).toFloat().coerceIn(0.05f, 0.95f) * plot.height()

        // VIP At-Risk Quadrant subtle tint
        val vipTint = Paint().apply { color = Color.argb(24, 225, 29, 72) }
        canvas.drawRect(cutX, plot.top, plot.right, cutY, vipTint)

        val dashed = Paint().apply {
            color = Color.rgb(148, 163, 184)
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        }
        canvas.drawLine(cutX, plot.top, cutX, plot.bottom, dashed)
        canvas.drawLine(plot.left, cutY, plot.right, cutY, dashed)

        val axis = Paint().apply {
            color = Color.rgb(100, 116, 139)
            strokeWidth = 1.2f
        }
        canvas.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, axis)
        canvas.drawLine(plot.left, plot.top, plot.left, plot.bottom, axis)

        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (c in snapshot.matrixSample.take(360)) {
            dotPaint.color = when (c.quadrant) {
                ChurnQuadrant.HIGH_CLV_HIGH_RISK -> Color.argb(200, 225, 29, 72)
                ChurnQuadrant.HIGH_CLV_LOW_RISK -> Color.argb(190, 5, 150, 105)
                ChurnQuadrant.LOW_CLV_HIGH_RISK -> Color.argb(180, 217, 119, 6)
                ChurnQuadrant.LOW_CLV_LOW_RISK -> Color.argb(140, 100, 116, 139)
            }
            val cx = plot.left + c.calibratedChurnProb.toFloat().coerceIn(0f, 1f) * plot.width()
            val cy = plot.bottom - (c.predictedClv12m / maxClv).toFloat().coerceIn(0f, 1f) * plot.height()
            canvas.drawCircle(cx, cy, 2.6f, dotPaint)
        }

        canvas.drawText("VIP At-Risk", cutX + 6f, plot.top + 12f, boldPaint)
        canvas.drawText("Core Loyal", plot.left + 6f, plot.top + 12f, labelPaint)
        canvas.drawText("0% Churn Risk", plot.left, box.bottom - 7f, labelPaint)
        canvas.drawText("100% Churn Risk →", plot.right - 76f, box.bottom - 7f, labelPaint)
        canvas.drawText("12M CLV", box.left + 6f, plot.top + 14f, labelPaint)
    }

    private fun drawShapBarChartOnPdf(
        canvas: Canvas,
        box: RectF,
        snapshot: AnalyticsSnapshot,
        bodyPaint: Paint,
        labelPaint: Paint,
    ) {
        val bg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val border = Paint().apply {
            color = Color.rgb(203, 213, 225)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(box, 8f, 8f, bg)
        canvas.drawRoundRect(box, 8f, 8f, border)

        val drivers = snapshot.globalShapDrivers.take(7)
        val maxAbs = max(0.01, drivers.maxOfOrNull { it.meanAbsShap } ?: 1.0)
        val barLeft = box.left + 150f
        val maxBarW = box.right - barLeft - 56f
        val rowH = (box.height() - 28f) / max(1, drivers.size)

        val redBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(225, 29, 72) }
        val tealBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 118, 110) }

        drivers.forEachIndexed { idx, d ->
            val topY = box.top + 14f + idx * rowH
            canvas.drawText(d.displayName.take(22), box.left + 12f, topY + 13f, bodyPaint)
            val w = ((d.meanAbsShap / maxAbs).toFloat() * maxBarW).coerceAtLeast(4f)
            val paint = if (d.meanSignedShap >= 0) redBar else tealBar
            canvas.drawRoundRect(RectF(barLeft, topY + 3f, barLeft + w, topY + 16f), 4f, 4f, paint)
            canvas.drawText(Formatters.formatDecimal(d.meanAbsShap, 3), barLeft + w + 6f, topY + 13f, labelPaint)
        }
    }

    private fun drawRoiCurveOnPdf(
        canvas: Canvas,
        box: RectF,
        snapshot: AnalyticsSnapshot,
        labelPaint: Paint,
        boldPaint: Paint,
    ) {
        val bg = Paint().apply { color = Color.rgb(248, 250, 252) }
        val border = Paint().apply {
            color = Color.rgb(203, 213, 225)
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        canvas.drawRoundRect(box, 8f, 8f, bg)
        canvas.drawRoundRect(box, 8f, 8f, border)

        val curve = snapshot.roiCurve
        if (curve.size < 2) return
        val plot = RectF(box.left + 58f, box.top + 18f, box.right - 20f, box.bottom - 26f)
        val minVal = (curve.minOf { it.netRevenueSaved }).coerceAtMost(0.0)
        val maxVal = (curve.maxOf { it.netRevenueSaved }).coerceAtLeast(1.0)
        val range = max(1.0, maxVal - minVal)

        val zeroY = plot.bottom - ((0.0 - minVal) / range).toFloat() * plot.height()
        val zeroPaint = Paint().apply {
            color = Color.rgb(148, 163, 184)
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        }
        canvas.drawLine(plot.left, zeroY, plot.right, zeroY, zeroPaint)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 27, 75) }
        val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(217, 119, 6) }

        val path = Path()
        val opt = snapshot.optimalTargetPoint
        curve.forEachIndexed { i, pt ->
            val x = plot.left + (i.toFloat() / (curve.size - 1)) * plot.width()
            val y = plot.bottom - ((pt.netRevenueSaved - minVal) / range).toFloat() * plot.height()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)

        curve.forEachIndexed { i, pt ->
            val x = plot.left + (i.toFloat() / (curve.size - 1)) * plot.width()
            val y = plot.bottom - ((pt.netRevenueSaved - minVal) / range).toFloat() * plot.height()
            val isPeak = abs(pt.targetPct - opt.targetPct) < 0.1
            canvas.drawCircle(x, y, if (isPeak) 5f else 2.8f, if (isPeak) peakPaint else dotPaint)
            if (isPeak) {
                canvas.drawText("Peak ${pt.targetPct.toInt()}%", (x - 18f).coerceAtLeast(plot.left), (y - 8f).coerceAtLeast(box.top + 12f), boldPaint)
            }
        }

        val sym = snapshot.assumptions.currencySymbol
        canvas.drawText(Formatters.formatCurrency(maxVal, sym, true), box.left + 6f, plot.top + 8f, labelPaint)
        canvas.drawText(Formatters.formatCurrency(minVal, sym, true), box.left + 6f, plot.bottom, labelPaint)
        canvas.drawText("Top 5%", plot.left, box.bottom - 8f, labelPaint)
        canvas.drawText("Targeting Depth (% of Portfolio)", plot.centerX() - 55f, box.bottom - 8f, labelPaint)
        canvas.drawText("Top 50%", plot.right - 34f, box.bottom - 8f, labelPaint)
    }

    private fun escapeCsv(raw: String): String {
        return if (raw.contains(",") || raw.contains("\"") || raw.contains("\n")) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }
}
