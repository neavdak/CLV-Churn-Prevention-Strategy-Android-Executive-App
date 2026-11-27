package com.example.mbaanalysis.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mbaanalysis.engine.Formatters
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.GlobalShapDriver
import com.example.mbaanalysis.model.ModelAblationMetrics
import com.example.mbaanalysis.model.RoiDepthPoint
import com.example.mbaanalysis.model.ShapFeatureImpact
import com.example.mbaanalysis.model.TemporalHeatmapData
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@Composable
fun PrioritizationMatrixChart(
    points: List<CustomerRecord>,
    clvCutoff: Double,
    riskCutoff: Double,
    currencySymbol: String,
    selectedQuadrant: ChurnQuadrant?,
    onSelectCustomer: (CustomerRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxClv = remember(points, clvCutoff) {
        max(clvCutoff * 2.2, (points.maxOfOrNull { it.predictedClv12m } ?: 100.0) * 1.05)
    }
    var inspectedPoint by remember(points) { mutableStateOf<CustomerRecord?>(null) }

    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 22.dp)
                    .pointerInput(points, maxClv) {
                        detectTapGestures { tap ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            var best: CustomerRecord? = null
                            var bestDist = Float.MAX_VALUE
                            for (p in points) {
                                val px = (p.calibratedChurnProb.toFloat().coerceIn(0f, 1f)) * w
                                val py = (1f - (p.predictedClv12m / maxClv).toFloat().coerceIn(0f, 1f)) * h
                                val d = hypot(px - tap.x, py - tap.y)
                                if (d < bestDist) {
                                    bestDist = d
                                    best = p
                                }
                            }
                            if (best != null && bestDist < 54f) {
                                inspectedPoint = best
                            } else {
                                inspectedPoint = null
                            }
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val cutX = (riskCutoff.toFloat().coerceIn(0.05f, 0.95f)) * w
                val cutY = (1f - (clvCutoff / maxClv).toFloat().coerceIn(0.05f, 0.95f)) * h

                // Subtle quadrant background tints
                drawRect(
                    color = ExecutiveColors.Emerald.copy(alpha = 0.05f),
                    topLeft = Offset(0f, 0f),
                    size = Size(cutX, cutY),
                )
                drawRect(
                    color = ExecutiveColors.Crimson.copy(alpha = 0.08f),
                    topLeft = Offset(cutX, 0f),
                    size = Size(w - cutX, cutY),
                )
                drawRect(
                    color = ExecutiveColors.Slate.copy(alpha = 0.04f),
                    topLeft = Offset(0f, cutY),
                    size = Size(cutX, h - cutY),
                )
                drawRect(
                    color = ExecutiveColors.Amber.copy(alpha = 0.06f),
                    topLeft = Offset(cutX, cutY),
                    size = Size(w - cutX, h - cutY),
                )

                // Subtle grid lines
                for (i in 1..3) {
                    val gx = w * (i / 4f)
                    val gy = h * (i / 4f)
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                }

                // Scatter points
                for (p in points) {
                    val x = (p.calibratedChurnProb.toFloat().coerceIn(0f, 1f)) * w
                    val y = (1f - (p.predictedClv12m / maxClv).toFloat().coerceIn(0f, 1f)) * h
                    val dimmed = selectedQuadrant != null && p.quadrant != selectedQuadrant
                    val pointColor = p.quadrant.accentColor().copy(alpha = if (dimmed) 0.14f else 0.72f)
                    drawCircle(
                        color = pointColor,
                        radius = if (p == inspectedPoint) 8.5f else 4.2f,
                        center = Offset(x, y),
                    )
                    if (p == inspectedPoint) {
                        drawCircle(
                            color = Color.White,
                            radius = 10.5f,
                            center = Offset(x, y),
                            style = Stroke(width = 2.5f),
                        )
                    }
                }

                // Dashed median cutoffs
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                drawLine(
                    color = crosshairColor,
                    start = Offset(cutX, 0f),
                    end = Offset(cutX, h),
                    strokeWidth = 2.2f,
                    pathEffect = dash,
                )
                drawLine(
                    color = crosshairColor,
                    start = Offset(0f, cutY),
                    end = Offset(w, cutY),
                    strokeWidth = 2.2f,
                    pathEffect = dash,
                )
            }

            // Corner Quadrant Micro-Labels
            Text(
                text = "CORE LOYAL",
                style = MaterialTheme.typography.labelSmall,
                color = ExecutiveColors.Emerald,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            )
            Text(
                text = "VIP AT-RISK (PRIORITY)",
                style = MaterialTheme.typography.labelSmall,
                color = ExecutiveColors.Crimson,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
            )
            Text(
                text = "0% Risk  ←  Calibrated Churn Probability  →  100%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp),
            )
        }

        if (inspectedPoint != null) {
            val pt = inspectedPoint!!
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                onClick = { onSelectCustomer(pt) },
                shape = RoundedCornerShape(12.dp),
                color = pt.quadrant.accentColor().copy(alpha = 0.10f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${pt.id} • ${pt.quadrant.shortLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Churn ${Formatters.formatPercent(pt.calibratedChurnProb)} • 12M CLV ${Formatters.formatCurrency(pt.predictedClv12m, currencySymbol)} • Risk ${Formatters.formatCurrency(pt.expectedRevenueAtRisk, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Inspect →",
                        style = MaterialTheme.typography.labelMedium,
                        color = pt.quadrant.accentColor(),
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap any customer dot to inspect • Median cutoffs: Risk ${Formatters.formatPercent(riskCutoff)}, CLV ${Formatters.formatCurrency(clvCutoff, currencySymbol)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RoiSensitivityChart(
    curve: List<RoiDepthPoint>,
    currentTargetPct: Double,
    optimalTargetPct: Double,
    currencySymbol: String,
    modifier: Modifier = Modifier,
) {
    if (curve.isEmpty()) return
    val maxY = remember(curve) {
        max(
            1.0,
            curve.maxOf { max(it.grossRevenueSaved, max(it.discountCost, it.netRevenueSaved)) } * 1.12,
        )
    }
    val minY = remember(curve) {
        min(0.0, curve.minOf { it.netRevenueSaved } * 1.1)
    }
    val spanY = (maxY - minY).coerceAtLeast(1.0)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val markerColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LegendDot("Gross Saved", ExecutiveColors.Teal)
            LegendDot("Discount Cost", ExecutiveColors.Amber)
            LegendDot("Net Saved", ExecutiveColors.IndigoBright)
        }
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                fun xForPct(pct: Double): Float = (((pct - 5.0) / 45.0).toFloat().coerceIn(0f, 1f)) * w
                fun yForVal(v: Double): Float = (1f - ((v - minY) / spanY).toFloat().coerceIn(0f, 1f)) * h

                // Grid & zero line
                for (i in 0..4) {
                    val gy = h * (i / 4f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                }
                if (minY < 0.0) {
                    val zeroY = yForVal(0.0)
                    drawLine(
                        color = ExecutiveColors.Crimson.copy(alpha = 0.4f),
                        start = Offset(0f, zeroY),
                        end = Offset(w, zeroY),
                        strokeWidth = 1.5f,
                    )
                }

                // Current target vertical dashed line
                val curX = xForPct(currentTargetPct)
                drawLine(
                    color = markerColor.copy(alpha = 0.7f),
                    start = Offset(curX, 0f),
                    end = Offset(curX, h),
                    strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )

                fun drawCurve(color: Color, strokeWidth: Float, selector: (RoiDepthPoint) -> Double) {
                    val path = Path()
                    curve.forEachIndexed { idx, pt ->
                        val x = xForPct(pt.targetPct)
                        val y = yForVal(selector(pt))
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    curve.forEach { pt ->
                        drawCircle(
                            color = color,
                            radius = 5f,
                            center = Offset(xForPct(pt.targetPct), yForVal(selector(pt))),
                        )
                    }
                }

                drawCurve(ExecutiveColors.Teal, 4f) { it.grossRevenueSaved }
                drawCurve(ExecutiveColors.Amber, 4f) { it.discountCost }
                drawCurve(ExecutiveColors.IndigoBright, 6f) { it.netRevenueSaved }

                // Highlight optimal peak
                val opt = curve.minByOrNull { abs(it.targetPct - optimalTargetPct) }
                if (opt != null) {
                    val ox = xForPct(opt.targetPct)
                    val oy = yForVal(opt.netRevenueSaved)
                    drawCircle(color = ExecutiveColors.Emerald, radius = 9f, center = Offset(ox, oy))
                    drawCircle(color = Color.White, radius = 4f, center = Offset(ox, oy))
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "5% Top Risk",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Peak Net Saved: ${Formatters.formatCurrency(curve.maxOf { it.netRevenueSaved }, currencySymbol, compact = true)} @ ${optimalTargetPct.toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = ExecutiveColors.Emerald,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "50% Depth",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ShapSummaryBarChart(
    drivers: List<GlobalShapDriver>,
    modifier: Modifier = Modifier,
) {
    if (drivers.isEmpty()) return
    val maxAbs = remember(drivers) { drivers.maxOf { it.meanAbsShap }.coerceAtLeast(0.05) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        drivers.forEach { d ->
            val isRisk = d.meanSignedShap >= 0
            val barColor = if (isRisk) ExecutiveColors.Crimson else ExecutiveColors.Teal
            val fraction = (d.meanAbsShap / maxAbs).toFloat().coerceIn(0.05f, 1f)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = d.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${if (isRisk) "+" else "-"}${Formatters.formatDecimal(d.meanAbsShap, 2)} |SHAP|",
                        style = MaterialTheme.typography.labelSmall,
                        color = barColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(barColor),
                    )
                }
            }
        }
    }
}

@Composable
fun LocalShapForceList(
    drivers: List<ShapFeatureImpact>,
    modifier: Modifier = Modifier,
) {
    val maxAbs = remember(drivers) { (drivers.maxOfOrNull { abs(it.impact) } ?: 1.0).coerceAtLeast(0.1) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        drivers.take(6).forEach { d ->
            val isRisk = d.impact >= 0
            val color = if (isRisk) ExecutiveColors.Crimson else ExecutiveColors.Emerald
            val frac = (abs(d.impact) / maxAbs).toFloat().coerceIn(0.06f, 1f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1.1f)) {
                    Text(
                        text = d.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = d.valueLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(color),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = String.format(java.util.Locale.US, "%+.2f", d.impact),
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(42.dp),
                )
            }
        }
    }
}

@Composable
fun TemporalHeatmapChart(
    heatmap: TemporalHeatmapData,
    modifier: Modifier = Modifier,
) {
    if (heatmap.channels.isEmpty() || heatmap.matrix.isEmpty()) return
    var selectedCell by remember(heatmap) { mutableStateOf<Triple<Int, Int, Float>?>(null) }

    Column(modifier = modifier.fillMaxWidth()) {
        heatmap.channels.forEachIndexed { rowIdx, channelName ->
            val values = heatmap.matrix[rowIdx]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = channelName.substringBefore(" "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(86.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .pointerInput(values) {
                            detectTapGestures { offset ->
                                val col = ((offset.x / size.width.coerceAtLeast(1)) * values.size)
                                    .toInt()
                                    .coerceIn(0, values.lastIndex)
                                selectedCell = Triple(rowIdx, col, values[col])
                            }
                        },
                ) {
                    val cellW = size.width / values.size
                    val cellH = size.height
                    values.forEachIndexed { colIdx, v ->
                        val color = heatColor(v)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(colIdx * cellW + 0.8f, 0f),
                            size = Size((cellW - 1.6f).coerceAtLeast(1f), cellH),
                            cornerRadius = CornerRadius(3f, 3f),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 92.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("D-29", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("D-15", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("D-0 (Expiry)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Low ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(8.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFFEF08A), Color(0xFFF97316), Color(0xFFB91C1C))
                            )
                        ),
                )
                Text(" High |SHAP|", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selectedCell != null) {
                val (r, c, v) = selectedCell!!
                Text(
                    text = "${heatmap.channels[r].substringBefore(" ")} @ ${heatmap.dayLabels.getOrElse(c) { "D" }}: ${Formatters.formatDecimal(v.toDouble(), 2)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ExecutiveColors.Crimson,
                    fontWeight = FontWeight.SemiBold,
                )
            } else {
                Text(
                    text = "Tap any cell to inspect",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun AblationCurvesChart(
    baseline: ModelAblationMetrics,
    hybrid: ModelAblationMetrics,
    showRoc: Boolean,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val basePoints = if (showRoc) baseline.rocPoints else baseline.prPoints
    val hybridPoints = if (showRoc) hybrid.rocPoints else hybrid.prPoints

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LegendDot(
                "Hybrid (${Formatters.formatDecimal(if (showRoc) hybrid.rocAuc else hybrid.prAuc, 3)})",
                ExecutiveColors.IndigoBright,
            )
            LegendDot(
                "ResNet Base (${Formatters.formatDecimal(if (showRoc) baseline.rocAuc else baseline.prAuc, 3)})",
                ExecutiveColors.Slate,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(12.dp),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                for (i in 1..3) {
                    drawLine(gridColor, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), strokeWidth = 1f)
                }

                if (showRoc) {
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, h),
                        end = Offset(w, 0f),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
                    )
                }

                fun drawCurve(pts: List<Pair<Float, Float>>, color: Color, stroke: Float) {
                    if (pts.isEmpty()) return
                    val path = Path()
                    pts.forEachIndexed { idx, (xNorm, yNorm) ->
                        val x = xNorm.coerceIn(0f, 1f) * w
                        val y = (1f - yNorm.coerceIn(0f, 1f)) * h
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                drawCurve(basePoints, ExecutiveColors.Slate, 4f)
                drawCurve(hybridPoints, ExecutiveColors.IndigoBright, 6f)
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (showRoc) "X: False Positive Rate • Y: True Positive Rate" else "X: Recall • Y: Precision",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun MiniSparkline(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    if (values.isEmpty()) return
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path()
        values.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / max(1, values.lastIndex)) * w
            val y = (1f - v.coerceIn(0f, 1f)) * h
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun heatColor(intensity: Float): Color {
    val t = intensity.coerceIn(0f, 1f)
    return if (t < 0.5f) {
        val k = t / 0.5f
        lerpColor(Color(0xFFFEF08A), Color(0xFFF97316), k)
    } else {
        val k = (t - 0.5f) / 0.5f
        lerpColor(Color(0xFFF97316), Color(0xFFB91C1C), k)
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    return Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = 1f,
    )
}
