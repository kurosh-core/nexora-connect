package com.nexora.connect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun barsOf(label: String): Int = when (label) {
    "excellent" -> 4
    "good" -> 3
    "fair" -> 2
    "poor" -> 1
    else -> 0
}

@Composable
fun SignalBars(bars: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((4 + i * 4).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i <= bars) color else NX.Border)
            )
        }
    }
}

@Composable
fun healthColor(label: String): Color = when (label) {
    "excellent", "good" -> NX.Ok
    "fair" -> NX.Warn
    "poor", "offline" -> NX.Err
    else -> NX.Sub
}

@Composable
fun healthText(label: String): String = when (label) {
    "excellent" -> stringResource(R.string.u2_h_excellent)
    "good" -> stringResource(R.string.u2_h_good)
    "fair" -> stringResource(R.string.u2_h_fair)
    "poor" -> stringResource(R.string.u2_h_poor)
    "offline" -> stringResource(R.string.u2_offline)
    else -> stringResource(R.string.u2_untested)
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
private fun RowScope.Stat(label: String, value: String, color: Color) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, color = NX.Sub, fontSize = 11.sp, maxLines = 1)
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun UsageRing(progress: Float, label: String) {
    val p = progress.coerceIn(0f, 1f)
    val track = NX.Border
    val a = NX.Blue
    val b = NX.Cyan
    Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.minDimension * 0.13f
            val tl = Offset(w / 2, w / 2)
            val sz = Size(size.minDimension - w, size.minDimension - w)
            drawArc(track, -90f, 360f, false, tl, sz, style = Stroke(width = w))
            drawArc(
                brush = Brush.sweepGradient(listOf(a, b, a)),
                startAngle = -90f,
                sweepAngle = 360f * p,
                useCenter = false,
                topLeft = tl,
                size = sz,
                style = Stroke(width = w, cap = StrokeCap.Round)
            )
        }
        Text(label, color = NX.Tx, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun HomeScreen(onNavigate: (Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by VpnState.flow.collectAsState()
    var profiles by remember { mutableStateOf(ProfileStore.load(ctx)) }
    val sel = profiles.firstOrNull { it.preferred }
    val active = profiles.firstOrNull { it.id == st.profileId }
    val connect = rememberConnector()
    val animate = Prefs.getBool(ctx, "anim", true)
    val events by LogStore.flow.collectAsState()
    val alerts = events.filter { it.level != LogLevel.INFO }

    var seen by remember { mutableLongStateOf(Prefs.getString(ctx, "alert_seen", "0").toLongOrNull() ?: 0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var exit by remember { mutableStateOf<Geo?>(null) }
    var exitBusy by remember { mutableStateOf(false) }
    var exitFail by remember { mutableStateOf(false) }
    var pinging by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf<Double?>(null) }
    var speedBusy by remember { mutableStateOf(false) }
    var speedFail by remember { mutableStateOf(false) }
    var quickBusy by remember { mutableStateOf(false) }
    var quickDone by remember { mutableIntStateOf(0) }
    var quickTotal by remember { mutableIntStateOf(0) }
    var quickMsg by remember { mutableStateOf<Int?>(null) }
    var showAlerts by remember { mutableStateOf(false) }
    var showPremium by remember { mutableStateOf(false) }
    var showLimit by remember { mutableStateOf(false) }
    var limitText by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var limitTick by remember { mutableIntStateOf(0) }
    var showReport by remember { mutableStateOf(false) }
    var reportText by remember { mutableStateOf("") }
    var reportBusy by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var telemetryOn by remember { mutableStateOf(Prefs.getBool(ctx, "telemetry", true)) }
    val fa = Prefs.getString(ctx, "lang", "fa") != "en"

    LaunchedEffect(st.status) {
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

    val isConnected = st.status == VpnStatus.CONNECTED
    val showLive = isConnected || st.status == VpnStatus.RECONNECTING
    val canTap = st.status != VpnStatus.DISCONNECTING && !quickBusy

    val doQuick: () -> Unit = {
        val targets = profiles.filter { it.host.isNotEmpty() && it.port > 0 }
        if (!quickBusy) {
            if (targets.isEmpty()) {
                quickMsg = R.string.u2_no_servers
            } else {
                quickBusy = true
                quickMsg = null
                quickDone = 0
                quickTotal = targets.size
                scope.launch {
                    Health.testMany(targets, 3, 2000) { p, fp ->
                        ProfileStore.update(ctx, p.id) { it.copy(latency = fp.latency) }
                        Health.record(ctx, p.id, fp)
                        quickDone += 1
                    }
                    profiles = ProfileStore.load(ctx)
                    val best = Health.best(ctx, profiles)
                    quickBusy = false
                    if (best == null) quickMsg = R.string.u2_no_healthy else connect(best)
                }
            }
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
                if (sel != null) connect(sel) else quickMsg = R.string.u2_no_selected_hint
            }
        }
    }

    val statusText = when (st.status) {
        VpnStatus.CONNECTED -> stringResource(R.string.u2_connected_s)
        VpnStatus.CONNECTING -> stringResource(R.string.u2_connecting_s)
        VpnStatus.RECONNECTING -> stringResource(R.string.st_reconnecting)
        VpnStatus.DISCONNECTING -> stringResource(R.string.st_disconnecting)
        VpnStatus.ERROR -> stringResource(R.string.u2_error_s)
        else -> stringResource(R.string.u2_ready)
    }
    val statusColor = when (st.status) {
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        VpnStatus.DISCONNECTED -> NX.Ok
        else -> NX.Cyan
    }

    val todayList = remember(st.status, limitTick) { TrafficStats.perDay(ctx, 1) }
    val todayBytes = if (todayList.isEmpty()) 0L else todayList[0].down + todayList[0].up
    val limitGb = Prefs.getString(ctx, "data_limit_gb", "").toFloatOrNull() ?: 0f
    val limitBytes = (limitGb * 1024f * 1024f * 1024f).toLong()

    val selGeo = exit.takeIf { isConnected } ?: (active ?: sel)?.geo
    val selProfile = active ?: sel
    val selLabel = if (selProfile != null) Health.label(ctx, selProfile) else "unknown"

    Box(modifier = Modifier.fillMaxSize()) {
        NetworkBackdrop(active = isConnected, animate = animate)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---------- header ----------
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.u2_menu), tint = NX.Tx)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_configs)) },
                            onClick = { menuOpen = false; onNavigate(1) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.u2_nav_stats)) },
                            onClick = { menuOpen = false; onNavigate(2) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.nav_settings)) },
                            onClick = { menuOpen = false; onNavigate(3) }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.u2_support)) },
                            onClick = { menuOpen = false; openUrl(ctx, Control.telegramUrl(ctx)) }
                        )
                        DropdownMenuItem(
                            text = { Text(if (fa) "گزارش مشکل" else "Report a problem") },
                            onClick = { menuOpen = false; showReport = true }
                        )
                        DropdownMenuItem(
                            text = { Text(if (fa) "حریم خصوصی و داده‌ها" else "Privacy and data") },
                            onClick = { menuOpen = false; showPrivacy = true }
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pillShape = RoundedCornerShape(50)
                        Row(
                            modifier = Modifier
                                .clip(pillShape)
                                .border(1.dp, NX.Premium, pillShape)
                                .background(NX.Premium.copy(alpha = 0.12f))
                                .clickable { showPremium = true }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Star, contentDescription = null, tint = NX.Premium, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("VIP", color = NX.Premium, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(Control.brandText(ctx), color = NX.Tx, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                    Text(stringResource(R.string.tagline), color = NX.Sub, fontSize = 11.sp)
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = {
                        showAlerts = true
                        seen = System.currentTimeMillis()
                        Prefs.putString(ctx, "alert_seen", seen.toString())
                    }) {
                        Icon(Icons.Filled.Notifications, contentDescription = stringResource(R.string.u2_notif), tint = NX.Tx)
                    }
                    if (alerts.any { it.time > seen }) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(9.dp)
                                .background(NX.Err, CircleShape)
                        )
                    }
                }
            }

            // ---------- new version available (from the control panel) ----------
            val offerTick = Control.tick
            val offer = if (offerTick >= 0) Control.updateOffer(ctx) else null
            if (offer != null) {
                NxCard(glow = true, onClick = { openUrl(ctx, offer.second) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (fa) "نسخه جدید " + offer.first + " موجود است" else "New version " + offer.first + " is available",
                                color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.Bold
                            )
                            Text(if (fa) "برای دانلود لمس کنید" else "Tap to download", color = NX.Sub, fontSize = 12.sp)
                        }
                        Text(if (fa) "دانلود" else "Download", color = NX.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // ---------- status + power button ----------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(9.dp).background(statusColor, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(statusText, color = statusColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }

            val btnLabel = when (st.status) {
                VpnStatus.CONNECTED -> if (fa) "متصل هستید" else "Connected"
                VpnStatus.CONNECTING -> if (fa) "در حال اتصال..." else "Connecting..."
                VpnStatus.RECONNECTING -> if (fa) "اتصال مجدد..." else "Reconnecting..."
                VpnStatus.DISCONNECTING -> if (fa) "در حال قطع اتصال..." else "Disconnecting..."
                VpnStatus.ERROR -> if (fa) "تلاش مجدد" else "Try again"
                else -> if (fa) "اتصال" else "Connect"
            }
            val btnSub = when (st.status) {
                VpnStatus.CONNECTED -> fmtDur(now - st.connectedAt)
                VpnStatus.CONNECTING -> if (fa) "لطفاً صبر کنید" else "Please wait"
                VpnStatus.RECONNECTING -> if (fa) "در حال جست‌وجوی مسیر" else "Looking for a route"
                VpnStatus.DISCONNECTING -> if (fa) "قطع ارتباط با موتور" else "Stopping the engine"
                VpnStatus.ERROR -> if (fa) "اتصال ناموفق" else "Connection failed"
                else -> if (fa) "متصل نیستید" else "Not connected"
            }
            val engineBusy = st.status == VpnStatus.CONNECTING || st.status == VpnStatus.RECONNECTING || st.status == VpnStatus.DISCONNECTING

            Box(modifier = Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                GlobeBackdrop(active = isConnected, animate = animate, modifier = Modifier.fillMaxSize())
                HexConnectButton(
                    status = st.status,
                    size = 230.dp,
                    canTap = canTap && !engineBusy,
                    label = btnLabel,
                    sub = btnSub,
                    animate = animate,
                    onClick = onTap
                )
            }
            if (st.status == VpnStatus.CONNECTING || st.status == VpnStatus.RECONNECTING) {
                TextButton(onClick = {
                    VpnState.update { it.copy(status = VpnStatus.DISCONNECTING, downBps = 0L, upBps = 0L) }
                    stopVpn(ctx)
                }) { Text(if (fa) "لغو" else "Cancel", color = NX.Sub) }
            }
            if (isConnected) {
                Text(stringResource(R.string.u2_sub_on, st.profileName), color = NX.Sub, fontSize = 13.sp, textAlign = TextAlign.Center)
            }

            GlobeCard()
            ActivateCard()
            ToolsCard()
            if (st.errorDetail.contains("no valid outbound")) {
                Text("این لینک سرور پشتیبانی نمی‌شود (مثلاً رمزنگاری ندارد). از لینک TLS یا REALITY استفاده کنید.", color = NX.Premium, fontSize = 13.sp)
            }
            if (st.status == VpnStatus.ERROR && st.errorKey.isNotEmpty()) {
                Note(
                    errText(st.errorKey) + (if (st.errorDetail.isNotBlank()) "\n(" + st.errorDetail + ")" else ""),
                    NX.Err
                )
            }
            quickMsg?.let { m -> Note(stringResource(m), NX.Warn) }

            if (st.status == VpnStatus.DISCONNECTED || st.status == VpnStatus.ERROR) {
                GlowButton(
                    text = if (quickBusy) stringResource(R.string.u2_quick_testing, quickDone, quickTotal) else stringResource(R.string.u2_quick),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !quickBusy,
                    onClick = doQuick
                )
            }

            // ---------- connection card ----------
            NxCard(glow = isConnected) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(
                        stringResource(R.string.u2_ping),
                        if (showLive && st.pingMs >= 0) st.pingMs.toString() + " ms" else "-",
                        NX.Cyan
                    )
                    Stat(
                        stringResource(R.string.u2_jitter),
                        if (showLive && st.pingMs >= 0) 0.toString() + " ms" else "-",
                        NX.Tx
                    )
                    Stat(
                        stringResource(R.string.u2_loss),
                        if (showLive && st.pingMs >= 0) st.pingLossPct.toString() + "%" else "-",
                        NX.Tx
                    )
                    Stat(
                        stringResource(R.string.u2_duration),
                        if (showLive) fmtDur(now - st.connectedAt) else "-",
                        NX.Tx
                    )
                }
                if (isConnected) {
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (!pinging) {
                                    pinging = true
                                    scope.launch {
                                        val p = withContext(Dispatchers.IO) { TunnelProbe.measure(5) }
                                        if (p != null) {
                                            VpnState.update {
                                                it.copy(
                                                    pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs,
                                                    pingLossPct = p.lossPct
                                                )
                                            }
                                        }
                                        pinging = false
                                    }
                                }
                            },
                            enabled = !pinging,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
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
                            enabled = !exitBusy,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) { Text(stringResource(R.string.hm_exit_btn), maxLines = 1, fontSize = 12.sp) }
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
                            enabled = !speedBusy,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            if (speedBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = NX.Cyan, strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(R.string.u2_speed_btn), maxLines = 1, fontSize = 12.sp)
                            }
                        }
                    }
                    val ex = exit
                    if (ex != null) {
                        InfoLine(stringResource(R.string.hm_exit), ex.flag + " " + ex.ip, NX.Tx)
                    } else if (exitFail) {
                        Text(stringResource(R.string.hm_exit_fail), color = NX.Err, fontSize = 12.sp)
                    }
                    val sp = speed
                    if (sp != null) {
                        InfoLine(
                            stringResource(R.string.u2_speed_test),
                            stringResource(R.string.u2_mbit, String.format(Locale.US, "%.1f", sp)),
                            NX.Ok
                        )
                    } else if (speedFail) {
                        Text(stringResource(R.string.u2_speed_fail), color = NX.Err, fontSize = 12.sp)
                    }
                }
            }

            // ---------- selected server ----------
            NxCard(onClick = { onNavigate(1) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (selGeo != null && selGeo.code.isNotEmpty()) {
                        FlagBadge(selGeo.code, selGeo.flag, 32)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.u2_selected), color = NX.Sub, fontSize = 11.sp)
                        if (selProfile == null) {
                            Text(stringResource(R.string.u2_no_selected), color = NX.Tx, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        } else {
                            val place = if (selGeo == null) selProfile.name else
                                listOf(selGeo.country, selGeo.city).filter { it.isNotBlank() }.joinToString(" - ")
                            Text(place, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            val ip = selGeo?.ip ?: selProfile.host
                            Text("IP: " + ip, color = NX.Sub, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    if (selProfile != null) {
                        SignalBars(barsOf(selLabel), healthColor(selLabel))
                        Spacer(Modifier.width(10.dp))
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = NX.Sub)
                }
            }

            // ---------- live traffic ----------
            NxCard {
                SectionTitle(stringResource(R.string.u2_traffic))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(stringResource(R.string.u2_down), fmtB(if (showLive) st.downBps else 0L) + "/s", NX.Blue)
                    Stat(stringResource(R.string.u2_up), fmtB(if (showLive) st.upBps else 0L) + "/s", NX.Cyan)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(stringResource(R.string.u2_total_down), fmtB(if (showLive) st.downBytes else 0L), NX.Tx)
                    Stat(stringResource(R.string.u2_total_up), fmtB(if (showLive) st.upBytes else 0L), NX.Tx)
                }
                Spacer(Modifier.height(10.dp))
                LineChart(
                    series = listOf(SpeedHistory.down, SpeedHistory.up),
                    colors = listOf(NX.Blue, NX.Cyan)
                )
                if (SpeedHistory.down.size < 2) {
                    Text(stringResource(R.string.u2_chart_wait), color = NX.Sub, fontSize = 11.sp)
                }
            }

            // ---------- usage ----------
            NxCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.u2_usage), color = NX.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.u2_today), color = NX.Sub, fontSize = 12.sp)
                        if (limitBytes > 0L) {
                            Text(
                                stringResource(R.string.u2_of_limit, fmtB(todayBytes), fmtB(limitBytes)),
                                color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold
                            )
                        } else {
                            Text(fmtB(todayBytes), color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (limitBytes > 0L) {
                        val pr = todayBytes.toFloat() / limitBytes.toFloat()
                        UsageRing(pr, Math.round(pr * 100f).coerceAtMost(999).toString() + "%")
                    }
                }
                TextButton(onClick = { limitText = if (limitGb > 0f) limitGb.toString() else ""; showLimit = true }) {
                    Text(stringResource(R.string.u2_set_limit), color = NX.Cyan, fontSize = 12.sp)
                }
            }

            // ---------- premium ----------
            val pShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(pShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF2B1F6E), Color(0xFF101C4A), Color(0xFF3A2A8F))))
                    .border(1.dp, NX.Premium.copy(alpha = 0.6f), pShape)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = NX.Premium, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.u2_premium_title), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.u2_premium_sub), color = Color(0xFFC9D4F0), fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { openUrl(ctx, Control.telegramUrl(ctx)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6B4DFF), contentColor = Color.White)
                ) { Text(stringResource(R.string.u2_premium_buy)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showPremium) {
        AlertDialog(
            onDismissRequest = { showPremium = false },
            title = { Text(stringResource(R.string.u2_premium_title)) },
            text = { Text(stringResource(R.string.u2_premium_note)) },
            confirmButton = {
                TextButton(onClick = { showPremium = false; openUrl(ctx, Control.telegramUrl(ctx)) }) {
                    Text(stringResource(R.string.u2_premium_buy))
                }
            },
            dismissButton = { TextButton(onClick = { showPremium = false }) { Text(stringResource(R.string.u2_close)) } }
        )
    }

    if (showAlerts) {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        AlertDialog(
            onDismissRequest = { showAlerts = false },
            title = { Text(stringResource(R.string.u2_notif_title)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (alerts.isEmpty()) {
                        Text(stringResource(R.string.u2_notif_empty), color = NX.Sub, fontSize = 13.sp)
                    }
                    alerts.takeLast(20).reversed().forEach { e ->
                        Text(
                            fmt.format(Date(e.time)) + "  " + e.msg,
                            color = if (e.level == LogLevel.ERROR) NX.Err else NX.Warn,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAlerts = false }) { Text(stringResource(R.string.u2_close)) } }
        )
    }

    if (showReport) {
        AlertDialog(
            onDismissRequest = { if (!reportBusy) showReport = false },
            title = { Text(if (fa) "گزارش مشکل" else "Report a problem") },
            text = {
                Column {
                    OutlinedTextField(
                        value = reportText,
                        onValueChange = { reportText = it.take(1000) },
                        label = { Text(if (fa) "مشکل را توضیح بده" else "Describe the problem") },
                        minLines = 3
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (fa) "همراه پیام فقط شناسه ناشناس نصب و نسخه برنامه فرستاده می‌شود." else "Only the anonymous install ID and the app version are sent with the message.",
                        color = NX.Sub, fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = reportText.isNotBlank() && !reportBusy && Control.enabled(),
                    onClick = {
                        reportBusy = true
                        Control.sendFeedback(ctx, reportText.trim()) { ok ->
                            reportBusy = false
                            Toast.makeText(
                                ctx,
                                if (ok) (if (fa) "ارسال شد" else "Sent") else (if (fa) "ارسال نشد" else "Could not send"),
                                Toast.LENGTH_SHORT
                            ).show()
                            if (ok) {
                                reportText = ""
                                showReport = false
                            }
                        }
                    }
                ) { Text(if (fa) "ارسال" else "Send") }
            },
            dismissButton = { TextButton(onClick = { showReport = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(if (fa) "حریم خصوصی و داده‌ها" else "Privacy and data") },
            text = {
                Column {
                    Text(
                        if (fa) "بررسی نسخه همیشه انجام می‌شود (شناسه ناشناس نصب، کد و نام نسخه، نسخه اندروید). این برای بروزرسانی اجباری لازم است.\n\nسوئیچ زیر فقط رویدادهای استفاده را کنترل می‌کند: باز شدن برنامه، اتصال موفق یا ناموفق و کلید خطا.\n\nآدرس IP، مدل گوشی، کانفیگ‌ها و ترافیک شما ارسال یا در پنل ذخیره نمی‌شوند."
                        else "The version check always runs (anonymous install ID, app version code and name, Android version). It is needed for forced updates.\n\nThe switch below controls only usage events: app opened, connection succeeded or failed, and the error key.\n\nYour IP address, phone model, configurations and traffic are not sent or stored in the panel.",
                        color = NX.Sub, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (fa) "ارسال آمار ناشناس استفاده" else "Send anonymous usage events", color = NX.Tx, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Switch(checked = telemetryOn, onCheckedChange = { telemetryOn = it; Prefs.putBool(ctx, "telemetry", it) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text(stringResource(R.string.u2_close)) } }
        )
    }

    if (showLimit) {
        AlertDialog(
            onDismissRequest = { showLimit = false },
            title = { Text(stringResource(R.string.u2_set_limit)) },
            text = {
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text(stringResource(R.string.u2_limit_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Prefs.putString(ctx, "data_limit_gb", limitText)
                    limitTick += 1
                    showLimit = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { showLimit = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
