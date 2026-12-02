package com.example.mbaanalysis.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.mbaanalysis.model.CalibrationBin
import com.example.mbaanalysis.model.ChurnQuadrant
import com.example.mbaanalysis.model.CustomerRecord
import com.example.mbaanalysis.model.GainLiftPoint
import com.example.mbaanalysis.model.GlobalShapDriver
import com.example.mbaanalysis.model.ModelAblationMetrics
import com.example.mbaanalysis.model.RoiDepthPoint
import com.example.mbaanalysis.model.ShapFeatureImpact
import com.example.mbaanalysis.model.SurvivalCurveSeries
import com.example.mbaanalysis.model.TemporalHeatmapData
import com.example.mbaanalysis.ui.theme.ExecutiveColors
import com.example.mbaanalysis.ui.theme.accentColor
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

    val entrance = remember(points) { Animatable(0f) }
    LaunchedEffect(points) {
        entrance.snapTo(0f)
        entrance.animateTo(1f, animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing))
    }

    val dimmedAlpha by animateFloatAsState(
        targetValue = if (selectedQuadrant != null) 0.13f else 0.75f,
        animationSpec = tween(260),
        label = "quadrantDimAlpha",
    )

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
                            inspectedPoint = if (best != null && bestDist < 54f) best else null
                        }
                    },
            ) {
                val w = size.width
                val h = size.height
                val anim = entrance.value
                val cutX = (riskCutoff.toFloat().coerceIn(0.05f, 0.95f)) * w
                val cutY = (1f - (clvCutoff / maxClv).toFloat().coerceIn(0.05f, 0.95f)) * h

                drawRect(
                    color = ExecutiveColors.Emerald.copy(alpha = if (selectedQuadrant == ChurnQuadrant.HIGH_CLV_LOW_RISK) 0.14f else 0.05f),
                    topLeft = Offset(0f, 0f),
                    size = Size(cutX, cutY),
                )
                drawRect(
                    color = ExecutiveColors.Crimson.copy(alpha = if (selectedQuadrant == ChurnQuadrant.HIGH_CLV_HIGH_RISK) 0.18f else 0.08f),
                    topLeft = Offset(cutX, 0f),
                    size = Size(w - cutX, cutY),
                )
                drawRect(
                    color = ExecutiveColors.Slate.copy(alpha = if (selectedQuadrant == ChurnQuadrant.LOW_CLV_LOW_RISK) 0.12f else 0.04f),
                    topLeft = Offset(0f, cutY),
                    size = Size(cutX, h - cutY),
                )
                drawRect(
                    color = ExecutiveColors.Amber.copy(alpha = if (selectedQuadrant == ChurnQuadrant.LOW_CLV_HIGH_RISK) 0.15f else 0.06f),
                    topLeft = Offset(cutX, cutY),
                    size = Size(w - cutX, h - cutY),
                )

                for (i in 1..3) {
                    val gx = w * (i / 4f)
                    val gy = h * (i / 4f)
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                }

                for (p in points) {
                    val targetX = (p.calibratedChurnProb.toFloat().coerceIn(0f, 1f)) * w
                    val targetY = (1f - (p.predictedClv12m / maxClv).toFloat().coerceIn(0f, 1f)) * h
                    val x = cutX + (targetX - cutX) * anim
                    val y = cutY + (targetY - cutY) * anim
                    val isDimmed = selectedQuadrant != null && p.quadrant != selectedQuadrant
                    val alpha = if (isDimmed) dimmedAlpha else 0.78f
                    val pointColor = p.quadrant.accentColor().copy(alpha = alpha * anim)
                    val baseR = if (p == inspectedPoint) 8.5f else if (!isDimmed && selectedQuadrant != null) 5.2f else 4.2f
                    drawCircle(
                        color = pointColor,
                        radius = baseR * (0.4f + 0.6f * anim),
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

        val currentPt = inspectedPoint
        if (currentPt != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                onClick = { onSelectCustomer(currentPt) },
                shape = RoundedCornerShape(12.dp),
                color = currentPt.quadrant.accentColor().copy(alpha = 0.10f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${currentPt.id} • ${currentPt.quadrant.shortLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Churn ${Formatters.formatPercent(currentPt.calibratedChurnProb)} • 12M CLV ${Formatters.formatCurrency(currentPt.predictedClv12m, currencySymbol)} • Risk ${Formatters.formatCurrency(currentPt.expectedRevenueAtRisk, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "Inspect →",
                        style = MaterialTheme.typography.labelMedium,
                        color = currentPt.quadrant.accentColor(),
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

    val sweep = remember(curve) { Animatable(0f) }
    LaunchedEffect(curve) {
        sweep.snapTo(0f)
        sweep.animateTo(1f, animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing))
    }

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
                val progress = sweep.value

                fun xForPct(pct: Double): Float = (((pct - 5.0) / 45.0).toFloat().coerceIn(0f, 1f)) * w
                fun yForVal(v: Double): Float = (1f - ((v - minY) / spanY).toFloat().coerceIn(0f, 1f)) * h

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

                val curX = xForPct(currentTargetPct)
                drawLine(
                    color = markerColor.copy(alpha = 0.7f),
                    start = Offset(curX, 0f),
                    end = Offset(curX, h),
                    strokeWidth = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                )

                val visibleCount = max(1, (curve.size * progress).roundToInt().coerceIn(1, curve.size))
                fun drawCurve(color: Color, strokeWidth: Float, selector: (RoiDepthPoint) -> Double) {
                    val path = Path()
                    for (idx in 0 until visibleCount) {
                        val pt = curve[idx]
                        val x = xForPct(pt.targetPct)
                        val y = yForVal(selector(pt))
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    for (idx in 0 until visibleCount) {
                        val pt = curve[idx]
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

                if (progress > 0.85f) {
                    val opt = curve.minByOrNull { abs(it.targetPct - optimalTargetPct) }
                    if (opt != null) {
                        val ox = xForPct(opt.targetPct)
                        val oy = yForVal(opt.netRevenueSaved)
                        drawCircle(color = ExecutiveColors.Emerald, radius = 9f, center = Offset(ox, oy))
                        drawCircle(color = Color.White, radius = 4f, center = Offset(ox, oy))
                    }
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
            val targetFraction = (d.meanAbsShap / maxAbs).toFloat().coerceIn(0.05f, 1f)
            val animFraction by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                label = "globalShapBar_${d.feature}",
            )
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
                            .fillMaxWidth(animFraction)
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
            val targetFrac = (abs(d.impact) / maxAbs).toFloat().coerceIn(0.06f, 1f)
            val animFrac by animateFloatAsState(
                targetValue = targetFrac,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing),
                label = "localShap_${d.feature}",
            )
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
                            .fillMaxWidth(animFrac)
                            .height(8.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(color),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = String.format(Locale.US, "%+.2f", d.impact),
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
            val picked = selectedCell
            if (picked != null) {
                val (r, c, v) = picked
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

    val sweep = remember(showRoc, hybrid) { Animatable(0f) }
    LaunchedEffect(showRoc, hybrid) {
        sweep.snapTo(0f)
        sweep.animateTo(1f, animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing))
    }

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
                "Baseline (${Formatters.formatDecimal(if (showRoc) baseline.rocAuc else baseline.prAuc, 3)})",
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
                val anim = sweep.value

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
                    val count = max(1, (pts.size * anim).roundToInt().coerceIn(1, pts.size))
                    val path = Path()
                    for (idx in 0 until count) {
                        val (xNorm, yNorm) = pts[idx]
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

/**
 * Interactive 30-day customer engagement + estimated daily churn risk timeline (D-29 to D-0).
 * Tap or drag across the chart to inspect any day's engagement and risk score.
 */
@Composable
fun CustomerTimelineChart(
    engagement30d: List<Float>,
    finalChurnProb: Double,
    modifier: Modifier = Modifier,
) {
    if (engagement30d.isEmpty()) return

    val riskTrajectory = remember(engagement30d, finalChurnProb) {
        val baseStart = (finalChurnProb * 0.65).coerceIn(0.05, 0.85)
        engagement30d.mapIndexed { idx, eng ->
            val progress = idx.toFloat() / max(1, engagement30d.lastIndex)
            val dropPenalty = (1f - eng) * 0.25f
            val r = baseStart + (finalChurnProb - baseStart) * progress + dropPenalty * (progress - 0.5f)
            r.toFloat().coerceIn(0.02f, 0.98f)
        }
    }

    var selectedDay by remember(engagement30d) { mutableIntStateOf(engagement30d.lastIndex) }
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot("Engagement", ExecutiveColors.Teal)
                LegendDot("Est. Churn Risk", ExecutiveColors.Crimson)
            }
            val dayLabel = "D-${engagement30d.lastIndex - selectedDay}"
            Text(
                text = "$dayLabel • Eng ${(engagement30d[selectedDay] * 100).roundToInt()}% • Risk ${(riskTrajectory[selectedDay] * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = ExecutiveColors.Crimson,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 10.dp)
                .pointerInput(engagement30d) {
                    detectTapGestures { offset ->
                        val idx = ((offset.x / size.width.coerceAtLeast(1)) * engagement30d.lastIndex)
                            .roundToInt()
                            .coerceIn(0, engagement30d.lastIndex)
                        selectedDay = idx
                    }
                }
                .pointerInput(engagement30d) {
                    detectHorizontalDragGestures { change, _ ->
                        val idx = ((change.position.x / size.width.coerceAtLeast(1)) * engagement30d.lastIndex)
                            .roundToInt()
                            .coerceIn(0, engagement30d.lastIndex)
                        selectedDay = idx
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val denom = max(1, engagement30d.lastIndex).toFloat()

            drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1f)

            fun drawSeries(vals: List<Float>, color: Color, stroke: Float) {
                val path = Path()
                vals.forEachIndexed { i, v ->
                    val x = (i / denom) * w
                    val y = (1f - v.coerceIn(0f, 1f)) * h
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            drawSeries(engagement30d, ExecutiveColors.Teal, 4f)
            drawSeries(riskTrajectory, ExecutiveColors.Crimson, 4.5f)

            val selX = (selectedDay / denom) * w
            val engY = (1f - engagement30d[selectedDay].coerceIn(0f, 1f)) * h
            val riskY = (1f - riskTrajectory[selectedDay].coerceIn(0f, 1f)) * h
            drawLine(
                color = gridColor,
                start = Offset(selX, 0f),
                end = Offset(selX, h),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f),
            )
            drawCircle(ExecutiveColors.Teal, radius = 6f, center = Offset(selX, engY))
            drawCircle(ExecutiveColors.Crimson, radius = 6.5f, center = Offset(selX, riskY))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("D-29", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Drag or tap timeline to scrub", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("D-0 (Now)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun GainLiftCurveChart(
    points: List<GainLiftPoint>,
    liftAtTop10: Double,
    modifier: Modifier = Modifier,
) {
    if (points.size < 2) return
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val animProgress = remember(points) { Animatable(0f) }
    LaunchedEffect(points) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    val top20Capture = points.firstOrNull { it.populationPct >= 0.19f }?.capturedChurnPct ?: 0f

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LegendDot("Model Cumulative Gain", ExecutiveColors.IndigoBright)
            LegendDot("Random Targeting (1.0×)", gridColor)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Top 10% Lift: ${Formatters.formatDecimal(liftAtTop10, 2)}×  •  Top 20% captures ${Formatters.formatPercent(top20Capture.toDouble())} of all churners",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = ExecutiveColors.Emerald,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp),
        ) {
            val leftPad = 14f
            val bottomPad = 14f
            val w = size.width - leftPad * 2f
            val h = size.height - bottomPad * 2f

            // Grid lines
            for (g in 1..4) {
                val y = bottomPad + h * (1f - g / 4f)
                drawLine(gridColor.copy(alpha = 0.45f), Offset(leftPad, y), Offset(leftPad + w, y), 1.5f)
            }
            // Random diagonal
            drawLine(
                color = gridColor,
                start = Offset(leftPad, bottomPad + h),
                end = Offset(leftPad + w, bottomPad),
                strokeWidth = 3f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )

            val p = animProgress.value
            val linePath = Path()
            val fillPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = leftPad + pt.populationPct.coerceIn(0f, 1f) * w
                val y = bottomPad + h - (pt.capturedChurnPct.coerceIn(0f, 1f) * p) * h
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, bottomPad + h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(leftPad + w, bottomPad + h)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    listOf(ExecutiveColors.IndigoBright.copy(alpha = 0.24f), Color.Transparent),
                ),
            )
            drawPath(
                path = linePath,
                color = ExecutiveColors.IndigoBright,
                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Highlight top-10% dot
            points.getOrNull(1)?.let { pt10 ->
                val x10 = leftPad + pt10.populationPct * w
                val y10 = bottomPad + h - (pt10.capturedChurnPct * p) * h
                drawCircle(ExecutiveColors.Emerald, radius = 8f, center = Offset(x10, y10))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0% Population", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Deciles Ranked by Risk", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("100%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CalibrationReliabilityChart(
    bins: List<CalibrationBin>,
    ece: Double,
    brierScore: Double,
    modifier: Modifier = Modifier,
) {
    if (bins.isEmpty()) return
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val animProgress = remember(bins) { Animatable(0f) }
    LaunchedEffect(bins) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LegendDot("Observed vs. Predicted", ExecutiveColors.Teal)
            LegendDot("Perfect Calibration", gridColor)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Expected Calibration Error (ECE): ${Formatters.formatDecimal(ece, 4)}  •  Brier Score: ${Formatters.formatDecimal(brierScore, 4)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp),
        ) {
            val pad = 16f
            val w = size.width - pad * 2f
            val h = size.height - pad * 2f

            // Reference perfect calibration line y = x
            drawLine(
                color = gridColor,
                start = Offset(pad, pad + h),
                end = Offset(pad + w, pad),
                strokeWidth = 3f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
            )

            val p = animProgress.value
            val path = Path()
            bins.forEachIndexed { i, bin ->
                val x = pad + bin.meanPredictedProb.coerceIn(0f, 1f) * w
                val y = pad + h - (bin.actualChurnRate.coerceIn(0f, 1f) * p) * h
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = ExecutiveColors.Teal,
                style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val maxCnt = bins.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
            bins.forEach { bin ->
                val x = pad + bin.meanPredictedProb.coerceIn(0f, 1f) * w
                val y = pad + h - (bin.actualChurnRate.coerceIn(0f, 1f) * p) * h
                val r = 5f + (bin.count.toFloat() / maxCnt) * 6f
                drawCircle(ExecutiveColors.Teal.copy(alpha = 0.85f), radius = r, center = Offset(x, y))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0% Pred", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Predicted Churn Probability →", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("100% Pred", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CohortSurvivalCurveChart(
    series: List<SurvivalCurveSeries>,
    modifier: Modifier = Modifier,
) {
    if (series.isEmpty()) return
    val palette = listOf(ExecutiveColors.Crimson, ExecutiveColors.Amber, ExecutiveColors.Emerald, ExecutiveColors.IndigoBright)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val animProgress = remember(series) { Animatable(0f) }
    LaunchedEffect(series) {
        animProgress.snapTo(0f)
        animProgress.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
    }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            series.forEachIndexed { idx, s ->
                LegendDot("${s.label} (${s.accountCount})", palette[idx % palette.size])
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp),
        ) {
            val pad = 14f
            val w = size.width - pad * 2f
            val h = size.height - pad * 2f

            for (g in 0..4) {
                val y = pad + h * (g / 4f)
                drawLine(gridColor.copy(alpha = 0.45f), Offset(pad, y), Offset(pad + w, y), 1.5f)
            }

            val p = animProgress.value
            val maxMonth = 72f
            series.forEachIndexed { idx, s ->
                val color = palette[idx % palette.size]
                val path = Path()
                s.points.forEachIndexed { i, pt ->
                    val x = pad + (pt.tenureMonth / maxMonth).coerceIn(0f, 1f) * w
                    val targetY = pad + h * (1f - pt.survivalRate.coerceIn(0f, 1f))
                    val y = pad + (targetY - pad) * p
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Month 0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Month 24", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Month 48", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Month 72", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
