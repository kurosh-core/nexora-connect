package com.nexora.connect

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
private fun rememberPulse(): State<Float> {
    val t = rememberInfiniteTransition(label = "pulse")
    return t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing)),
        label = "p"
    )
}

// Dark space with a faint planet horizon and a network of nodes. Drawn once; only the
// light pulses move, and only while the VPN is active.
@Composable
fun NetworkBackdrop(active: Boolean, animate: Boolean, modifier: Modifier = Modifier.fillMaxSize()) {
    val pulse: State<Float>? = if (active && animate) rememberPulse() else null
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val glow = if (active) NX.Ok else NX.Blue
        // space glow
        drawRect(
            brush = Brush.verticalGradient(
                listOf(NX.Bg, NX.Navy.copy(alpha = 0.9f), NX.Bg),
                startY = 0f,
                endY = h
            )
        )
        // planet horizon
        val cx = w * 0.5f
        val cy = h * 0.42f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(glow.copy(alpha = 0.22f), glow.copy(alpha = 0.06f), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.95f
            ),
            radius = w * 0.95f,
            center = Offset(cx, cy)
        )
        drawCircle(NX.Cyan.copy(alpha = 0.10f), radius = w * 0.62f, center = Offset(cx, cy), style = Stroke(width = 1.5f))

        // deterministic node field
        var seed = 12345L
        fun rnd(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return (seed % 10000L) / 10000f
        }
        val n = 34
        val xs = FloatArray(n)
        val ys = FloatArray(n)
        for (i in 0 until n) {
            xs[i] = rnd() * w
            ys[i] = rnd() * h * 0.62f
        }
        val line = NX.Cyan.copy(alpha = 0.10f)
        for (i in 0 until n) {
            var best = -1
            var bd = Float.MAX_VALUE
            var second = -1
            var sd = Float.MAX_VALUE
            for (j in 0 until n) {
                if (j == i) continue
                val dx = xs[i] - xs[j]
                val dy = ys[i] - ys[j]
                val d = dx * dx + dy * dy
                if (d < bd) {
                    second = best
                    sd = bd
                    best = j
                    bd = d
                } else if (d < sd) {
                    second = j
                    sd = d
                }
            }
            if (best >= 0) drawLine(line, Offset(xs[i], ys[i]), Offset(xs[best], ys[best]), strokeWidth = 1f)
            if (second >= 0) drawLine(line, Offset(xs[i], ys[i]), Offset(xs[second], ys[second]), strokeWidth = 1f)
        }
        for (i in 0 until n) {
            drawCircle(NX.Cyan.copy(alpha = 0.35f), radius = 2.2f, center = Offset(xs[i], ys[i]))
        }
        // travelling light pulses
        val p = pulse?.value
        if (p != null) {
            for (k in 0 until 6) {
                val a = (k * 5) % n
                val b = (k * 5 + 7) % n
                val t = (p + k * 0.17f) % 1f
                val x = xs[a] + (xs[b] - xs[a]) * t
                val y = ys[a] + (ys[b] - ys[a]) * t
                drawCircle(glow.copy(alpha = 0.55f), radius = 3.4f, center = Offset(x, y))
            }
        }
    }
}
