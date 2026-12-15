package com.nexora.connect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max

private fun labelPaint(color: Color): android.graphics.Paint {
    val p = android.graphics.Paint()
    p.isAntiAlias = true
    p.textSize = 26f
    p.color = android.graphics.Color.argb(
        (color.alpha * 255).toInt(),
        (color.red * 255).toInt(),
        (color.green * 255).toInt(),
        (color.blue * 255).toInt()
    )
    return p
}

// Line chart of real samples. Several series share one scale.
@Composable
fun LineChart(
    series: List<List<Float>>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 96.dp
) {
    val grid = NX.Border.copy(alpha = 0.6f)
    val txt = NX.Sub
    Canvas(modifier = modifier.fillMaxWidth().height(chartHeight)) {
        val w = size.width
        val h = size.height
        var maxV = 1f
        for (s in series) for (v in s) maxV = max(maxV, v)
        for (i in 0..3) {
            drawLine(grid, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), strokeWidth = 1f)
        }
        series.forEachIndexed { si, s ->
            if (s.size > 1) {
                val path = Path()
                val fill = Path()
                s.forEachIndexed { i, v ->
                    val x = w * i / (s.size - 1)
                    val y = h - (v / maxV) * (h - 8f) - 4f
                    if (i == 0) {
                        path.moveTo(x, y)
                        fill.moveTo(x, h)
                        fill.lineTo(x, y)
                    } else {
                        path.lineTo(x, y)
                        fill.lineTo(x, y)
                    }
                }
                fill.lineTo(w, h)
                fill.close()
                drawPath(fill, brush = Brush.verticalGradient(listOf(colors[si].copy(alpha = 0.28f), Color.Transparent)))
                drawPath(path, colors[si], style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        val paint = labelPaint(txt)
        drawIntoCanvas { c -> c.nativeCanvas.drawText(fmtB(maxV.toLong()) + "/s", 6f, 26f, paint) }
    }
}

// Bar chart (one value per label), used for daily traffic.
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    color: Color,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 130.dp
) {
    val grid = NX.Border.copy(alpha = 0.6f)
    val txt = NX.Sub
    val paint = remember(txt) { labelPaint(txt) }
    Canvas(modifier = modifier.fillMaxWidth().height(chartHeight)) {
        val w = size.width
        val h = size.height
        val base = h - 30f
        var maxV = 1f
        for (v in values) maxV = max(maxV, v)
        drawLine(grid, Offset(0f, base), Offset(w, base), strokeWidth = 1f)
        val n = values.size
        if (n > 0) {
            val slot = w / n
            val bw = slot * 0.56f
            for (i in 0 until n) {
                val bh = (values[i] / maxV) * (base - 26f)
                val x = slot * i + (slot - bw) / 2f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.35f)), startY = base - bh, endY = base),
                    topLeft = Offset(x, base - bh),
                    size = Size(bw, max(bh, 2f)),
                    cornerRadius = CornerRadius(8f, 8f)
                )
                val lb = if (i < labels.size) labels[i] else ""
                drawIntoCanvas { c ->
                    c.nativeCanvas.drawText(lb, x, h - 4f, paint)
                }
            }
            drawIntoCanvas { c -> c.nativeCanvas.drawText(fmtB(maxV.toLong()), 6f, 22f, paint) }
        }
    }
}
