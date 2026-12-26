package com.example.phonedoctor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.phonedoctor.core.Fmt
import com.example.phonedoctor.ui.theme.NumericStyle
import com.example.phonedoctor.ui.theme.PdColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ChartPoint(val x: Long, val y: Double)

/**
 * Hand-drawn time-series chart (no chart library). Breaks the line across gaps, shades
 * the area under it, draws optional event markers, and shows a value readout while the
 * user drags across it.
 */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    color: Color = PdColors.Accent,
    height: Dp = 170.dp,
    unit: String = "",
    decimals: Int = 1,
    markers: List<Long> = emptyList(),
    markerColor: Color = PdColors.Warn,
    yFloor: Double? = 0.0,
    gapMs: Long = 5 * 60_000L,
    xLabel: (Long) -> String = { Fmt.time(it) },
) {
    val measurer = rememberTextMeasurer()
    var selectedX by remember { mutableStateOf<Float?>(null) }
    val labelStyle = TextStyle(color = PdColors.TextTertiary, fontSize = 10.sp).merge(NumericStyle)
    val readoutStyle = TextStyle(color = PdColors.TextPrimary, fontSize = 12.sp).merge(NumericStyle)

    if (points.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("Not enough data yet", style = MaterialTheme.typography.bodySmall, color = PdColors.TextTertiary)
        }
        return
    }
    val sorted = remember(points) { points.sortedBy { it.x } }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .testTag("chart")
            .pointerInput(sorted) {
                detectHorizontalDragGestures(
                    onDragStart = { selectedX = it.x },
                    onDragEnd = { selectedX = null },
                    onDragCancel = { selectedX = null },
                    onHorizontalDrag = { change, _ -> selectedX = change.position.x },
                )
            }
            .pointerInput(sorted) {
                detectTapGestures(onPress = {
                    selectedX = it.x
                    tryAwaitRelease()
                    selectedX = null
                })
            },
    ) {
        val leftPad = 4.dp.toPx()
        val rightPad = 40.dp.toPx()
        val topPad = 18.dp.toPx()
        val bottomPad = 18.dp.toPx()
        val w = size.width - leftPad - rightPad
        val h = size.height - topPad - bottomPad

        val minX = sorted.first().x
        val maxX = sorted.last().x
        val rawMinY = sorted.minOf { it.y }
        val rawMaxY = sorted.maxOf { it.y }
        var minY = if (yFloor != null) min(yFloor, rawMinY) else rawMinY
        var maxY = rawMaxY
        if (maxY - minY < 1e-6) { maxY += 1.0; minY -= if (yFloor != null && minY <= yFloor) 0.0 else 1.0 }
        val padY = (maxY - minY) * 0.08
        maxY += padY
        if (yFloor == null) minY -= padY

        fun px(x: Long) = leftPad + if (maxX == minX) 0f else (x - minX).toFloat() / (maxX - minX) * w
        fun py(y: Double) = topPad + h - ((y - minY) / (maxY - minY)).toFloat() * h

        // Grid + y labels
        val gridColor = PdColors.OutlineSoft
        for (i in 0..3) {
            val gy = topPad + h * i / 3f
            drawLine(gridColor, Offset(leftPad, gy), Offset(leftPad + w, gy), strokeWidth = 1.dp.toPx())
            val v = maxY - (maxY - minY) * i / 3.0
            val t = measurer.measure(Fmt.num(v, if (abs(maxY - minY) < 10) 1 else 0), labelStyle)
            drawText(t, topLeft = Offset(leftPad + w + 6.dp.toPx(), gy - t.size.height / 2f))
        }
        // X labels
        val startLabel = measurer.measure(xLabel(minX), labelStyle)
        val endLabel = measurer.measure(xLabel(maxX), labelStyle)
        drawText(startLabel, topLeft = Offset(leftPad, topPad + h + 4.dp.toPx()))
        drawText(endLabel, topLeft = Offset(leftPad + w - endLabel.size.width, topPad + h + 4.dp.toPx()))

        // Line + area, broken at gaps
        val line = Path()
        val area = Path()
        var segStartX = 0f
        var prev: ChartPoint? = null
        sorted.forEach { p ->
            val x = px(p.x); val y = py(p.y)
            val newSegment = prev == null || p.x - prev!!.x > gapMs
            if (newSegment) {
                if (prev != null) { area.lineTo(px(prev!!.x), topPad + h); area.lineTo(segStartX, topPad + h); area.close() }
                line.moveTo(x, y); area.moveTo(x, y); segStartX = x
            } else {
                line.lineTo(x, y); area.lineTo(x, y)
            }
            prev = p
        }
        prev?.let { area.lineTo(px(it.x), topPad + h); area.lineTo(segStartX, topPad + h); area.close() }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f)), startY = topPad, endY = topPad + h))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Markers (e.g. throttling) as dashed verticals
        markers.filter { it in minX..maxX }.forEach { m ->
            val x = px(m)
            drawLine(
                markerColor.copy(alpha = 0.7f), Offset(x, topPad), Offset(x, topPad + h),
                strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
            drawCircle(markerColor, radius = 3.dp.toPx(), center = Offset(x, topPad))
        }

        // Selection readout
        selectedX?.let { sx ->
            val nearest = sorted.minByOrNull { abs(px(it.x) - sx) } ?: return@let
            val x = px(nearest.x); val y = py(nearest.y)
            drawLine(PdColors.TextTertiary, Offset(x, topPad), Offset(x, topPad + h), strokeWidth = 1.dp.toPx())
            drawCircle(PdColors.Background, radius = 5.dp.toPx(), center = Offset(x, y))
            drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(x, y))
            val label = measurer.measure("${Fmt.num(nearest.y, decimals)} $unit · ${xLabel(nearest.x)}", readoutStyle)
            val lx = (x - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawRoundRect(
                PdColors.SurfaceHigh, topLeft = Offset(lx - 6.dp.toPx(), 0f),
                size = Size(label.size.width + 12.dp.toPx(), label.size.height.toFloat()), cornerRadius = CornerRadius(6.dp.toPx()),
            )
            drawText(label, topLeft = Offset(lx, 0f))
        }
    }
}

/** Tiny trend line for cards. */
@Composable
fun Sparkline(values: List<Double>, modifier: Modifier = Modifier, color: Color = PdColors.Accent) {
    if (values.size < 2) return
    Canvas(modifier) {
        val mn = values.min(); val mx = values.max()
        val range = if (mx - mn < 1e-9) 1.0 else mx - mn
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = size.height - ((v - mn) / range).toFloat() * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Health score ring: track + coloured arc + number. */
@Composable
fun HealthRing(score: Int?, modifier: Modifier = Modifier, size: Dp = 112.dp) {
    val color = when {
        score == null -> PdColors.TextTertiary
        score >= 85 -> PdColors.Accent
        score >= 70 -> PdColors.Good
        score >= 50 -> PdColors.Warn
        else -> PdColors.Bad
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 10.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(PdColors.SurfaceHigh, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (score != null) {
                drawArc(color, startAngle = 135f, sweepAngle = 270f * max(score, 1) / 100f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Text(
            score?.toString() ?: "—",
            style = MaterialTheme.typography.headlineMedium.merge(NumericStyle),
            color = PdColors.TextPrimary,
        )
    }
}
