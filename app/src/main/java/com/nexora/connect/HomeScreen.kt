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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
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

private fun fmtB(b: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        b >= gb -> String.format(Locale.US, "%.2f GB", b / gb)
        b >= mb -> String.format(Locale.US, "%.1f MB", b / mb)
        b >= kb -> String.format(Locale.US, "%.0f KB", b / kb)
        else -> b.toString() + " B"
    }
}

private fun fmtDur(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0L)
    return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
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
fun HomeScreen() {
    val ctx = LocalContext.current
    val st by VpnState.flow.collectAsState()
    val profiles = remember { ProfileStore.load(ctx) }
    val sel = profiles.firstOrNull { it.preferred }
    val active = profiles.firstOrNull { it.id == st.profileId }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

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
            startNow()
        } else {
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
            VpnStatus.CONNECTED, VpnStatus.CONNECTING, VpnStatus.RECONNECTING -> stopVpn(ctx)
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
    val busy = st.status == VpnStatus.CONNECTING || st.status == VpnStatus.RECONNECTING
    val ring = when {
        isConnected -> NX.Ok
        busy -> NX.Gold
        st.status == VpnStatus.ERROR -> NX.Err
        else -> NX.Border
    }
    val circleLabel = when (st.status) {
        VpnStatus.CONNECTED -> stringResource(R.string.v_disconnect)
        VpnStatus.CONNECTING -> stringResource(R.string.st_connecting)
        VpnStatus.RECONNECTING -> stringResource(R.string.st_reconnecting)
        else -> stringResource(R.string.btn_connect)
    }
    val statusLabel = when (st.status) {
        VpnStatus.CONNECTED -> stringResource(R.string.st_connected)
        VpnStatus.CONNECTING -> stringResource(R.string.st_connecting)
        VpnStatus.RECONNECTING -> stringResource(R.string.st_reconnecting)
        VpnStatus.ERROR -> stringResource(R.string.st_error)
        else -> stringResource(R.string.st_disconnected)
    }
    val statusColor = when (st.status) {
        VpnStatus.CONNECTED -> NX.Ok
        VpnStatus.ERROR -> NX.Err
        VpnStatus.DISCONNECTED -> NX.Tx
        else -> NX.Gold
    }
    val canTap = sel != null || st.status != VpnStatus.DISCONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text("NEXORA", color = NX.Gold, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.tagline), color = NX.Sub, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .size(190.dp)
                .clip(CircleShape)
                .background(NX.Navy)
                .border(BorderStroke(3.dp, ring), CircleShape)
                .clickable(enabled = canTap) { onTap() },
            contentAlignment = Alignment.Center
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(176.dp), color = NX.Gold, strokeWidth = 3.dp)
            }
            Text(
                circleLabel,
                color = if (canTap) NX.Tx else NX.Sub,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        Text(statusLabel, color = statusColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)

        if (st.status == VpnStatus.ERROR && st.errorKey.isNotEmpty()) {
            Note(
                errText(st.errorKey) + (if (st.errorDetail.isNotBlank()) "\n(" + st.errorDetail + ")" else ""),
                NX.Err
            )
        }

        if (sel == null && st.status == VpnStatus.DISCONNECTED) {
            Text(
                stringResource(R.string.h_choose),
                color = NX.Sub,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }

        if (isConnected || st.status == VpnStatus.RECONNECTING) {
            NxCard {
                InfoLine(stringResource(R.string.v_server), st.profileName, NX.Tx)
                val g = active?.geo
                if (g != null) {
                    InfoLine(stringResource(R.string.cf_location), g.flag + " " + g.country, NX.Tx)
                }
                if (st.connectedAt > 0L) {
                    InfoLine(stringResource(R.string.v_duration), fmtDur(now - st.connectedAt), NX.Tx)
                }
                if (st.pingMs >= 0) {
                    InfoLine(stringResource(R.string.v_ping), st.pingMs.toString() + " ms", NX.Ok)
                    Text(
                        stringResource(R.string.v_ping_detail, st.pingMinMs, st.pingMaxMs, st.pingLossPct),
                        color = NX.Sub,
                        fontSize = 11.sp
                    )
                }
            }
            NxCard {
                InfoLine(stringResource(R.string.v_down), fmtB(st.downBps) + "/s", NX.Tx)
                InfoLine(stringResource(R.string.v_up), fmtB(st.upBps) + "/s", NX.Tx)
                InfoLine(stringResource(R.string.v_total_down), fmtB(st.downBytes), NX.Sub)
                InfoLine(stringResource(R.string.v_total_up), fmtB(st.upBytes), NX.Sub)
            }
        } else if (sel != null) {
            NxCard {
                Text(stringResource(R.string.h_selected), color = NX.Sub, fontSize = 12.sp)
                Text(sel.name, color = NX.Tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (sel.host.isNotEmpty()) {
                    Text(sel.protocol.uppercase() + "   " + sel.host + ":" + sel.port, color = NX.Sub, fontSize = 12.sp)
                }
                val g = sel.geo
                if (g != null) {
                    Text(g.flag + " " + g.country, color = NX.Tx, fontSize = 14.sp)
                }
            }
        }
    }
}
