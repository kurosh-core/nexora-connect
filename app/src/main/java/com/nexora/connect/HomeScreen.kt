package com.nexora.connect

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun startVpn(ctx: Context, profileId: String) {
    val i = Intent(ctx, NexoraVpnService::class.java)
        .setAction(NexoraVpnService.ACTION_START)
        .putExtra(NexoraVpnService.EXTRA_PROFILE, profileId)
    ContextCompat.startForegroundService(ctx, i)
}

private fun stopVpn(ctx: Context) {
    val i = Intent(ctx, NexoraVpnService::class.java).setAction(NexoraVpnService.ACTION_STOP)
    ctx.startService(i)
}

@Composable
private fun errText(key: String): String = when (key) {
    "no_profile" -> stringResource(R.string.ve_no_profile)
    "unsupported_singbox" -> stringResource(R.string.ve_singbox)
    "convert_failed" -> stringResource(R.string.ve_convert)
    "vmess_legacy" -> stringResource(R.string.ve_vmess)
    "tun_failed" -> stringResource(R.string.ve_tun)
    "engine_failed" -> stringResource(R.string.ve_engine)
    "no_traffic" -> stringResource(R.string.ve_no_traffic)
    "revoked" -> stringResource(R.string.ve_revoked)
    else -> stringResource(R.string.ve_other)
}

