package com.nexora.connect

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

object NxPalette {
    val BgMain = Color(0xFF05070D)
    val BgSecondary = Color(0xFF0B1220)
    val CardBg = Color(0xFF151F35)
    val ElectricBlue = Color(0xFF008CFF)
    val NeonCyan = Color(0xFF00CFFF)
    val PremiumGold = Color(0xFFFFC629)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFA8B4CC)
    val Success = Color(0xFF19C784)
    val Error = Color(0xFFFF5252)
}

@Composable
fun CyberGlobeBackground(modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "globe")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(24000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rot"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(NxPalette.BgMain, NxPalette.BgSecondary, NxPalette.BgMain)
            )
        )
        val cx = size.width * 0.5f
        val cy = size.height * 0.27f
        val r = size.minDimension * 0.44f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    NxPalette.ElectricBlue.copy(alpha = 0.16f),
                    NxPalette.NeonCyan.copy(alpha = 0.05f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r * 1.45f
            ),
            radius = r * 1.45f,
            center = Offset(cx, cy)
        )

        val strokeStyle = Stroke(
            width = 1.2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), phase * 0.5f)
        )
        drawCircle(
            color = NxPalette.NeonCyan.copy(alpha = 0.14f),
            radius = r,
            center = Offset(cx, cy),
            style = strokeStyle
        )
        drawCircle(
            color = NxPalette.ElectricBlue.copy(alpha = 0.12f),
            radius = r * 0.72f,
            center = Offset(cx, cy),
            style = strokeStyle
        )

        val nodes = listOf(0f, 55f, 120f, 195f, 260f, 315f)
        val pts = nodes.map { deg ->
            val rad = Math.toRadians((deg + phase * 0.25f).toDouble())
            Offset(cx + (r * 0.85f * cos(rad)).toFloat(), cy + (r * 0.55f * sin(rad)).toFloat())
        }
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            drawLine(
                color = NxPalette.NeonCyan.copy(alpha = 0.14f),
                start = a,
                end = b,
                strokeWidth = 1.dp.toPx()
            )
            drawCircle(
                color = NxPalette.NeonCyan.copy(alpha = 0.45f),
                radius = 2.5.dp.toPx(),
                center = a
            )
        }
    }
}

@Composable
fun GlassCyberCard(
    modifier: Modifier = Modifier,
    accent: Color = NxPalette.ElectricBlue,
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderWidth = if (selected) 1.6.dp else 1.dp
    val borderBrush = if (selected) {
        Brush.horizontalGradient(listOf(NxPalette.NeonCyan, NxPalette.ElectricBlue))
    } else {
        Brush.horizontalGradient(
            listOf(
                accent.copy(alpha = 0.45f),
                NxPalette.NeonCyan.copy(alpha = 0.20f),
                accent.copy(alpha = 0.35f)
            )
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        if (selected) Color(0xFF182848) else NxPalette.CardBg.copy(alpha = 0.92f),
                        NxPalette.BgSecondary.copy(alpha = 0.95f)
                    )
                )
            )
            .border(width = borderWidth, brush = borderBrush, shape = RoundedCornerShape(18.dp))
            .padding(14.dp),
        content = content
    )
}

@Composable
fun NexoraTopBar(onPremiumClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(NxPalette.PremiumGold.copy(alpha = 0.14f))
                .border(1.dp, NxPalette.PremiumGold.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .clickable { onPremiumClick() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                text = "VIP",
                color = NxPalette.PremiumGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "NEX",
                    color = NxPalette.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "ORA",
                    color = NxPalette.NeonCyan,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp
                )
            }
            Text(
                text = stringResource(R.string.tagline),
                color = NxPalette.TextSecondary,
                fontSize = 11.sp
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(NxPalette.CardBg.copy(alpha = 0.85f))
                .border(1.dp, NxPalette.ElectricBlue.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_stat_n),
                contentDescription = "NEXORA",
                tint = NxPalette.NeonCyan,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun PremiumBannerCard(onUpgradeClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        Color(0xFF1A1D3A),
                        Color(0xFF102A54),
                        Color(0xFF2B2112)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(NxPalette.ElectricBlue.copy(alpha = 0.55f), NxPalette.PremiumGold.copy(alpha = 0.75f))
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable { onUpgradeClick() }
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.hm_premium_title),
                    color = NxPalette.PremiumGold,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.hm_premium_sub),
                    color = NxPalette.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(NxPalette.PremiumGold)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.hm_premium_btn),
                    color = NxPalette.BgMain,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
