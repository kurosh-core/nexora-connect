package com.nexora.connect

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp

@Composable
private fun rememberSpin(): State<Float> {
    val t = rememberInfiniteTransition(label = "spin")
    return t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing)),
        label = "angle"
    )
}

// Circuit-style power button. Animates only while connecting, so it costs almost no battery.
@Composable
fun ConnectRing(status: VpnStatus, ringSize: Dp, canTap: Boolean, onClick: () -> Unit) {
    val busy = status == VpnStatus.CONNECTING || status == VpnStatus.RECONNECTING || status == VpnStatus.DISCONNECTING
    val accent = when (status) {
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        VpnStatus.DISCONNECTED -> NX.Sub
        else -> NX.Gold
    }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(status) {
        if (status == VpnStatus.CONNECTED) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(1200))
        } else {
            flash.snapTo(0f)
        }
    }
    val spin: State<Float>? = if (busy) rememberSpin() else null

    Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val c = Offset(s / 2f, s / 2f)
            val a = spin?.value ?: 0f
            val f = flash.value

            // faint circuit grid
            val grid = NX.Sub.copy(alpha = 0.16f)
            val step = s / 8f
            for (i in 1..7) {
                drawLine(grid, Offset(i * step, 0f), Offset(i * step, s), strokeWidth = 1f)
                drawLine(grid, Offset(0f, i * step), Offset(s, i * step), strokeWidth = 1f)
            }
            for (i in 1..7) {
                for (j in 1..7) {
                    val p = Offset(i * step, j * step)
                    val dx = p.x - c.x
                    val dy = p.y - c.y
                    if (dx * dx + dy * dy > (s * 0.46f) * (s * 0.46f)) {
                        drawCircle(NX.Sub.copy(alpha = 0.35f), radius = 2.5f, center = p)
                    }
                }
            }
            // hide the grid inside the rings
            drawCircle(NX.Bg, radius = s * 0.485f, center = c)

            val dotted = Stroke(
                width = s * 0.012f,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, s * 0.028f), 0f)
            )
            rotate(a, c) {
                drawCircle(accent.copy(alpha = 0.55f), radius = s * 0.465f, center = c, style = dotted)
            }
            drawCircle(NX.Silver.copy(alpha = 0.5f), radius = s * 0.42f, center = c, style = Stroke(width = s * 0.004f))
            rotate(-a, c) {
                drawCircle(accent.copy(alpha = 0.45f), radius = s * 0.355f, center = c, style = dotted)
            }
            // accent ring with soft glow
            drawCircle(
                accent.copy(alpha = 0.16f + 0.35f * f),
                radius = s * 0.30f + s * 0.02f * f,
                center = c,
                style = Stroke(width = s * 0.05f)
            )
            drawCircle(accent, radius = s * 0.29f, center = c, style = Stroke(width = s * 0.012f))
            // button face
            drawCircle(
                brush = Brush.radialGradient(listOf(NX.Navy, NX.Bg), center = c, radius = s * 0.27f),
                radius = s * 0.27f,
                center = c
            )
            // power glyph
            val r = s * 0.095f
            val w = s * 0.032f
            drawArc(
                color = accent,
                startAngle = -60f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(2f * r, 2f * r),
                style = Stroke(width = w, cap = StrokeCap.Round)
            )
            drawLine(
                accent,
                Offset(c.x, c.y - r * 1.3f),
                Offset(c.x, c.y - r * 0.15f),
                strokeWidth = w,
                cap = StrokeCap.Round
            )
        }
        Box(
            modifier = Modifier
                .size(ringSize * 0.54f)
                .clip(CircleShape)
                .clickable(enabled = canTap) { onClick() }
        )
    }
}
