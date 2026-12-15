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
import androidx.compose.ui.graphics.Color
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
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing)),
        label = "angle"
    )
}

// Neon power button. It only animates while connecting, so it costs almost no battery otherwise.
@Composable
fun ConnectRing(status: VpnStatus, ringSize: Dp, canTap: Boolean, onClick: () -> Unit) {
    val busy = status == VpnStatus.CONNECTING || status == VpnStatus.RECONNECTING || status == VpnStatus.DISCONNECTING
    val animate = Prefs.getBool(androidx.compose.ui.platform.LocalContext.current, "anim", true)
    val c1 = when (status) {
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        else -> NX.Blue
    }
    val c2 = when (status) {
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        else -> NX.Cyan
    }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(status) {
        if (status == VpnStatus.CONNECTED && animate) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(1100))
        } else {
            flash.snapTo(0f)
        }
    }
    val spin: State<Float>? = if (busy && animate) rememberSpin() else null

    Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val c = Offset(s / 2f, s / 2f)
            val a = spin?.value ?: 0f
            val f = flash.value

            // outer glow
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(c1.copy(alpha = 0.34f + 0.2f * f), Color.Transparent),
                    center = c,
                    radius = s * 0.5f
                ),
                radius = s * 0.5f,
                center = c
            )
            // faint outer ring
            drawCircle(c2.copy(alpha = 0.22f), radius = s * 0.455f, center = c, style = Stroke(width = s * 0.006f))
            // main neon ring
            rotate(a, c) {
                drawCircle(
                    brush = Brush.sweepGradient(listOf(c1, c2, c1), center = c),
                    radius = s * 0.37f,
                    center = c,
                    style = Stroke(width = s * 0.05f)
                )
            }
            // inner glow of the ring
            drawCircle(c1.copy(alpha = 0.16f + 0.2f * f), radius = s * 0.37f, center = c, style = Stroke(width = s * 0.11f))
            // dark disc
            drawCircle(
                brush = Brush.radialGradient(listOf(NX.Navy, NX.Bg), center = c, radius = s * 0.33f),
                radius = s * 0.33f,
                center = c
            )
            // power glyph (soft glow, then sharp line)
            val r = s * 0.115f
            val w = s * 0.04f
            for (pass in 0..1) {
                val col = if (pass == 0) c2.copy(alpha = 0.28f) else c2
                val ww = if (pass == 0) w * 2.6f else w
                drawArc(
                    color = col,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(2f * r, 2f * r),
                    style = Stroke(width = ww, cap = StrokeCap.Round)
                )
                drawLine(
                    col,
                    Offset(c.x, c.y - r * 1.25f),
                    Offset(c.x, c.y - r * 0.1f),
                    strokeWidth = ww,
                    cap = StrokeCap.Round
                )
            }
        }
        Box(
            modifier = Modifier
                .size(ringSize * 0.6f)
                .clip(CircleShape)
                .clickable(enabled = canTap) { onClick() }
        )
    }
}
