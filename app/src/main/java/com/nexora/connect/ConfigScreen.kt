package com.nexora.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun readClipboard(ctx: Context): String {
    return try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim() ?: ""
    } catch (e: Exception) {
        ""
    }
}

private fun writeClipboard(ctx: Context, label: String, text: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    } catch (e: Exception) {
    }
}

private fun startVpnFromConfig(ctx: Context, profileId: String) {
    val i = Intent(ctx, NexoraVpnService::class.java)
        .setAction(NexoraVpnService.ACTION_START)
        .putExtra(NexoraVpnService.EXTRA_PROFILE, profileId)
    ContextCompat.startForegroundService(ctx, i)
}

@Composable
private fun FilterChipTab(
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) NxPalette.ElectricBlue else NxPalette.CardBg
    val fg = if (selected) NxPalette.TextPrimary else NxPalette.TextSecondary
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                width = 1.dp,
                color = if (selected) NxPalette.NeonCyan else NxPalette.ElectricBlue.copy(alpha = 0.25f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun ConfigScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    var search by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) }
    var testingAll by remember { mutableStateOf(false) }
    var bannerMsg by remember { mutableStateOf("") }

    fun reload() {
        profiles = ProfileStore.load(ctx)
    }

    fun markPreferred(id: String) {
        ProfileStore.load(ctx).forEach { p ->
            val pref = p.id == id
            if (p.preferred != pref) {
                ProfileStore.update(ctx, p.id) { it.copy(preferred = pref) }
            }
        }
        reload()
    }

    val bestId = remember(profiles) {
        profiles.filter { it.latency != null && it.latency.status == "ok" && it.latency.avgMs > 0 }
            .minByOrNull { lat ->
                val l = lat.latency!!
                l.avgMs + (l.lossPct * 25) + ((l.maxMs - l.minMs) * 2)
            }?.id
    }

    val visibleProfiles = remember(profiles, search, filterTab) {
        val q = search.trim().lowercase()
        val base = profiles.filter { p ->
            val tabOk = when (filterTab) {
                2 -> p.favorite
                else -> true
            }
            val searchOk = if (q.isEmpty()) true else {
                p.name.lowercase().contains(q) ||
                    p.protocol.lowercase().contains(q) ||
                    p.host.lowercase().contains(q) ||
                    (p.geo?.country?.lowercase()?.contains(q) == true) ||
                    (p.geo?.city?.lowercase()?.contains(q) == true)
            }
            tabOk && searchOk
        }
        if (filterTab == 1) {
            base.sortedBy { p ->
                val l = p.latency
                if (l != null && l.status == "ok" && l.avgMs > 0) {
                    l.avgMs + (l.lossPct * 25) + ((l.maxMs - l.minMs) * 2)
                } else {
                    Int.MAX_VALUE
                }
            }
        } else {
            base
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(NxPalette.BgMain)) {
        CyberGlobeBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.cfg_title),
                color = NxPalette.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipTab(
                    title = stringResource(R.string.cfg_all),
                    selected = filterTab == 0,
                    modifier = Modifier.weight(1f),
                    onClick = { filterTab = 0 }
                )
                FilterChipTab(
                    title = stringResource(R.string.cfg_fast),
                    selected = filterTab == 1,
                    modifier = Modifier.weight(1f),
                    onClick = { filterTab = 1 }
                )
                FilterChipTab(
                    title = stringResource(R.string.cfg_fav),
                    selected = filterTab == 2,
                    modifier = Modifier.weight(1f),
                    onClick = { filterTab = 2 }
                )
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = {
                    Text(
                        stringResource(R.string.cfg_search_hint),
                        color = NxPalette.TextSecondary,
                        fontSize = 12.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NxPalette.NeonCyan,
                    unfocusedBorderColor = NxPalette.ElectricBlue.copy(alpha = 0.35f),
                    focusedTextColor = NxPalette.TextPrimary,
                    unfocusedTextColor = NxPalette.TextPrimary,
                    focusedContainerColor = NxPalette.CardBg.copy(alpha = 0.85f),
                    unfocusedContainerColor = NxPalette.CardBg.copy(alpha = 0.70f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val clipEmptyMsg = stringResource(R.string.cfg_clip_empty)
                val importedMsg = stringResource(R.string.cfg_imported)
                Button(
                    onClick = {
                        val raw = readClipboard(ctx)
                        val parsed = if (raw.isNotEmpty()) ConfigParser.parseMany(raw) else emptyList()
                        if (parsed.isEmpty()) {
                            bannerMsg = clipEmptyMsg
                        } else {
                            parsed.forEach { item -> ProfileStore.add(ctx, item) }
                            reload()
                            bannerMsg = importedMsg
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NxPalette.ElectricBlue,
                        contentColor = NxPalette.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.cfg_add_clip), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        if (!testingAll) {
                            testingAll = true
                            scope.launch {
                                val targets = ProfileStore.load(ctx).filter { it.host.isNotEmpty() }.take(15)
                                withContext(Dispatchers.IO) {
                                    coroutineScope {
                                        targets.map { p ->
                                            async {
                                                val lat = Net.measure(p.host, p.port, 3)
                                                ProfileStore.update(ctx, p.id) { it.copy(latency = lat) }
                                            }
                                        }.awaitAll()
                                    }
                                }
                                reload()
                                testingAll = false
                            }
                        }
                    },
                    enabled = !testingAll,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (testingAll) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = NxPalette.NeonCyan, strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.cfg_test_all), fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            if (bannerMsg.isNotEmpty()) {
                Text(bannerMsg, color = NxPalette.NeonCyan, fontSize = 12.sp)
            }

            if (visibleProfiles.isEmpty()) {
                GlassCyberCard {
                    Text(
                        text = stringResource(R.string.cfg_empty),
                        color = NxPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            } else {
                visibleProfiles.forEach { p ->
                    val isSelected = p.preferred || p.id == bestId
                    val isBest = p.id == bestId
                    val lat = p.latency
                    val pingColor = when {
                        lat == null || lat.status != "ok" -> NxPalette.TextSecondary
                        lat.avgMs <= 120 -> NxPalette.Success
                        lat.avgMs <= 280 -> NxPalette.PremiumGold
                        else -> NxPalette.Error
                    }
                    val pingText = if (lat != null && lat.status == "ok" && lat.avgMs > 0) {
                        lat.avgMs.toString() + " ms"
                    } else {
                        "-"
                    }
                    val copiedText = stringResource(R.string.cfg_copied)

                    GlassCyberCard(
                        accent = if (isSelected) NxPalette.NeonCyan else NxPalette.ElectricBlue,
                        selected = p.preferred,
                        modifier = Modifier.clickable { markPreferred(p.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val g = p.geo
                            if (g != null && g.code.isNotEmpty()) {
                                FlagBadge(g.code, g.flag, 28)
                                Spacer(Modifier.width(10.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = p.name.ifBlank { p.host },
                                    color = NxPalette.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = pingText,
                                        color = pingColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = p.protocol.uppercase(),
                                        color = NxPalette.NeonCyan,
                                        fontSize = 11.sp
                                    )
                                    if (g != null && g.country.isNotEmpty()) {
                                        Text(
                                            text = g.country,
                                            color = NxPalette.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            if (isBest) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(NxPalette.Success.copy(alpha = 0.16f))
                                        .border(1.dp, NxPalette.Success.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.cfg_best_choice),
                                        color = NxPalette.Success,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        ProfileStore.update(ctx, p.id) { it.copy(favorite = !it.favorite) }
                                        reload()
                                    }
                                    .padding(6.dp)
                            ) {
                                Text(
                                    text = if (p.favorite) "★" else "☆",
                                    color = if (p.favorite) NxPalette.PremiumGold else NxPalette.TextSecondary,
                                    fontSize = 18.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    markPreferred(p.id)
                                    startVpnFromConfig(ctx, p.id)
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text(stringResource(R.string.cfg_connect), fontSize = 11.sp, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    writeClipboard(ctx, "NEXORA", p.raw)
                                    bannerMsg = copiedText
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text(stringResource(R.string.cfg_copy), fontSize = 11.sp, maxLines = 1)
                            }

                            OutlinedButton(
                                onClick = {
                                    ProfileStore.delete(ctx, p.id)
                                    reload()
                                },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) {
                                Text(stringResource(R.string.cfg_delete), color = NxPalette.Error, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NxPalette.CardBg.copy(alpha = 0.9f))
                    .border(1.dp, NxPalette.Success.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.cfg_stable_ok),
                        color = NxPalette.Success,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.cfg_quality_good),
                        color = NxPalette.TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
