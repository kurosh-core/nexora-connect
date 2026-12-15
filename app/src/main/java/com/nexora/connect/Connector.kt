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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

fun startVpn(ctx: Context, profileId: String) {
    val i = Intent(ctx, NexoraVpnService::class.java)
        .setAction(NexoraVpnService.ACTION_START)
        .putExtra(NexoraVpnService.EXTRA_PROFILE, profileId)
    ContextCompat.startForegroundService(ctx, i)
}

fun stopVpn(ctx: Context) {
    val i = Intent(ctx, NexoraVpnService::class.java).setAction(NexoraVpnService.ACTION_STOP)
    ctx.startService(i)
}

// Returns a function that connects to a profile: notification permission (once), VPN consent, then start.
@Composable
fun rememberConnector(): (Profile) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<Profile?>(null) }

    val startNow: (Profile) -> Unit = { p ->
        VpnState.update { VpnUiState(status = VpnStatus.CONNECTING, profileId = p.id, profileName = p.name) }
        startVpn(ctx, p.id)
    }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val p = pending
        if (res.resultCode == Activity.RESULT_OK && p != null) {
            LogStore.i("VPN permission granted")
            startNow(p)
        } else {
            LogStore.w("VPN permission denied")
            VpnState.update { VpnUiState(status = VpnStatus.ERROR, errorKey = "tun_failed") }
        }
    }
    val proceed: (Profile) -> Unit = { p ->
        pending = p
        val i = VpnService.prepare(ctx)
        if (i != null) vpnLauncher.launch(i) else startNow(p)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val p = pending
        if (p != null) proceed(p)
    }

    return { p ->
        ProfileStore.setPreferred(ctx, p.id)
        val needNotif = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !Prefs.getBool(ctx, "notif_asked", false)
        if (needNotif) {
            Prefs.putBool(ctx, "notif_asked", true)
            pending = p
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            proceed(p)
        }
    }
}
