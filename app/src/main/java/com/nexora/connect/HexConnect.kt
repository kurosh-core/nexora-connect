
package com.nexora.connect

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// NEXORA vector logo
@Composable
fun NexoraMark(
    c1: Color,
    c2: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val s = size.minDimension

        val pts = listOf(
            16f to 84f,
            16f to 16f,
            33f to 16f,
            67f to 58f,
            67f to 16f,
            84f to 16f,
            84f to 84f,
            67f to 84f,
            33f to 42f,
            33f to 84f
        )

        val path = Path()

        pts.forEachIndexed { i, (x, y) ->
            val px = x / 100f * s
            val py = y / 100f * s

            if (i == 0) {
                path.moveTo(px, py)
            } else {
                path.lineTo(px, py)
            }
        }

        path.close()

        drawPath(
            path,
            brush = Brush.linearGradient(
                colors = listOf(c1, c2),
                start = Offset(0f, 0f),
                end = Offset(s, s)
            )
        )

        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(0.33f * s, 0.16f * s),
            end = Offset(0.67f * s, 0.58f * s),
            strokeWidth = s * 0.025f,
            cap = StrokeCap.Round
        )
    }
}

// Hexagon path
private fun hexPath(
    cx: Float,
    cy: Float,
    r: Float
): Path {
    val path = Path()

    for (i in 0 until 6) {
        val a = (PI / 3.0 * i).toFloat()

        val x = cx + r * cos(a)
        val y = cy + r * sin(a)

        if (i == 0) {
            path.moveTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }

    path.close()
    return path
}

// Continuous animation
@Composable
private fun rememberLoop(): State<Float> {
    val transition = rememberInfiniteTransition(label = "hexloop")

    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 6000,
                easing = LinearEasing
            )
        ),
        label = "t"
    )
}

