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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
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
private fun RowScope.Stat(label: String, value: String, color: Color) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, color = NX.Sub, fontSize = 11.sp)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by VpnState.flow.collectAsState()
    val profiles = remember { ProfileStore.load(ctx) }
    val sel = profiles.firstOrNull { it.preferred }
    val active = profiles.firstOrNull { it.id == st.profileId }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var exit by remember { mutableStateOf<Geo?>(null) }
    var exitBusy by remember { mutableStateOf(false) }
    var exitFail by remember { mutableStateOf(false) }
    var pinging by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf<Double?>(null) }
    var speedBusy by remember { mutableStateOf(false) }
    var speedFail by remember { mutableStateOf(false) }

    // When connected and location lookups are allowed, the real exit country is verified automatically.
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

    val startNow: () -> Unit = {
        if (sel != null) {
            VpnState.update { VpnUiState(status = VpnStatus.CONNECTING, profileId = sel.id, profileName = sel.name) }
            startVpn(ctx, sel.id)
        }
    }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            LogStore.i("VPN permission granted")
            startNow()
        } else {
            LogStore.w("VPN permission denied")
            VpnState.update { VpnUiState(status = VpnStatus.ERROR, errorKey = "tun_failed") }
        }
    }
    val proceed: () -> Unit = {
        val i = VpnService.prepare(ctx)
        if (i != null) vpnLauncher.launch(i) else startNow()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        proceed()
    }

    val onTap: () -> Unit = {
        when (st.status) {
            VpnStatus.CONNECTED, VpnStatus.CONNECTING, VpnStatus.RECONNECTING -> {
                // instant feedback; the service finishes the real shutdown and then reports DISCONNECTED
                VpnState.update { it.copy(status = VpnStatus.DISCONNECTING, downBps = 0L, upBps = 0L) }
                stopVpn(ctx)
            }
            VpnStatus.DISCONNECTING -> { }
            else -> {
                if (sel != null) {
                    val needNotif = Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                        !Prefs.getBool(ctx, "notif_asked", false)
                    if (needNotif) {
                        Prefs.putBool(ctx, "notif_asked", true)
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        proceed()
                    }
                }
            }
        }
    }

    val isConnected = st.status == VpnStatus.CONNECTED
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
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        VpnStatus.DISCONNECTED -> NX.Tx
        else -> NX.Gold
    }
    val traffic = remember(st.status) {
        Triple(TrafficStore.sumDays(ctx, 1), TrafficStore.sumDays(ctx, 7), TrafficStore.sumMonth(ctx))
    }
    val exitFailText = stringResource(R.string.hm_exit_fail)
    val speedFailText = stringResource(R.string.hm_speed_fail)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("NEXORA", color = NX.Gold, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.tagline), color = NX.Sub, fontSize = 12.sp)

        ConnectRing(st.status, 250.dp, canTap, onTap)

        Text(
            statusLabel,
            color = statusColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp
        )

        if (st.status == VpnStatus.ERROR && st.errorKey.isNotEmpty()) {
            Note(
                errText(st.errorKey) + (if (st.errorDetail.isNotBlank()) "\n(" + st.errorDetail + ")" else ""),
                NX.Err
            )
        }

        if (sel == null && st.status == VpnStatus.DISCONNECTED) {
            Text(stringResource(R.string.h_choose), color = NX.Sub, fontSize = 13.sp, textAlign = TextAlign.Center)
        }

        if (showDash) {
            val shownGeo = exit ?: active?.geo
            NxCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shownGeo != null && shownGeo.code.isNotEmpty()) {
                        FlagBadge(shownGeo.code, shownGeo.flag, 28)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(st.profileName, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        val ip = active?.geo?.ip ?: active?.host ?: ""
                        if (ip.isNotEmpty()) {
                            Text(
                                stringResource(R.string.hm_server_ip) + ": " + ip,
                                color = NX.Sub,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                        if (shownGeo != null) {
                            Text(shownGeo.country, color = NX.Sub, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(
                        stringResource(R.string.v_ping),
                        if (st.pingMs >= 0) st.pingMs.toString() + " ms" else "-",
                        NX.Ok
                    )
                    Stat(stringResource(R.string.v_duration), fmtDur(now - st.connectedAt), NX.Tx)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(stringResource(R.string.v_down), fmtB(st.downBps) + "/s", NX.Tx)
                    Stat(stringResource(R.string.v_up), fmtB(st.upBps) + "/s", NX.Tx)
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Stat(stringResource(R.string.v_total_down), fmtB(st.downBytes), NX.Sub)
                    Stat(stringResource(R.string.v_total_up), fmtB(st.upBytes), NX.Sub)
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!pinging) {
                                pinging = true
                                scope.launch {
                                    val p = withContext(Dispatchers.IO) { TunnelProbe.measure(4) }
                                    if (p != null) {
                                        VpnState.update {
                                            it.copy(pingMs = p.avgMs, pingMinMs = p.minMs, pingMaxMs = p.maxMs, pingLossPct = p.lossPct)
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
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = NX.Gold, strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.hm_speed_btn), maxLines = 1, fontSize = 12.sp)
                    }
                }
                val sp = speed
                if (sp != null) {
                    InfoLine(
                        stringResource(R.string.v_down),
                        stringResource(R.string.hm_speed_result, String.format(Locale.US, "%.1f", sp)),
                        NX.Ok
                    )
                } else if (speedFail) {
                    Text(speedFailText, color = NX.Err, fontSize = 12.sp)
                }
                val ex = exit
                if (ex != null) {
                    InfoLine(
                        stringResource(R.string.hm_exit),
                        ex.flag + " " + ex.ip,
                        NX.Tx
                    )
                } else if (exitFail) {
                    Text(exitFailText, color = NX.Err, fontSize = 12.sp)
                }
                if (st.pingMs >= 0) {
                    Text(
                        stringResource(R.string.v_ping_detail, st.pingMinMs, st.pingMaxMs, st.pingLossPct),
                        color = NX.Sub,
                        fontSize = 11.sp
                    )
                }
            }
        } else if (sel != null) {
            NxCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val g = sel.geo
                    if (g != null && g.code.isNotEmpty()) {
                        FlagBadge(g.code, g.flag, 28)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.h_selected), color = NX.Sub, fontSize = 11.sp)
                        Text(sel.name, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(ConfigParser.badge(sel), color = NX.Sub, fontSize = 12.sp)
                    }
                }
            }
        }

        NxCard {
            SectionTitle(stringResource(R.string.hm_traffic))
            Row(modifier = Modifier.fillMaxWidth()) {
                Stat(stringResource(R.string.hm_today), fmtB(traffic.first[0]) + " / " + fmtB(traffic.first[1]), NX.Tx)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Stat(stringResource(R.string.hm_week), fmtB(traffic.second[0]) + " / " + fmtB(traffic.second[1]), NX.Tx)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Stat(stringResource(R.string.hm_month), fmtB(traffic.third[0]) + " / " + fmtB(traffic.third[1]), NX.Tx)
            }
            Text(
                stringResource(R.string.v_down) + " / " + stringResource(R.string.v_up),
                color = NX.Sub,
                fontSize = 10.sp
            )
        }
    }
}