@Composable
private fun RowScope.MetricBox(label: String, value: String, accent: Color) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = NxPalette.TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by VpnState.flow.collectAsState()
    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    val sel = profiles.firstOrNull { it.preferred } ?: profiles.firstOrNull()
    val active = profiles.firstOrNull { it.id == st.profileId }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var exit by remember { mutableStateOf<Geo?>(null) }
    var exitBusy by remember { mutableStateOf(false) }
    var exitFail by remember { mutableStateOf(false) }
    var pinging by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf<Double?>(null) }
    var speedBusy by remember { mutableStateOf(false) }
    var speedFail by remember { mutableStateOf(false) }
    var quickBusy by remember { mutableStateOf(false) }
    var quickMsg by remember { mutableStateOf("") }
    var showPremiumNote by remember { mutableStateOf(false) }
    var pendingProfileId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(st.status) {
        profiles = ProfileStore.load(ctx)
        if (st.status != VpnStatus.CONNECTED) {
            exit = null
            exitFail = false
            speed = null
            speedFail = false
        } else if (Prefs.getString(ctx, "geo_consent", "") == "yes") {
            val g = Net.exitInfo()
            if (g != null) {
                exit = g
                if (st.profileId.isNotEmpty()) ProfileStore.update(ctx, st.profileId) { it.copy(geo = g) }
            }
        }
    }

    LaunchedEffect(st.status) {
        if (st.status == VpnStatus.CONNECTED) {
            while (true) {
                delay(1000)
                now = System.currentTimeMillis()
            }
        }
    }

    val startProfile: (String) -> Unit = { pid ->
        val target = ProfileStore.load(ctx).firstOrNull { it.id == pid }
        if (target != null) {
            VpnState.update { VpnUiState(status = VpnStatus.CONNECTING, profileId = target.id, profileName = target.name) }
            startVpn(ctx, target.id)
        }
    }

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val pid = pendingProfileId ?: sel?.id
        pendingProfileId = null
        if (res.resultCode == Activity.RESULT_OK && pid != null) {
            LogStore.i("VPN permission granted")
            startProfile(pid)
        } else {
            LogStore.w("VPN permission denied")
            VpnState.update { VpnUiState(status = VpnStatus.ERROR, errorKey = "tun_failed") }
        }
    }

    val proceedWithId: (String) -> Unit = { pid ->
        pendingProfileId = pid
        val i = VpnService.prepare(ctx)
        if (i != null) vpnLauncher.launch(i) else startProfile(pid)
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val pid = pendingProfileId ?: sel?.id
        if (pid != null) proceedWithId(pid)
    }

    val launchConnect: (String) -> Unit = { pid ->
        pendingProfileId = pid
        val needNotif = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !Prefs.getBool(ctx, "notif_asked", false)
        if (needNotif) {
            Prefs.putBool(ctx, "notif_asked", true)
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            proceedWithId(pid)
        }
    }

    val onTap: () -> Unit = {
        when (st.status) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING, VpnStatus.RECONNECTING -> {
                VpnState.update { it.copy(status = VpnStatus.DISCONNECTING, downBps = 0L, upBps = 0L) }
                stopVpn(ctx)
            }
            VpnStatus.DISCONNECTING -> { }
            else -> {
                if (sel != null) launchConnect(sel.id)
            }
        }
    }

    val isConnected = st.status == VpnStatus.CONNECTED
    val isBusy = st.status == VpnStatus.CONNECTING || st.status == VpnStatus.RECONNECTING || st.status == VpnStatus.DISCONNECTING
    val showDash = isConnected || st.status == VpnStatus.RECONNECTING
    val canTap = st.status != VpnStatus.DISCONNECTING &&
        (sel != null || st.status == VpnStatus.CONNECTED || st.status == VpnStatus.CONNECTING || st.status == VpnStatus.RECONNECTING)

    val statusLabel = when (st.status) {
        VpnStatus.CONNECTED -> stringResource(R.string.st_connected)
        VpnStatus.CONNECTING -> stringResource(R.string.st_connecting)
        VpnStatus.RECONNECTING -> stringResource(R.string.st_reconnecting)
        VpnStatus.DISCONNECTING -> stringResource(R.string.st_disconnecting)
        VpnStatus.ERROR -> stringResource(R.string.st_error)
        else -> stringResource(R.string.st_disconnected)
    }
    val statusColor = when (st.status) {
        VpnStatus.CONNECTED -> NxPalette.Success
        VpnStatus.ERROR -> NxPalette.Error
        VpnStatus.DISCONNECTED -> NxPalette.NeonCyan
        else -> NxPalette.PremiumGold
    }

    val traffic = remember(st.status, st.downBytes, st.upBytes) {
        Triple(TrafficStore.sumDays(ctx, 1), TrafficStore.sumDays(ctx, 7), TrafficStore.sumMonth(ctx))
    }
    val exitFailText = stringResource(R.string.hm_exit_fail)
    val speedFailText = stringResource(R.string.hm_speed_fail)
    val quickNoneText = stringResource(R.string.hm_quick_none)

    Box(modifier = Modifier.fillMaxSize().background(NxPalette.BgMain)) {
        CyberGlobeBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NexoraTopBar(onPremiumClick = { showPremiumNote = !showPremiumNote })

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusLabel,
                    color = statusColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            ConnectRing(st.status, 232.dp, canTap, onTap)

            Text(
                text = stringResource(R.string.hm_tap_connect),
                color = NxPalette.TextSecondary,
                fontSize = 12.sp
            )

            if (st.status == VpnStatus.ERROR && st.errorKey.isNotEmpty()) {
                val errLine = errText(st.errorKey) + (if (st.errorDetail.isNotBlank()) " (" + st.errorDetail + ")" else "")
                Note(errLine, NxPalette.Error)
            }

            if (sel == null && st.status == VpnStatus.DISCONNECTED) {
                Text(
                    text = stringResource(R.string.h_choose),
                    color = NxPalette.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            if (!isConnected && !isBusy && profiles.isNotEmpty()) {
                Button(
                    onClick = {
                        if (!quickBusy) {
                            quickBusy = true
                            quickMsg = ""
                            scope.launch {
                                val candidates = ProfileStore.load(ctx).filter { it.host.isNotEmpty() }.take(8)
                                val scored = withContext(Dispatchers.IO) {
                                    coroutineScope {
                                        candidates.map { p ->
                                            async {
                                                val lat = Net.measure(p.host, p.port, 3)
                                                val score = if (lat.state != "ok" || lat.avgMs <= 0) {
                                                    Int.MAX_VALUE
                                                } else {
                                                    lat.avgMs + (lat.lossPct * 25) + ((lat.maxMs - lat.minMs) * 2)
                                                }
                                                Pair(p, score)
                                            }
                                        }.awaitAll()
                                    }
                                }
                                val best = scored.filter { it.second < Int.MAX_VALUE }.minByOrNull { it.second }?.first
                                quickBusy = false
                                if (best != null) {
                                    ProfileStore.setPreferred(ctx, best.id)
                                    profiles = ProfileStore.load(ctx)
                                    launchConnect(best.id)
                                } else {
                                    quickMsg = quickNoneText
                                }
                            }
                        }
                    },
                    enabled = !quickBusy,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NxPalette.ElectricBlue,
                        contentColor = NxPalette.TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    if (quickBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = NxPalette.TextPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.hm_quick_testing), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text(stringResource(R.string.hm_quick_connect), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (quickMsg.isNotEmpty()) {
                    Text(quickMsg, color = NxPalette.Error, fontSize = 12.sp)
                }
            }

            if (showDash) {
                val shownGeo = exit ?: active?.geo
                GlassCyberCard(accent = NxPalette.NeonCyan, selected = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (shownGeo != null && shownGeo.code.isNotEmpty()) {
                            FlagBadge(shownGeo.code, shownGeo.flag, 28)
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.hm_selected_server),
                                color = NxPalette.TextSecondary,
                                fontSize = 11.sp
                            )
                            Text(
                                text = st.profileName,
                                color = NxPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            val ip = exit?.ip ?: active?.geo?.ip ?: active?.host ?: ""
                            if (ip.isNotEmpty()) {
                                Text(
                                    text = "IP: " + ip,
                                    color = NxPalette.NeonCyan,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        MetricBox(
                            stringResource(R.string.hm_current_speed),
                            fmtB(st.downBps) + "/s",
                            NxPalette.NeonCyan
                        )
                        MetricBox(
                            stringResource(R.string.v_ping),
                            if (st.pingMs >= 0) st.pingMs.toString() + " ms" else "-",
                            NxPalette.Success
                        )
                        MetricBox(
                            stringResource(R.string.v_duration),
                            fmtDur(now - st.connectedAt),
                            NxPalette.TextPrimary
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        MetricBox(stringResource(R.string.v_up), fmtB(st.upBps) + "/s", NxPalette.TextSecondary)
                        MetricBox(stringResource(R.string.v_total_down), fmtB(st.downBytes), NxPalette.TextPrimary)
                        MetricBox(stringResource(R.string.v_total_up), fmtB(st.upBytes), NxPalette.TextSecondary)
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (!pinging) {
                                    pinging = true
                                    scope.launch {
                                        val p = withContext(Dispatchers.IO) { TunnelProbe.measure(4) }
                                        if (p != null) {
                                            VpnState.update {
                                                it.copy(
                                                    pingMs = p.avgMs,
                                                    pingMinMs = p.minMs,
                                                    pingMaxMs = p.maxMs,
                                                    pingLossPct = p.lossPct
                                                )
                                            }
                                        }
                                        pinging = false
                                    }
                                }
                            },
                            enabled = isConnected && !pinging,
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.hm_test_ping), maxLines = 1, fontSize = 12.sp) }

                        OutlinedButton(
                            onClick = {
                                if (!exitBusy) {
                                    exitBusy = true
                                    exitFail = false
                                    scope.launch {
                                        val g = Net.exitInfo()
                                        exit = g
                                        exitFail = g == null
                                        exitBusy = false
                                    }
                                }
                            },
                            enabled = isConnected && !exitBusy,
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(R.string.hm_exit_btn), maxLines = 1, fontSize = 12.sp) }
                    }

                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            if (!speedBusy) {
                                speedBusy = true
                                speedFail = false
                                speed = null
                                scope.launch {
                                    val s = Net.downloadSpeedMbps()
                                    speed = s
                                    speedFail = s == null
                                    speedBusy = false
                                }
                            }
                        },
                        enabled = isConnected && !speedBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (speedBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = NxPalette.PremiumGold, strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.hm_speed_btn), maxLines = 1, fontSize = 12.sp)
                        }
                    }

                    val sp = speed
                    if (sp != null) {
                        InfoLine(
                            stringResource(R.string.v_down),
                            stringResource(R.string.hm_speed_result, String.format(Locale.US, "%.1f", sp)),
                            NxPalette.Success
                        )
                    } else if (speedFail) {
                        Text(speedFailText, color = NxPalette.Error, fontSize = 12.sp)
                    }

                    val ex = exit
                    if (ex != null) {
                        InfoLine(stringResource(R.string.hm_exit), ex.flag + " " + ex.ip, NxPalette.TextPrimary)
                    } else if (exitFail) {
                        Text(exitFailText, color = NxPalette.Error, fontSize = 12.sp)
                    }

                    if (st.pingMs >= 0) {
                        Text(
                            text = stringResource(R.string.v_ping_detail, st.pingMinMs, st.pingMaxMs, st.pingLossPct),
                            color = NxPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            } else if (sel != null) {
                GlassCyberCard(accent = NxPalette.ElectricBlue, selected = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val g = sel.geo
                        if (g != null && g.code.isNotEmpty()) {
                            FlagBadge(g.code, g.flag, 28)
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.hm_selected_server),
                                color = NxPalette.TextSecondary,
                                fontSize = 11.sp
                            )
                            Text(
                                text = sel.name,
                                color = NxPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            val hostIp = g?.ip ?: sel.host
                            Text(
                                text = if (hostIp.isNotEmpty()) "IP: " + hostIp else ConfigParser.badge(sel),
                                color = NxPalette.NeonCyan,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            GlassCyberCard(accent = NxPalette.ElectricBlue) {
                Text(
                    text = stringResource(R.string.hm_traffic),
                    color = NxPalette.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    MetricBox(
                        stringResource(R.string.hm_today),
                        fmtB(traffic.first[0] + traffic.first[1]),
                        NxPalette.NeonCyan
                    )
                    MetricBox(
                        stringResource(R.string.hm_week),
                        fmtB(traffic.second[0] + traffic.second[1]),
                        NxPalette.TextPrimary
                    )
                    MetricBox(
                        stringResource(R.string.hm_month),
                        fmtB(traffic.third[0] + traffic.third[1]),
                        NxPalette.TextSecondary
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.v_down) + ": " + fmtB(traffic.first[0]) + "  |  " +
                        stringResource(R.string.v_up) + ": " + fmtB(traffic.first[1]),
                    color = NxPalette.TextSecondary,
                    fontSize = 11.sp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF1A1D3A), Color(0xFF102A54), Color(0xFF2B2112))
                        )
                    )
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "NEXORA VIP",
                            color = NxPalette.PremiumGold,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "High-speed routing & smart failover",
                            color = NxPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        onClick = { showPremiumNote = !showPremiumNote },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NxPalette.PremiumGold,
                            contentColor = NxPalette.BgMain
                        )
                    ) {
                        Text("VIP", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            if (showPremiumNote) {
                Text(
                    text = "VIP account plans will be available in a future update.",
                    color = NxPalette.PremiumGold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