// NEXORA Hexagon Connect Button
@Composable
fun HexConnectButton(
    status: VpnStatus,
    size: Dp,
    canTap: Boolean,
    label: String,
    sub: String,
    animate: Boolean,
    onClick: () -> Unit
) {
    val busy = status == VpnStatus.CONNECTING ||
        status == VpnStatus.RECONNECTING ||
        status == VpnStatus.DISCONNECTING

    val t1 = when (status) {
        VpnStatus.CONNECTED -> Color(0xFF22F59A)
        VpnStatus.ERROR -> Color(0xFFFF5A4F)
        else -> Color(0xFF8B5CF6)
    }

    val t2 = when (status) {
        VpnStatus.CONNECTED -> Color(0xFF5BFFC4)
        VpnStatus.ERROR -> Color(0xFFFFA24F)
        VpnStatus.RECONNECTING -> Color(0xFF22D3EE)
        else -> Color(0xFF3B82F6)
    }

    val c1 by animateColorAsState(
        targetValue = t1,
        animationSpec = tween(700),
        label = "c1"
    )

    val c2 by animateColorAsState(
        targetValue = t2,
        animationSpec = tween(700),
        label = "c2"
    )

    val flash = remember { Animatable(0f) }

    LaunchedEffect(status) {
        if (status == VpnStatus.CONNECTED && animate) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(1200))
        } else {
            flash.snapTo(0f)
        }
    }

    val loop: State<Float>? = if (animate) rememberLoop() else null

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val c = Offset(s / 2f, s / 2f)
            val t = loop?.value ?: 0f

            val r = s * 0.40f

            val pulse = (
                (sin(t * 2f * PI.toFloat() * 2f) + 1f) / 2f
            )

            val f = flash.value

            // Background glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c1.copy(
                            alpha = 0.26f +
                                0.14f * pulse +
                                0.30f * f +
                                (if (busy) 0.14f else 0f)
                        ),
                        Color.Transparent
                    ),
                    center = c,
                    radius = s * 0.52f
                ),
                radius = s * 0.52f,
                center = c
            )

            val corner = PathEffect.cornerPathEffect(r * 0.14f)

            // Outer hexagon
            drawPath(
                hexPath(c.x, c.y, r * 1.13f),
                color = c2.copy(alpha = 0.30f),
                style = Stroke(
                    width = s * 0.006f,
                    pathEffect = corner
                )
            )

            // Rotating ring
            val spin = if (busy) t * 360f * 2f else 0f

            val per = 6f * r * 1.05f
            val on = per / 24f * 0.62f
            val off = per / 24f * 0.38f

            rotate(spin, c) {
                drawPath(
                    path = hexPath(c.x, c.y, r * 1.05f),
                    brush = Brush.sweepGradient(
                        colors = listOf(c1, c2, c1),
                        center = c
                    ),
                    style = Stroke(
                        width = s * 0.013f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.chainPathEffect(
                            corner,
                            PathEffect.dashPathEffect(
                                floatArrayOf(on, off),
                                t * per
                            )
                        )
                    )
                )
            }

            // Main hexagon glow
            drawPath(
                path = hexPath(c.x, c.y, r),
                color = c1.copy(
                    alpha = 0.22f + 0.1f * pulse
                ),
                style = Stroke(
                    width = s * 0.055f,
                    join = StrokeJoin.Round,
                    pathEffect = corner
                )
            )

            // Main hexagon border
            drawPath(
                path = hexPath(c.x, c.y, r),
                brush = Brush.linearGradient(
                    colors = listOf(c2, c1, c2),
                    start = Offset(0f, 0f),
                    end = Offset(s, s)
                ),
                style = Stroke(
                    width = s * 0.02f,
                    join = StrokeJoin.Round,
                    pathEffect = corner
                )
            )

            // Glass body
            drawPath(
                path = hexPath(c.x, c.y, r * 0.965f),
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF2A1A5E).copy(alpha = 0.96f),
                        Color(0xFF0A0A24).copy(alpha = 0.97f)
                    ),
                    startY = c.y - r,
                    endY = c.y + r
                ),
                style = androidx.compose.ui.graphics.drawscope.Fill
            )

            // Glass highlight
            drawPath(
                path = hexPath(c.x, c.y, r * 0.90f),
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.Transparent
                    ),
                    startY = c.y - r,
                    endY = c.y
                ),
                style = Stroke(
                    width = s * 0.008f,
                    pathEffect = corner
                )
            )
        }

        // Button content
        Column(
            modifier = Modifier
                .size(size * 0.66f)
                .clip(CircleShape)
                .clickable(enabled = canTap) {
                    onClick()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            NexoraMark(
                Color.White,
                c1,
                Modifier.size(size * 0.26f)
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = label,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            Text(
                text = sub,
                color = NX.Sub,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

// Globe node
private class GNode(
    val lat: Float,
    val lon: Float,
    val s: Float
)

// Decorative globe background
@Composable
fun GlobeBackdrop(
    active: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    var angle by remember {
        mutableFloatStateOf(0f)
    }

    LaunchedEffect(animate, active) {
        if (animate && !active) {
            while (true) {
                delay(60)

                if (AppVisibility.visible) {
                    angle = (angle + 0.55f) % 360f
                }
            }
        }
    }

    val nodes = remember {
        var seed = 7L

        fun rnd(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return (seed % 10000L) / 10000f
        }

        List(170) {
            GNode(
                lat = (rnd() * 2f - 1f) * 1.25f,
                lon = rnd() * 360f,
                s = 0.8f + rnd() * 1.8f
            )
        }
    }

    val rim = if (active) {
        Color(0xFF22F59A)
    } else {
        Color(0xFF8B5CF6)
    }

    val grid = if (active) {
        Color(0xFF3DDC97)
    } else {
        Color(0xFF5B8CFF)
    }

    val country = rememberExit(active).first
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        val cx = w / 2f
        val cy = h * 0.47f

        val r = minOf(
            w * 0.40f,
            h * 0.43f
        )

        val rot = angle

        val tilt = 0.32f
        val ct = cos(tilt)
        val st = sin(tilt)

        val rad = (PI / 180.0).toFloat()

        // Platform glow
        for (i in 0..3) {
            val k = 1f + i * 0.16f

            drawOval(
                color = rim.copy(
                    alpha = 0.22f - i * 0.045f
                ),
                topLeft = Offset(
                    cx - r * k,
                    cy + r * 1.02f - r * 0.12f * k
                ),
                size = Size(
                    2f * r * k,
                    r * 0.24f * k
                ),
                style = Stroke(width = 1.6f)
            )
        }

        // Sphere body
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF2B2A86).copy(alpha = 0.62f),
                    Color(0xFF0B1038).copy(alpha = 0.92f),
                    Color(0xFF05070D)
                ),
                center = Offset(
                    cx - r * 0.25f,
                    cy - r * 0.3f
                ),
                radius = r * 1.25f
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        drawEarth(cx, cy, r, angle, country)

        // Projection helper
        val out = FloatArray(3)

        fun proj(
            latDeg: Float,
            lonDeg: Float
        ) {
            val la = latDeg * rad
            val lo = (lonDeg + rot) * rad

            val x = cos(la) * sin(lo)
            val y = sin(la)
            val z = cos(la) * cos(lo)

            out[0] = x
            out[1] = y * ct - z * st
            out[2] = y * st + z * ct
        }

        // Meridians
        val meridians = Path()

        var lon = 0f

        while (lon < 360f) {
            var pen = false
            var lat = -90f

            while (lat <= 90f) {
                proj(lat, lon)

                if (out[2] > 0f) {
                    val px = cx + r * out[0]
                    val py = cy - r * out[1]

                    if (!pen) {
                        meridians.moveTo(px, py)
                        pen = true
                    } else {
                        meridians.lineTo(px, py)
                    }
                } else {
                    pen = false
                }

                lat += 6f
            }

            lon += 20f
        }

        // Parallels
        val parallels = Path()

        var la2 = -60f

        while (la2 <= 60f) {
            var pen = false
            var lo2 = 0f

            while (lo2 <= 360f) {
                proj(la2, lo2)

                if (out[2] > 0f) {
                    val px = cx + r * out[0]
                    val py = cy - r * out[1]

                    if (!pen) {
                        parallels.moveTo(px, py)
                        pen = true
                    } else {
                        parallels.lineTo(px, py)
                    }
                } else {
                    pen = false
                }

                lo2 += 6f
            }

            la2 += 20f
        }

        drawPath(
            meridians,
            color = grid.copy(alpha = 0.26f),
            style = Stroke(width = 1.1f)
        )

        drawPath(
            parallels,
            color = grid.copy(alpha = 0.20f),
            style = Stroke(width = 1.1f)
        )

        // Network nodes
        for (n in nodes) {
            val la = n.lat.coerceIn(-80f, 80f)

            proj(la, n.lon)

            if (out[2] > 0.05f) {
                val a = 0.25f + 0.75f * out[2]

                val p = Offset(
                    cx + r * out[0],
                    cy - r * out[1]
                )

                drawCircle(
                    color = Color(0xFFB9A8FF).copy(
                        alpha = 0.18f * a
                    ),
                    radius = n.s * 3.2f,
                    center = p
                )

                drawCircle(
                    color = Color(0xFFE9E3FF).copy(
                        alpha = 0.85f * a
                    ),
                    radius = n.s,
                    center = p
                )
            }
        }

        // Rim light
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    rim.copy(alpha = 0.15f),
                    rim.copy(alpha = 0.85f),
                    rim.copy(alpha = 0.15f)
                ),
                center = Offset(cx, cy)
            ),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 2.4f)
        )

        drawCircle(
            color = rim.copy(alpha = 0.10f),
            radius = r * 1.06f,
            center = Offset(cx, cy),
            style = Stroke(width = 8f)
        )

        // Orbit rings
        val orbits = listOf(
            Triple(1.34f, 0.34f, -18f),
            Triple(1.16f, 0.28f, 24f)
        )

        orbits.forEachIndexed { i, (ka, kb, deg) ->
            rotate(
                degrees = deg,
                pivot = Offset(cx, cy)
            ) {
                drawOval(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF3B82F6).copy(alpha = 0.15f),
                            Color(0xFFB45CFF).copy(alpha = 0.85f),
                            Color(0xFF3B82F6).copy(alpha = 0.15f)
                        )
                    ),
                    topLeft = Offset(
                        cx - r * ka,
                        cy - r * kb
                    ),
                    size = Size(
                        2f * r * ka,
                        2f * r * kb
                    ),
                    style = Stroke(width = 2.2f)
                )

                val th = (
                    rot * (if (i == 0) 2f else -1.6f) +
                        i * 130f
                    ) * rad

                val dx = cx + r * ka * cos(th)
                val dy = cy + r * kb * sin(th)

                drawCircle(
                    color = Color(0xFFE6D9FF),
                    radius = 4.2f,
                    center = Offset(dx, dy)
                )

                drawCircle(
                    color = Color(0xFFB45CFF).copy(alpha = 0.35f),
                    radius = 10f,
                    center = Offset(dx, dy)
                )
            }
        }
    }
}
